package com.magdytawfik.adshield

import com.magdytawfik.adshield.vpn.DnsPackets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Builds real DNS query packets, runs them through the codec, and checks the answers the tunnel
 * would write back: 0.0.0.0 for A, :: for AAAA, NXDOMAIN for other types, with correct lengths.
 */
class DnsPacketsTest {

    private fun dnsQuery(name: String, type: Int, id: Int = 0x1234): ByteArray {
        val labels = name.split('.').filter { it.isNotEmpty() }
        val size = 12 + labels.sumOf { it.length + 1 } + 1 + 4
        val out = ByteArray(size)
        DnsPackets.writeU16(out, 0, id)
        DnsPackets.writeU16(out, 2, 0x0100) // RD
        DnsPackets.writeU16(out, 4, 1)
        var offset = 12
        for (label in labels) {
            out[offset] = label.length.toByte()
            offset++
            for (c in label) {
                out[offset] = c.code.toByte()
                offset++
            }
        }
        out[offset] = 0
        offset++
        DnsPackets.writeU16(out, offset, type)
        DnsPackets.writeU16(out, offset + 2, 1)
        return out
    }

    private fun ipv4UdpPacket(payload: ByteArray, sourceIp: String = "192.168.1.24"): ByteArray {
        val packet = ByteArray(20 + 8 + payload.size)
        packet[0] = 0x45
        DnsPackets.writeU16(packet, 2, packet.size)
        packet[8] = 64
        packet[9] = 17
        val src = sourceIp.split('.').map { it.toInt().toByte() }
        for (i in 0..3) packet[12 + i] = src[i]
        // destination: our fake DNS server 10.111.222.2
        packet[16] = 10
        packet[17] = 111.toByte()
        packet[18] = 222.toByte()
        packet[19] = 2
        DnsPackets.writeU16(packet, 20, 40123) // source port
        DnsPackets.writeU16(packet, 22, 53)
        DnsPackets.writeU16(packet, 24, 8 + payload.size)
        DnsPackets.writeU16(packet, 26, 0)
        System.arraycopy(payload, 0, packet, 28, payload.size)
        return packet
    }

    private fun ipv6UdpPacket(payload: ByteArray): ByteArray {
        val packet = ByteArray(40 + 8 + payload.size)
        packet[0] = 0x60
        DnsPackets.writeU16(packet, 4, 8 + payload.size)
        packet[6] = 17
        packet[7] = 64
        // source fd00:111:222::9
        packet[8] = 0xfd.toByte()
        packet[9] = 0x00
        packet[10] = 0x01
        packet[11] = 0x11
        packet[12] = 0x02
        packet[13] = 0x22
        packet[23] = 0x09
        // destination fd00:111:222::2
        packet[24] = 0xfd.toByte()
        packet[25] = 0x00
        packet[26] = 0x01
        packet[27] = 0x11
        packet[28] = 0x02
        packet[29] = 0x22
        packet[39] = 0x02
        DnsPackets.writeU16(packet, 40, 40123)
        DnsPackets.writeU16(packet, 42, 53)
        DnsPackets.writeU16(packet, 44, 8 + payload.size)
        System.arraycopy(payload, 0, packet, 48, payload.size)
        return packet
    }

    @Test
    fun parsesIpv4UdpDnsQuery() {
        val payload = dnsQuery("ads.example.com", DnsPackets.TYPE_A)
        val inbound = DnsPackets.parseInbound(ipv4UdpPacket(payload), 20 + 8 + payload.size)
        assertNotNull(inbound)
        assertEquals(4, inbound!!.ipVersion)
        assertEquals(17, inbound.protocol)
        assertEquals(53, inbound.destPort)
        assertEquals(40123, inbound.sourcePort)

        val question = DnsPackets.parseDns(inbound.dnsPayload)
        assertNotNull(question)
        assertEquals("ads.example.com", question!!.name)
        assertEquals(DnsPackets.TYPE_A, question.type)
        assertEquals(0x1234, question.id)
    }

    @Test
    fun parsesIpv6UdpDnsQuery() {
        val payload = dnsQuery("tracker.example.net", DnsPackets.TYPE_AAAA)
        val inbound = DnsPackets.parseInbound(ipv6UdpPacket(payload), 40 + 8 + payload.size)
        assertNotNull(inbound)
        assertEquals(6, inbound!!.ipVersion)
        val question = DnsPackets.parseDns(inbound.dnsPayload)
        assertEquals("tracker.example.net", question!!.name)
        assertEquals(DnsPackets.TYPE_AAAA, question.type)
    }

    @Test
    fun aQueryIsAnsweredWithZeroAddress() {
        val payload = dnsQuery("doubleclick.net", DnsPackets.TYPE_A)
        val question = DnsPackets.parseDns(payload)!!
        val response = DnsPackets.buildSinkholeResponse(question)

        assertEquals(0x1234, DnsPackets.readU16(response, 0))
        val flags = DnsPackets.readU16(response, 2)
        assertEquals(0x8000, flags and 0x8000) // QR
        assertEquals(0, flags and 0x000F) // NOERROR
        assertEquals(1, DnsPackets.readU16(response, 4)) // QDCOUNT
        assertEquals(1, DnsPackets.readU16(response, 6)) // ANCOUNT

        // Answer record sits right after the question: pointer, type, class, ttl, rdlength, rdata
        val answerOffset = 12 + question.questionBytes.size
        assertEquals(0xC00C, DnsPackets.readU16(response, answerOffset))
        assertEquals(DnsPackets.TYPE_A, DnsPackets.readU16(response, answerOffset + 2))
        assertEquals(1, DnsPackets.readU16(response, answerOffset + 4)) // class IN
        assertEquals(60L, DnsPackets.readU32(response, answerOffset + 6))
        assertEquals(4, DnsPackets.readU16(response, answerOffset + 10))
        assertEquals(0, response[answerOffset + 12].toInt())
        assertEquals(0, response[answerOffset + 15].toInt())
    }

    @Test
    fun aaaaQueryIsAnsweredWithUnspecifiedAddress() {
        val payload = dnsQuery("doubleclick.net", DnsPackets.TYPE_AAAA)
        val question = DnsPackets.parseDns(payload)!!
        val response = DnsPackets.buildSinkholeResponse(question)
        val answerOffset = 12 + question.questionBytes.size
        assertEquals(DnsPackets.TYPE_AAAA, DnsPackets.readU16(response, answerOffset + 2))
        assertEquals(16, DnsPackets.readU16(response, answerOffset + 10))
        for (i in 0 until 16) {
            assertEquals(0, response[answerOffset + 12 + i].toInt())
        }
    }

    @Test
    fun otherRecordTypesGetNxdomain() {
        val payload = dnsQuery("doubleclick.net", 15) // MX
        val question = DnsPackets.parseDns(payload)!!
        val response = DnsPackets.buildSinkholeResponse(question)
        assertEquals(3, DnsPackets.readU16(response, 2) and 0x000F)
        assertEquals(0, DnsPackets.readU16(response, 6)) // no answers
    }

    @Test
    fun udpResponseIsAddressableBackToTheClient() {
        val payload = dnsQuery("ads.example.com", DnsPackets.TYPE_A)
        val inbound = DnsPackets.parseInbound(ipv4UdpPacket(payload), 20 + 8 + payload.size)!!
        val answer = DnsPackets.buildSinkholeResponse(DnsPackets.parseDns(inbound.dnsPayload)!!)
        val response = DnsPackets.buildUdpResponse(inbound, answer)

        // Version/IHL and protocol
        assertEquals(0x45, response[0].toInt())
        assertEquals(17, response[9].toInt())
        // Total length covers the whole packet
        assertEquals(response.size, DnsPackets.readU16(response, 2))
        // Source is our fake DNS server, destination is the client
        assertEquals(10, response[12].toInt())
        assertEquals(2, response[15].toInt())
        assertEquals(192, response[16].toInt() and 0xFF)
        assertEquals(24, response[19].toInt())
        // Ports are swapped
        assertEquals(53, DnsPackets.readU16(response, 20))
        assertEquals(40123, DnsPackets.readU16(response, 22))
        // UDP length field matches payload
        assertEquals(8 + answer.size, DnsPackets.readU16(response, 24))
        // The DNS answer survived the wrap
        assertEquals(0x1234, DnsPackets.readU16(response, 28))
    }

    @Test
    fun ipv6ResponseCarriesChecksum() {
        val payload = dnsQuery("ads.example.com", DnsPackets.TYPE_AAAA)
        val inbound = DnsPackets.parseInbound(ipv6UdpPacket(payload), 40 + 8 + payload.size)!!
        val answer = DnsPackets.buildSinkholeResponse(DnsPackets.parseDns(inbound.dnsPayload)!!)
        val response = DnsPackets.buildUdpResponse(inbound, answer)
        assertEquals(0x60, response[0].toInt())
        // UDP checksum is mandatory for IPv6 and must not be zero
        assertTrue(DnsPackets.readU16(response, 46) != 0)
    }

    @Test
    fun tcpSegmentHasLengthPrefixAndFlags() {
        val payload = dnsQuery("ads.example.com", DnsPackets.TYPE_A)
        val inbound = DnsPackets.parseInbound(ipv4UdpPacket(payload), 20 + 8 + payload.size)!!
        val answer = DnsPackets.buildSinkholeResponse(DnsPackets.parseDns(inbound.dnsPayload)!!)
        val framed = ByteArray(answer.size + 2)
        DnsPackets.writeU16(framed, 0, answer.size)
        System.arraycopy(answer, 0, framed, 2, answer.size)
        val segment = DnsPackets.buildTcpSegment(
            inbound,
            sequence = 100,
            acknowledgement = 200,
            flags = DnsPackets.FLAG_PSH or DnsPackets.FLAG_ACK,
            dnsPayload = framed
        )
        assertEquals(6, segment[9].toInt())
        assertEquals(53, DnsPackets.readU16(segment, 20))
        assertEquals(0x18, segment[33].toInt() and 0xFF) // PSH|ACK
        assertEquals(answer.size, DnsPackets.readU16(segment, 40))
    }

    @Test
    fun malformedPacketsAreRejectedInsteadOfCrashing() {
        assertNull(DnsPackets.parseInbound(ByteArray(4), 4))
        assertNull(DnsPackets.parseInbound(ByteArray(40), 40))
        assertNull(DnsPackets.parseDns(ByteArray(3)))
    }
}
