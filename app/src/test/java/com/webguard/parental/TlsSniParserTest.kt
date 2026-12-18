package com.webguard.parental

import com.webguard.parental.vpn.TlsSniParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream

class TlsSniParserTest {

    private fun buildClientHello(hostname: String, extraPaddingExtensionBytes: Int = 0): ByteArray {
        val extensions = ByteArrayOutputStream()

        // Optional large dummy extension (simulating Chrome post-quantum ML-KEM key share ~1200 bytes)
        if (extraPaddingExtensionBytes > 0) {
            extensions.write(0x00); extensions.write(0x33) // key_share type
            extensions.write((extraPaddingExtensionBytes ushr 8) and 0xFF)
            extensions.write(extraPaddingExtensionBytes and 0xFF)
            extensions.write(ByteArray(extraPaddingExtensionBytes) { 0x42 })
        }

        // SNI extension (type 0x0000)
        val nameBytes = hostname.toByteArray(Charsets.US_ASCII)
        val serverNameListLen = 1 + 2 + nameBytes.size
        val extLen = 2 + serverNameListLen
        extensions.write(0x00); extensions.write(0x00) // type = server_name
        extensions.write((extLen ushr 8) and 0xFF); extensions.write(extLen and 0xFF)
        extensions.write((serverNameListLen ushr 8) and 0xFF); extensions.write(serverNameListLen and 0xFF)
        extensions.write(0x00) // host_name
        extensions.write((nameBytes.size ushr 8) and 0xFF); extensions.write(nameBytes.size and 0xFF)
        extensions.write(nameBytes)

        val extBytes = extensions.toByteArray()

        val body = ByteArrayOutputStream()
        body.write(0x03); body.write(0x03) // TLS 1.2 legacy version
        body.write(ByteArray(32) { 0x11 }) // Random
        body.write(32); body.write(ByteArray(32) { 0x22 }) // Session ID
        body.write(0x00); body.write(0x04) // Cipher suites len = 4
        body.write(byteArrayOf(0x13, 0x01, 0x13, 0x02))
        body.write(0x01); body.write(0x00) // Compression methods
        body.write((extBytes.size ushr 8) and 0xFF); body.write(extBytes.size and 0xFF)
        body.write(extBytes)

        val bodyBytes = body.toByteArray()
        val handshakeLen = bodyBytes.size
        val recordLen = 4 + handshakeLen

        val record = ByteArrayOutputStream()
        record.write(0x16) // Handshake
        record.write(0x03); record.write(0x01) // TLS 1.0 record version
        record.write((recordLen ushr 8) and 0xFF); record.write(recordLen and 0xFF)
        record.write(0x01) // ClientHello
        record.write((handshakeLen ushr 16) and 0xFF)
        record.write((handshakeLen ushr 8) and 0xFF)
        record.write(handshakeLen and 0xFF)
        record.write(bodyBytes)
        return record.toByteArray()
    }

    @Test
    fun extractsSniFromStandardTlsClientHello() {
        val hello = buildClientHello("www.YouTube.com")
        assertEquals("www.youtube.com", TlsSniParser.extractHost(hello, hello.size))
    }

    @Test
    fun extractsSniFromLargePostQuantumTlsClientHello() {
        // Simulates Chrome TLS 1.3 X25519MLKEM768 ClientHello (~1800 bytes)
        val hello = buildClientHello("www.google.com", extraPaddingExtensionBytes = 1500)
        assertEquals("www.google.com", TlsSniParser.extractHost(hello, hello.size))
    }

    @Test
    fun extractsHostFromHttpRequest() {
        val req = "GET /watch?v=123 HTTP/1.1\r\nHost: m.YouTube.com:80\r\nUser-Agent: Test\r\n\r\n"
            .toByteArray(Charsets.US_ASCII)
        assertEquals("m.youtube.com", TlsSniParser.extractHost(req, req.size))
    }

    @Test
    fun returnsNullForNonTlsNonHttpData() {
        val garbage = byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x05)
        assertNull(TlsSniParser.extractHost(garbage, garbage.size))
    }
}
