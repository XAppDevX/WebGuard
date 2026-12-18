package com.webguard.parental.vpn

import android.content.Context
import android.util.Log
import com.webguard.parental.WebGuardApp
import com.webguard.parental.data.ActivityLogStore
import com.webguard.parental.data.DomainFilterEngine
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Local on-device SOCKS5 server paired with hev-socks5-tunnel (lwIP).
 * Enforces WebGuard domain filtering across:
 *  - UDP/53 DNS queries (instant NXDOMAIN for blocked domains)
 *  - TCP/443 TLS ClientHello SNI (including post-quantum multi-segment ClientHello)
 *  - TCP/80 HTTP Host headers
 *  - UDP/443 QUIC / HTTP3 & UDP/853 DoQ drop (forces TCP/443 fallback where SNI is inspected)
 *  - TCP/853 DNS-over-TLS reject (forces Android Private DNS fallback to UDP/53)
 *  - Direct IP-based DoH resolver blocking on port 443
 */
class LocalFilteringSocks5Server(
    private val context: Context,
    private val protectTcp: (Socket) -> Boolean,
    private val protectUdp: (DatagramSocket) -> Boolean
) {

    private var serverSocket: ServerSocket? = null
    private var executor: ExecutorService? = null

    @Volatile
    private var running = false

    val listenPort: Int
        get() = serverSocket?.localPort ?: 0

    fun start(): Int {
        if (running) return listenPort
        val ss = ServerSocket(0, 128, InetAddress.getLoopbackAddress())
        serverSocket = ss
        running = true
        executor = Executors.newCachedThreadPool()

        executor?.execute {
            while (running) {
                val client = try {
                    ss.accept()
                } catch (_: Exception) {
                    break
                }
                executor?.execute { handleClient(client) }
            }
        }
        Log.i(TAG, "LocalFilteringSocks5Server listening on 127.0.0.1:${ss.localPort}")
        return ss.localPort
    }

    fun stop() {
        running = false
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        try {
            executor?.shutdownNow()
        } catch (_: Exception) {
        }
        executor = null
    }

    private fun handleClient(client: Socket) {
        try {
            client.tcpNoDelay = true
            client.soTimeout = 15_000
            val input = DataInputStream(client.getInputStream())
            val output = client.getOutputStream()

            // 1. SOCKS5 Greeting: VER(1) NMETHODS(1) METHODS(NMETHODS)
            val ver = input.readUnsignedByte()
            if (ver != 0x05) {
                client.close()
                return
            }
            val nMethods = input.readUnsignedByte()
            val methods = ByteArray(nMethods)
            input.readFully(methods)
            // Select NO AUTH (0x00)
            output.write(byteArrayOf(0x05, 0x00))
            output.flush()

            // 2. SOCKS5 Request: VER(1) CMD(1) RSV(1) ATYP(1) DST.ADDR DST.PORT(2)
            val reqVer = input.readUnsignedByte()
            val cmd = input.readUnsignedByte()
            input.readUnsignedByte() // RSV
            val atyp = input.readUnsignedByte()
            if (reqVer != 0x05) {
                client.close()
                return
            }

            var targetHost: String? = null
            var targetIp: InetAddress? = null
            when (atyp) {
                0x01 -> { // IPv4
                    val addr = ByteArray(4)
                    input.readFully(addr)
                    targetIp = InetAddress.getByAddress(addr)
                }
                0x04 -> { // IPv6
                    val addr = ByteArray(16)
                    input.readFully(addr)
                    targetIp = InetAddress.getByAddress(addr)
                }
                0x03 -> { // Domain
                    val len = input.readUnsignedByte()
                    val domainBytes = ByteArray(len)
                    input.readFully(domainBytes)
                    targetHost = String(domainBytes, Charsets.US_ASCII)
                }
                else -> {
                    sendSocksReply(output, 0x08) // Address type not supported
                    client.close()
                    return
                }
            }
            val targetPort = input.readUnsignedShort()

            when (cmd) {
                0x01 -> handleTcpConnect(client, input, output, targetIp, targetHost, targetPort)
                0x03 -> handleUdpAssociate(client, input, output)
                else -> {
                    sendSocksReply(output, 0x07) // Command not supported
                    client.close()
                }
            }
        } catch (_: Exception) {
            closeQuietly(client)
        }
    }

    private fun handleTcpConnect(
        client: Socket,
        input: InputStream,
        output: OutputStream,
        targetIp: InetAddress?,
        targetHost: String?,
        targetPort: Int
    ) {
        val config = WebGuardApp.instance.prefs.buildFilterConfig()

        // 1. Block DNS-over-TLS (port 853) so Android Private DNS falls back to filtered UDP/53
        if (config.masterEnabled && targetPort == 853) {
            sendSocksReply(output, 0x02)
            closeQuietly(client)
            return
        }

        // 2. If SOCKS5 client supplied a domain name directly, evaluate it now
        if (targetHost != null) {
            val decision = DomainFilterEngine.evaluate(targetHost, config)
            if (decision.blocked) {
                ActivityLogStore.record(context, "DOMAIN", targetHost, decision.reason ?: "Blocked")
                sendSocksReply(output, 0x02)
                closeQuietly(client)
                return
            }
        }

        // 3. Block direct IP-based DoH resolvers on port 443 when anti-bypass is enabled
        val ipStr = targetIp?.hostAddress
        if (config.masterEnabled && config.catDohAndProxies && targetPort == 443 && ipStr in KNOWN_DOH_IPS) {
            ActivityLogStore.record(context, "DOMAIN", ipStr ?: "DoH", "DoH / Web Proxy")
            sendSocksReply(output, 0x02)
            closeQuietly(client)
            return
        }

        // 4. For HTTPS (443, 8443) and HTTP (80, 8080), accept locally first so we can inspect TLS SNI / HTTP Host
        if (config.masterEnabled && (targetPort == 443 || targetPort == 80 || targetPort == 8443 || targetPort == 8080)) {
            sendSocksReply(output, 0x00)
            client.soTimeout = 5_000
            val isTlsPort = (targetPort == 443 || targetPort == 8443)
            val initialBytes = readInitialClientPayload(input, isTlsPort = isTlsPort)
            if (initialBytes.isEmpty()) {
                closeQuietly(client)
                return
            }

            val inspectedHost = TlsSniParser.extractHost(initialBytes, initialBytes.size)
            val freshConfig = WebGuardApp.instance.prefs.buildFilterConfig()
            if (inspectedHost != null) {
                val decision = DomainFilterEngine.evaluate(inspectedHost, freshConfig)
                if (decision.blocked) {
                    ActivityLogStore.record(
                        context,
                        "DOMAIN",
                        inspectedHost,
                        decision.reason ?: "Blocked"
                    )
                    try {
                        client.setSoLinger(true, 0)
                    } catch (_: Exception) {
                    }
                    closeQuietly(client)
                    return
                }
            } else if (freshConfig.blockAllWebMode) {
                // Zero-Trust: block unidentifiable/raw-IP/ECH web connections on HTTP/HTTPS ports
                ActivityLogStore.record(
                    context,
                    "DOMAIN",
                    ipStr ?: "Unknown Web Server",
                    "Zero-Trust (Unverified Web Connection)"
                )
                try {
                    client.setSoLinger(true, 0)
                } catch (_: Exception) {
                }
                closeQuietly(client)
                return
            }

            val remote = connectOutbound(targetIp, targetHost, targetPort)
            if (remote == null) {
                closeQuietly(client)
                return
            }
            try {
                client.soTimeout = 0
                remote.getOutputStream().write(initialBytes)
                remote.getOutputStream().flush()
                spliceBidirectional(client, remote)
            } catch (_: Exception) {
                closeQuietly(remote)
                closeQuietly(client)
            }
            return
        }

        // 5. All other TCP ports (messaging, games, SSH, etc.): connect and splice directly
        val remote = connectOutbound(targetIp, targetHost, targetPort)
        if (remote == null) {
            sendSocksReply(output, 0x05)
            closeQuietly(client)
            return
        }
        sendSocksReply(output, 0x00)
        client.soTimeout = 0
        spliceBidirectional(client, remote)
    }

    /**
     * Reads the initial TLS ClientHello (handling multi-segment post-quantum ClientHello records)
     * or HTTP request header bytes before deciding whether to block or forward.
     */
    private fun readInitialClientPayload(input: InputStream, isTlsPort: Boolean): ByteArray {
        val out = ByteArrayOutputStream(2048)
        val tmp = ByteArray(4096)

        val firstRead = try {
            input.read(tmp)
        } catch (_: Exception) {
            return ByteArray(0)
        }
        if (firstRead <= 0) return ByteArray(0)
        out.write(tmp, 0, firstRead)

        // If TLS Handshake record (0x16), ensure we read the complete record (up to 8KB)
        // because Chrome's post-quantum X25519MLKEM768 ClientHello is ~1700-1900 bytes (> 1 TCP segment)
        if (isTlsPort && firstRead >= 5 && (tmp[0].toInt() and 0xFF) == 0x16) {
            val recordLen = ((tmp[3].toInt() and 0xFF) shl 8) or (tmp[4].toInt() and 0xFF)
            val targetSize = minOf(5 + recordLen, MAX_INSPECT_BYTES)
            while (out.size() < targetSize) {
                val n = try {
                    input.read(tmp, 0, minOf(tmp.size, targetSize - out.size()))
                } catch (_: Exception) {
                    break
                }
                if (n <= 0) break
                out.write(tmp, 0, n)
            }
        }
        return out.toByteArray()
    }

    private fun connectOutbound(ip: InetAddress?, host: String?, port: Int): Socket? {
        val socket = Socket()
        return try {
            protectTcp(socket)
            socket.tcpNoDelay = true
            val addr = if (ip != null) InetSocketAddress(ip, port) else InetSocketAddress(host!!, port)
            socket.connect(addr, 10_000)
            socket
        } catch (_: Exception) {
            closeQuietly(socket)
            null
        }
    }

    private fun spliceBidirectional(client: Socket, remote: Socket) {
        val pool = executor ?: run {
            closeQuietly(client)
            closeQuietly(remote)
            return
        }
        pool.execute {
            copyStream(remote.getInputStream(), client.getOutputStream())
            closeQuietly(remote)
            closeQuietly(client)
        }
        copyStream(client.getInputStream(), remote.getOutputStream())
        closeQuietly(client)
        closeQuietly(remote)
    }

    private fun copyStream(src: InputStream, dst: OutputStream) {
        val buf = ByteArray(16384)
        try {
            while (running) {
                val n = src.read(buf)
                if (n <= 0) break
                dst.write(buf, 0, n)
                dst.flush()
            }
        } catch (_: Exception) {
        }
    }

    private fun handleUdpAssociate(client: Socket, input: InputStream, output: OutputStream) {
        val relaySocket = try {
            DatagramSocket(0, InetAddress.getLoopbackAddress())
        } catch (_: Exception) {
            sendSocksReply(output, 0x01)
            closeQuietly(client)
            return
        }

        val outboundUdp = try {
            DatagramSocket().also { protectUdp(it) }
        } catch (_: Exception) {
            relaySocket.close()
            sendSocksReply(output, 0x01)
            closeQuietly(client)
            return
        }

        val relayPort = relaySocket.localPort
        // Reply with 127.0.0.1:relayPort
        output.write(
            byteArrayOf(
                0x05, 0x00, 0x00, 0x01,
                127, 0, 0, 1,
                ((relayPort ushr 8) and 0xFF).toByte(),
                (relayPort and 0xFF).toByte()
            )
        )
        output.flush()

        val sessionAlive = AtomicBoolean(true)
        val tunClientAddr = AtomicReference<InetAddress?>(null)
        val tunClientPort = AtomicInteger(0)

        val pool = executor
        if (pool == null) {
            relaySocket.close()
            outboundUdp.close()
            closeQuietly(client)
            return
        }

        // Thread 1: Receive replies on outboundUdp (for non-DNS UDP) and send back wrapped in SOCKS5 header
        pool.execute {
            val buf = ByteArray(65535)
            val pkt = DatagramPacket(buf, buf.size)
            while (running && sessionAlive.get()) {
                try {
                    outboundUdp.receive(pkt)
                    val cAddr = tunClientAddr.get() ?: continue
                    val cPort = tunClientPort.get()
                    val wrapped = buildSocks5UdpPacket(pkt.address, pkt.port, buf, pkt.length)
                    relaySocket.send(DatagramPacket(wrapped, wrapped.size, cAddr, cPort))
                } catch (_: Exception) {
                    if (!sessionAlive.get() || outboundUdp.isClosed) break
                }
            }
        }

        // Thread 2: Receive SOCKS5 UDP frames from hev-socks5-tunnel
        pool.execute {
            val buf = ByteArray(65535)
            val pkt = DatagramPacket(buf, buf.size)
            while (running && sessionAlive.get()) {
                try {
                    relaySocket.receive(pkt)
                    tunClientAddr.set(pkt.address)
                    tunClientPort.set(pkt.port)

                    val parsed = parseSocks5UdpFrame(buf, pkt.length) ?: continue
                    val config = WebGuardApp.instance.prefs.buildFilterConfig()

                    // Drop QUIC (UDP/443) and DoQ (UDP/853) so Chrome/YouTube fall back to TCP/443 SNI
                    if (config.masterEnabled && (parsed.dstPort == 443 || parsed.dstPort == 853)) {
                        continue
                    }

                    // Intercept and filter DNS (UDP/53)
                    if (parsed.dstPort == 53) {
                        val domain = PacketParser.extractDnsQueryDomain(parsed.payload)
                        if (domain != null) {
                            val decision = DomainFilterEngine.evaluate(domain, config)
                            if (decision.blocked) {
                                ActivityLogStore.record(
                                    context,
                                    "DOMAIN",
                                    domain,
                                    decision.reason ?: "Blocked (DNS)"
                                )
                                val nx = PacketParser.buildNxDomainDnsResponse(parsed.payload)
                                if (nx != null) {
                                    val wrapped = buildSocks5UdpPacket(parsed.dstAddr, 53, nx, nx.size)
                                    relaySocket.send(DatagramPacket(wrapped, wrapped.size, pkt.address, pkt.port))
                                }
                                continue
                            }
                        }
                        // Forward allowed DNS query asynchronously
                        val replyAddr = pkt.address
                        val replyPort = pkt.port
                        pool.execute {
                            val resp = queryUpstreamDns(parsed.dstAddr, parsed.payload) ?: return@execute
                            try {
                                val wrapped = buildSocks5UdpPacket(parsed.dstAddr, 53, resp, resp.size)
                                synchronized(relaySocket) {
                                    if (!relaySocket.isClosed) {
                                        relaySocket.send(DatagramPacket(wrapped, wrapped.size, replyAddr, replyPort))
                                    }
                                }
                            } catch (_: Exception) {
                            }
                        }
                        continue
                    }

                    // Forward all other allowed UDP packets (NTP, games, VoIP, etc.)
                    outboundUdp.send(
                        DatagramPacket(parsed.payload, parsed.payload.size, parsed.dstAddr, parsed.dstPort)
                    )
                } catch (_: Exception) {
                    if (!sessionAlive.get() || relaySocket.isClosed) break
                }
            }
        }

        // Control TCP connection stays open until hev-socks5-tunnel terminates the UDP association
        try {
            client.soTimeout = 0
            val tmp = ByteArray(16)
            while (running && input.read(tmp) != -1) {
                // wait for EOF
            }
        } catch (_: Exception) {
        } finally {
            sessionAlive.set(false)
            try { relaySocket.close() } catch (_: Exception) {}
            try { outboundUdp.close() } catch (_: Exception) {}
            closeQuietly(client)
        }
    }

    private fun queryUpstreamDns(originalDst: InetAddress, query: ByteArray): ByteArray? {
        val candidates = mutableListOf<InetAddress>()
        val origIp = originalDst.hostAddress
        // Never forward back to our virtual TUN DNS IP
        if (origIp != "10.111.222.1" &&
            origIp != "fd00:dead:beef::1" &&
            origIp != "198.18.0.2" &&
            origIp != "fc00::2" &&
            origIp != "fc00:0:0:0:0:0:0:2"
        ) {
            candidates.add(originalDst)
        }
        for (s in UPSTREAM_DNS_SERVERS) {
            try {
                candidates.add(InetAddress.getByName(s))
            } catch (_: Exception) {
            }
        }
        for (resolver in candidates) {
            var sock: DatagramSocket? = null
            try {
                sock = DatagramSocket()
                protectUdp(sock)
                sock.soTimeout = 2500
                sock.send(DatagramPacket(query, query.size, resolver, 53))
                val recv = ByteArray(4096)
                val inPkt = DatagramPacket(recv, recv.size)
                sock.receive(inPkt)
                return recv.copyOf(inPkt.length)
            } catch (_: Exception) {
            } finally {
                try { sock?.close() } catch (_: Exception) {}
            }
        }
        return null
    }

    private data class Socks5UdpFrame(
        val dstAddr: InetAddress,
        val dstPort: Int,
        val payload: ByteArray
    )

    private fun parseSocks5UdpFrame(buf: ByteArray, length: Int): Socks5UdpFrame? {
        if (length < 10) return null
        // RSV(2) + FRAG(1)
        if (buf[2].toInt() != 0) return null // Ignore fragmented SOCKS5 UDP
        val atyp = buf[3].toInt() and 0xFF
        var pos = 4
        val addr: InetAddress = when (atyp) {
            0x01 -> {
                if (pos + 4 + 2 > length) return null
                val a = InetAddress.getByAddress(buf.copyOfRange(pos, pos + 4))
                pos += 4
                a
            }
            0x04 -> {
                if (pos + 16 + 2 > length) return null
                val a = InetAddress.getByAddress(buf.copyOfRange(pos, pos + 16))
                pos += 16
                a
            }
            0x03 -> {
                val len = buf[pos].toInt() and 0xFF
                pos += 1
                if (pos + len + 2 > length) return null
                val host = String(buf, pos, len, Charsets.US_ASCII)
                pos += len
                InetAddress.getByName(host)
            }
            else -> return null
        }
        val port = ((buf[pos].toInt() and 0xFF) shl 8) or (buf[pos + 1].toInt() and 0xFF)
        pos += 2
        val payload = buf.copyOfRange(pos, length)
        return Socks5UdpFrame(addr, port, payload)
    }

    private fun buildSocks5UdpPacket(
        addr: InetAddress,
        port: Int,
        payload: ByteArray,
        payloadLen: Int
    ): ByteArray {
        val rawAddr = addr.address
        val atyp = if (rawAddr.size == 4) 0x01 else 0x04
        val headerLen = 4 + rawAddr.size + 2
        val out = ByteArray(headerLen + payloadLen)
        out[0] = 0x00
        out[1] = 0x00
        out[2] = 0x00
        out[3] = atyp.toByte()
        System.arraycopy(rawAddr, 0, out, 4, rawAddr.size)
        out[4 + rawAddr.size] = ((port ushr 8) and 0xFF).toByte()
        out[5 + rawAddr.size] = (port and 0xFF).toByte()
        System.arraycopy(payload, 0, out, headerLen, payloadLen)
        return out
    }

    private fun sendSocksReply(output: OutputStream, status: Int) {
        try {
            output.write(byteArrayOf(0x05, status.toByte(), 0x00, 0x01, 0, 0, 0, 0, 0, 0))
            output.flush()
        } catch (_: Exception) {
        }
    }

    private fun closeQuietly(socket: Socket?) {
        try {
            socket?.close()
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val TAG = "WebGuardSocks5"
        private const val MAX_INSPECT_BYTES = 8192

        private val KNOWN_DOH_IPS = setOf(
            "8.8.8.8", "8.8.4.4",
            "1.1.1.1", "1.0.0.1",
            "9.9.9.9", "149.112.112.112",
            "208.67.222.222", "208.67.220.220",
            "2001:4860:4860::8888", "2001:4860:4860::8844",
            "2606:4700:4700::1111", "2606:4700:4700::1001"
        )

        private val UPSTREAM_DNS_SERVERS = listOf(
            "1.1.1.1",
            "8.8.8.8",
            "2606:4700:4700::1111",
            "2001:4860:4860::8888"
        )
    }
}
