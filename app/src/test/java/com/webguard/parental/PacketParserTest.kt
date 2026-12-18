package com.webguard.parental

import com.webguard.parental.vpn.PacketParser
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetAddress

class PacketParserTest {

    private fun buildDnsQuery(domain: String, txId: Int = 0x1234): ByteArray {
        val out = ByteArrayOutputStream()
        // Header (12 bytes)
        out.write((txId ushr 8) and 0xFF)
        out.write(txId and 0xFF)
        out.write(0x01) // RD=1
        out.write(0x00)
        out.write(0x00); out.write(0x01) // QDCOUNT=1
        out.write(0x00); out.write(0x00) // ANCOUNT=0
        out.write(0x00); out.write(0x00) // NSCOUNT=0
        out.write(0x00); out.write(0x00) // ARCOUNT=0
        for (label in domain.split('.')) {
            out.write(label.length)
            out.write(label.toByteArray(Charsets.US_ASCII))
        }
        out.write(0x00) // root terminator
        out.write(0x00); out.write(0x01) // QTYPE=A
        out.write(0x00); out.write(0x01) // QCLASS=IN
        return out.toByteArray()
    }

    @Test
    fun parsesIpv4DnsQueryAndBuildsValidNxDomainResponse() {
        val dnsQuery = buildDnsQuery("www.YouTube.com", txId = 0xABCD)
        val srcIp = InetAddress.getByName("10.111.222.2").address
        val dstIp = InetAddress.getByName("10.111.222.1").address
        val rawReq = PacketParser.buildIpv4UdpPacket(srcIp, dstIp, 54321, 53, dnsQuery)

        val parsed = PacketParser.parseUdpPacket(rawReq, rawReq.size)
        assertNotNull(parsed)
        assertEquals(4, parsed!!.ipVersion)
        assertEquals(54321, parsed.srcPort)
        assertEquals(53, parsed.dstPort)
        assertEquals("www.youtube.com", PacketParser.extractDnsQueryDomain(parsed.payload))

        // Verify IPv4 header checksum validates to 0
        assertEquals(0, PacketParser.computeChecksum(rawReq, 0, 20))

        val nx = PacketParser.buildNxDomainDnsResponse(parsed.payload)
        assertNotNull(nx)
        assertEquals(0xAB.toByte(), nx!![0])
        assertEquals(0xCD.toByte(), nx[1])
        assertEquals(0x81.toByte(), nx[2]) // QR=1, RD=1
        assertEquals(0x83.toByte(), nx[3]) // RA=1, RCODE=3 (NXDOMAIN)

        val rawResp = PacketParser.buildUdpResponsePacket(parsed, nx)
        val parsedResp = PacketParser.parseUdpPacket(rawResp, rawResp.size)
        assertNotNull(parsedResp)
        assertArrayEquals(dstIp, parsedResp!!.srcIp)
        assertArrayEquals(srcIp, parsedResp.dstIp)
        assertEquals(53, parsedResp.srcPort)
        assertEquals(54321, parsedResp.dstPort)
        assertEquals(0, PacketParser.computeChecksum(rawResp, 0, 20))
    }

    @Test
    fun parsesIpv6DnsQueryAndBuildsResponsePacket() {
        val dnsQuery = buildDnsQuery("m.google.com", txId = 0x4242)
        val srcIp = InetAddress.getByName("fd00:dead:beef::2").address
        val dstIp = InetAddress.getByName("fd00:dead:beef::1").address
        val rawReq = PacketParser.buildIpv6UdpPacket(srcIp, dstIp, 40000, 53, dnsQuery)

        val parsed = PacketParser.parseUdpPacket(rawReq, rawReq.size)
        assertNotNull(parsed)
        assertEquals(6, parsed!!.ipVersion)
        assertEquals("m.google.com", PacketParser.extractDnsQueryDomain(parsed.payload))

        val nx = PacketParser.buildNxDomainDnsResponse(parsed.payload)!!
        val rawResp = PacketParser.buildUdpResponsePacket(parsed, nx)
        val parsedResp = PacketParser.parseUdpPacket(rawResp, rawResp.size)
        assertNotNull(parsedResp)
        assertEquals(6, parsedResp!!.ipVersion)
        assertArrayEquals(dstIp, parsedResp.srcIp)
        assertArrayEquals(srcIp, parsedResp.dstIp)
        assertEquals(53, parsedResp.srcPort)
        assertEquals(40000, parsedResp.dstPort)
    }
}
