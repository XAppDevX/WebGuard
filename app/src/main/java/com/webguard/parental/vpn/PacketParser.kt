package com.webguard.parental.vpn

import java.nio.ByteBuffer

data class ParsedUdpPacket(
    val ipVersion: Int,          // 4 or 6
    val srcIp: ByteArray,        // 4 or 16 bytes
    val dstIp: ByteArray,        // 4 or 16 bytes
    val srcPort: Int,
    val dstPort: Int,
    val payload: ByteArray
)

object PacketParser {

    const val PROTO_UDP = 17
    const val DNS_PORT = 53

    fun parseUdpPacket(packet: ByteArray, length: Int): ParsedUdpPacket? {
        if (length < 20) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        return when (version) {
            4 -> parseIpv4Udp(packet, length)
            6 -> parseIpv6Udp(packet, length)
            else -> null
        }
    }

    private fun parseIpv4Udp(packet: ByteArray, length: Int): ParsedUdpPacket? {
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl + 8) return null
        val protocol = packet[9].toInt() and 0xFF
        if (protocol != PROTO_UDP) return null

        val srcIp = packet.copyOfRange(12, 16)
        val dstIp = packet.copyOfRange(16, 20)

        val srcPort = readUint16(packet, ihl)
        val dstPort = readUint16(packet, ihl + 2)
        val udpLen = readUint16(packet, ihl + 4)
        if (udpLen < 8) return null
        val payloadEnd = minOf(length, ihl + udpLen)
        val payloadStart = ihl + 8
        if (payloadEnd < payloadStart) return null

        val payload = packet.copyOfRange(payloadStart, payloadEnd)
        return ParsedUdpPacket(4, srcIp, dstIp, srcPort, dstPort, payload)
    }

    private fun parseIpv6Udp(packet: ByteArray, length: Int): ParsedUdpPacket? {
        if (length < 48) return null
        val nextHeader = packet[6].toInt() and 0xFF
        if (nextHeader != PROTO_UDP) return null

        val srcIp = packet.copyOfRange(8, 24)
        val dstIp = packet.copyOfRange(24, 40)

        val srcPort = readUint16(packet, 40)
        val dstPort = readUint16(packet, 42)
        val udpLen = readUint16(packet, 44)
        if (udpLen < 8) return null
        val payloadStart = 48
        val payloadEnd = minOf(length, 40 + udpLen)
        if (payloadEnd < payloadStart) return null

        val payload = packet.copyOfRange(payloadStart, payloadEnd)
        return ParsedUdpPacket(6, srcIp, dstIp, srcPort, dstPort, payload)
    }

    /**
     * Extracts the first queried domain name (QNAME) from a raw DNS query payload.
     * Returns null if malformed or not a query.
     */
    fun extractDnsQueryDomain(dns: ByteArray): String? {
        if (dns.size < 13) return null
        val qr = (dns[2].toInt() ushr 7) and 0x01
        if (qr != 0) return null // Not a query
        val qdCount = readUint16(dns, 4)
        if (qdCount < 1) return null

        val sb = StringBuilder()
        var pos = 12
        var jumps = 0
        while (pos < dns.size && jumps < 10) {
            val len = dns[pos].toInt() and 0xFF
            if (len == 0) {
                break
            }
            if ((len and 0xC0) == 0xC0) {
                if (pos + 1 >= dns.size) return null
                val ptr = ((len and 0x3F) shl 8) or (dns[pos + 1].toInt() and 0xFF)
                if (ptr >= dns.size) return null
                pos = ptr
                jumps++
                continue
            }
            if ((len and 0xC0) != 0) return null
            pos++
            if (pos + len > dns.size) return null
            if (sb.isNotEmpty()) sb.append('.')
            for (i in 0 until len) {
                sb.append((dns[pos + i].toInt() and 0xFF).toChar())
            }
            pos += len
        }
        return if (sb.isEmpty()) null else sb.toString().lowercase()
    }

    /**
     * Builds a clean DNS NXDOMAIN response for a blocked DNS query.
     */
    fun buildNxDomainDnsResponse(query: ByteArray): ByteArray? {
        if (query.size < 12) return null
        // Locate end of first question (QNAME + 4 bytes for QTYPE & QCLASS)
        var pos = 12
        while (pos < query.size) {
            val len = query[pos].toInt() and 0xFF
            if (len == 0) {
                pos += 1
                break
            }
            if ((len and 0xC0) == 0xC0) {
                pos += 2
                break
            }
            pos += 1 + len
        }
        val questionEnd = pos + 4
        if (questionEnd > query.size) return null

        val resp = ByteArray(questionEnd)
        // Copy Transaction ID
        resp[0] = query[0]
        resp[1] = query[1]
        // Flags: QR=1, preserve Opcode (bits 6..3) & RD (bit 0), AA=0, TC=0
        resp[2] = ((query[2].toInt() and 0x79) or 0x80).toByte()
        // RA=1, Z=0, RCODE=3 (NXDOMAIN)
        resp[3] = 0x83.toByte()
        // QDCOUNT = 1
        resp[4] = 0
        resp[5] = 1
        // ANCOUNT = 0, NSCOUNT = 0, ARCOUNT = 0
        for (i in 6..11) resp[i] = 0
        // Copy Question section verbatim
        System.arraycopy(query, 12, resp, 12, questionEnd - 12)
        return resp
    }

    /**
     * Wraps a DNS response payload back into an IPv4/UDP or IPv6/UDP packet
     * addressed from original dst -> original src.
     */
    fun buildUdpResponsePacket(request: ParsedUdpPacket, responsePayload: ByteArray): ByteArray {
        return if (request.ipVersion == 4) {
            buildIpv4UdpPacket(
                srcIp = request.dstIp,
                dstIp = request.srcIp,
                srcPort = request.dstPort,
                dstPort = request.srcPort,
                payload = responsePayload
            )
        } else {
            buildIpv6UdpPacket(
                srcIp = request.dstIp,
                dstIp = request.srcIp,
                srcPort = request.dstPort,
                dstPort = request.srcPort,
                payload = responsePayload
            )
        }
    }

    fun buildIpv4UdpPacket(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray
    ): ByteArray {
        val udpLen = 8 + payload.size
        val totalLen = 20 + udpLen
        val buf = ByteArray(totalLen)

        // IPv4 Header (20 bytes)
        buf[0] = 0x45.toByte() // Version 4, IHL 5
        buf[1] = 0x00          // DSCP/ECN
        writeUint16(buf, 2, totalLen)
        writeUint16(buf, 4, 0) // Identification
        buf[6] = 0x40.toByte() // Don't Fragment
        buf[7] = 0x00
        buf[8] = 64            // TTL
        buf[9] = PROTO_UDP.toByte()
        buf[10] = 0            // Header checksum placeholder
        buf[11] = 0
        System.arraycopy(srcIp, 0, buf, 12, 4)
        System.arraycopy(dstIp, 0, buf, 16, 4)

        val ipChecksum = computeChecksum(buf, 0, 20)
        writeUint16(buf, 10, ipChecksum)

        // UDP Header (8 bytes)
        writeUint16(buf, 20, srcPort)
        writeUint16(buf, 22, dstPort)
        writeUint16(buf, 24, udpLen)
        writeUint16(buf, 26, 0) // Checksum placeholder
        System.arraycopy(payload, 0, buf, 28, payload.size)

        val udpChecksum = computeIpv4UdpChecksum(srcIp, dstIp, buf, 20, udpLen)
        writeUint16(buf, 26, udpChecksum)

        return buf
    }

    fun buildIpv6UdpPacket(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray
    ): ByteArray {
        val udpLen = 8 + payload.size
        val totalLen = 40 + udpLen
        val buf = ByteArray(totalLen)

        // IPv6 Header (40 bytes)
        buf[0] = 0x60.toByte() // Version 6
        buf[1] = 0
        buf[2] = 0
        buf[3] = 0
        writeUint16(buf, 4, udpLen) // Payload length
        buf[6] = PROTO_UDP.toByte() // Next Header = UDP
        buf[7] = 64                 // Hop Limit
        System.arraycopy(srcIp, 0, buf, 8, 16)
        System.arraycopy(dstIp, 0, buf, 24, 16)

        // UDP Header (8 bytes)
        writeUint16(buf, 40, srcPort)
        writeUint16(buf, 42, dstPort)
        writeUint16(buf, 44, udpLen)
        writeUint16(buf, 46, 0)
        System.arraycopy(payload, 0, buf, 48, payload.size)

        val udpChecksum = computeIpv6UdpChecksum(srcIp, dstIp, buf, 40, udpLen)
        writeUint16(buf, 46, udpChecksum)

        return buf
    }

    fun computeChecksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var i = offset
        val end = offset + length
        while (i + 1 < end) {
            val word = ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            sum += word
            i += 2
        }
        if (i < end) {
            sum += ((data[i].toInt() and 0xFF) shl 8)
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return (sum.inv() and 0xFFFF).toInt()
    }

    private fun computeIpv4UdpChecksum(
        srcIp: ByteArray,
        dstIp: ByteArray,
        udpSegment: ByteArray,
        udpOffset: Int,
        udpLen: Int
    ): Int {
        val pseudo = ByteBuffer.allocate(12 + udpLen)
        pseudo.put(srcIp, 0, 4)
        pseudo.put(dstIp, 0, 4)
        pseudo.put(0.toByte())
        pseudo.put(PROTO_UDP.toByte())
        pseudo.putShort(udpLen.toShort())
        pseudo.put(udpSegment, udpOffset, udpLen)
        val arr = pseudo.array()
        val cs = computeChecksum(arr, 0, arr.size)
        return if (cs == 0) 0xFFFF else cs
    }

    private fun computeIpv6UdpChecksum(
        srcIp: ByteArray,
        dstIp: ByteArray,
        udpSegment: ByteArray,
        udpOffset: Int,
        udpLen: Int
    ): Int {
        val pseudo = ByteBuffer.allocate(40 + udpLen)
        pseudo.put(srcIp, 0, 16)
        pseudo.put(dstIp, 0, 16)
        pseudo.putInt(udpLen)
        pseudo.put(0.toByte())
        pseudo.put(0.toByte())
        pseudo.put(0.toByte())
        pseudo.put(PROTO_UDP.toByte())
        pseudo.put(udpSegment, udpOffset, udpLen)
        val arr = pseudo.array()
        val cs = computeChecksum(arr, 0, arr.size)
        return if (cs == 0) 0xFFFF else cs
    }

    private fun readUint16(buf: ByteArray, offset: Int): Int {
        return ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)
    }

    private fun writeUint16(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 1] = (value and 0xFF).toByte()
    }
}
