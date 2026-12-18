package com.webguard.parental.vpn

/**
 * Extracts target hostnames from TLS ClientHello (SNI extension, TLS 1.0–1.3 including
 * large post-quantum key shares) and plaintext HTTP requests (Host header).
 */
object TlsSniParser {

    /**
     * Attempts to extract the hostname from either a TLS ClientHello or an HTTP request.
     */
    fun extractHost(data: ByteArray, length: Int): String? {
        if (length <= 0) return null
        return if ((data[0].toInt() and 0xFF) == 0x16) {
            extractTlsSni(data, length)
        } else {
            extractHttpHost(data, length)
        }
    }

    /**
     * Parses a TLS record containing a ClientHello handshake message and extracts
     * the Server Name Indication (SNI, extension type 0x0000) hostname.
     */
    fun extractTlsSni(data: ByteArray, length: Int): String? {
        if (length < 43) return null
        // TLS Record Header: ContentType=0x16 (Handshake), Version(2), Length(2)
        if ((data[0].toInt() and 0xFF) != 0x16) return null
        val recordLen = readUint16(data, 3)
        val recordEnd = minOf(length, 5 + recordLen)
        if (recordEnd < 43) return null

        var pos = 5
        // Handshake Header: HandshakeType=0x01 (ClientHello), Length(3)
        if ((data[pos].toInt() and 0xFF) != 0x01) return null
        pos += 4

        // ClientVersion (2) + Random (32)
        pos += 34
        if (pos >= recordEnd) return null

        // Session ID length (1) + Session ID
        val sessionIdLen = data[pos].toInt() and 0xFF
        pos += 1 + sessionIdLen
        if (pos + 2 > recordEnd) return null

        // Cipher Suites length (2) + Cipher Suites
        val cipherSuitesLen = readUint16(data, pos)
        pos += 2 + cipherSuitesLen
        if (pos + 1 > recordEnd) return null

        // Compression Methods length (1) + Compression Methods
        val compMethodsLen = data[pos].toInt() and 0xFF
        pos += 1 + compMethodsLen
        if (pos + 2 > recordEnd) return null

        // Extensions total length (2)
        val extensionsLen = readUint16(data, pos)
        pos += 2
        val extensionsEnd = minOf(recordEnd, pos + extensionsLen)

        while (pos + 4 <= extensionsEnd) {
            val extType = readUint16(data, pos)
            val extLen = readUint16(data, pos + 2)
            pos += 4
            if (pos + extLen > extensionsEnd) break

            if (extType == 0x0000) { // server_name extension
                if (extLen < 5) return null
                val listLen = readUint16(data, pos)
                var sniPos = pos + 2
                val sniEnd = minOf(pos + extLen, sniPos + listLen)
                while (sniPos + 3 <= sniEnd) {
                    val nameType = data[sniPos].toInt() and 0xFF
                    val nameLen = readUint16(data, sniPos + 1)
                    sniPos += 3
                    if (sniPos + nameLen > sniEnd) break
                    if (nameType == 0x00 && nameLen > 0) { // host_name
                        return String(data, sniPos, nameLen, Charsets.US_ASCII).lowercase()
                    }
                    sniPos += nameLen
                }
            }
            pos += extLen
        }
        return null
    }

    /**
     * Extracts the Host header from a plaintext HTTP/1.x request.
     */
    fun extractHttpHost(data: ByteArray, length: Int): String? {
        val text = String(data, 0, minOf(length, 4096), Charsets.ISO_8859_1)
        val firstSpace = text.indexOf(' ')
        if (firstSpace <= 0 || firstSpace > 10) return null
        val method = text.substring(0, firstSpace)
        if (method !in HTTP_METHODS) return null

        val lines = text.split("\r\n", "\n")
        for (i in 1 until lines.size) {
            val line = lines[i]
            if (line.isEmpty()) break
            if (line.startsWith("Host:", ignoreCase = true)) {
                var host = line.substring(5).trim().lowercase()
                if (host.startsWith("[")) {
                    // IPv6 literal, ignore
                    return null
                }
                val colon = host.indexOf(':')
                if (colon > 0) host = host.substring(0, colon)
                return host.ifEmpty { null }
            }
        }
        return null
    }

    private fun readUint16(buf: ByteArray, offset: Int): Int {
        return ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)
    }

    private val HTTP_METHODS = setOf("GET", "POST", "HEAD", "PUT", "DELETE", "OPTIONS", "PATCH", "CONNECT")
}
