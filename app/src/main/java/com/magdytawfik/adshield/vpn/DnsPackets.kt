package com.magdytawfik.adshield.vpn

/**
 * Minimal IPv4/IPv6 + UDP/TCP + DNS codec, written by hand because the VPN loop sits on the
 * hottest path in the app and a general networking stack would be far too heavy.
 *
 * Only what DNS needs is supported: reading the DNS payload out of a packet and writing a
 * response back into the tun with correct lengths and checksums. No general TCP stack.
 */
object DnsPackets {

    const val PROTO_TCP = 6
    const val PROTO_UDP = 17

    const val TYPE_A = 1
    const val TYPE_AAAA = 28

    private const val DNS_HEADER_SIZE = 12

    const val RCODE_SERVFAIL = 2
    const val RCODE_NXDOMAIN = 3

    /** A parsed inbound packet carrying a DNS message. */
    class Inbound(
        val ipVersion: Int,
        val protocol: Int,
        val sourceAddress: ByteArray,
        val sourcePort: Int,
        val destAddress: ByteArray,
        val destPort: Int,
        val dnsPayload: ByteArray,
        val tcpSeq: Long,
        val tcpAck: Long,
        val tcpFlags: Int,
        val tcpWindow: Int
    ) {
        val isTcpSyn: Boolean get() = protocol == PROTO_TCP && tcpFlags and FLAG_SYN != 0 && tcpFlags and FLAG_ACK == 0
        val isTcpFin: Boolean get() = protocol == PROTO_TCP && tcpFlags and FLAG_FIN != 0
        val hasTcpPayload: Boolean get() = protocol == PROTO_TCP && dnsPayload.isNotEmpty()
    }

    const val FLAG_FIN = 0x01
    const val FLAG_SYN = 0x02
    const val FLAG_RST = 0x04
    const val FLAG_PSH = 0x08
    const val FLAG_ACK = 0x10

    /** A parsed DNS question, plus the raw question bytes so a reply can echo them verbatim. */
    class DnsQuestion(
        val id: Int,
        val flags: Int,
        val name: String,
        val type: Int,
        val questionBytes: ByteArray
    ) {
        val isQuery: Boolean get() = flags and 0x8000 == 0
    }

    // ---------------------------------------------------------------- packet parsing

    fun parseInbound(buffer: ByteArray, length: Int): Inbound? {
        if (length < 20) return null
        val version = (buffer[0].toInt() and 0xF0) shr 4
        return when (version) {
            4 -> parseIpv4(buffer, length)
            6 -> parseIpv6(buffer, length)
            else -> null
        }
    }

    private fun parseIpv4(buffer: ByteArray, length: Int): Inbound? {
        val ihl = (buffer[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl + 8) return null
        val protocol = buffer[9].toInt() and 0xFF
        if (protocol != PROTO_UDP && protocol != PROTO_TCP) return null
        val totalLength = readU16(buffer, 2)
        val packetEnd = if (totalLength in (ihl + 8)..length) totalLength else length
        val source = ByteArray(4)
        val dest = ByteArray(4)
        System.arraycopy(buffer, 12, source, 0, 4)
        System.arraycopy(buffer, 16, dest, 0, 4)
        return parseTransport(4, protocol, buffer, ihl, packetEnd, source, dest)
    }

    private fun parseIpv6(buffer: ByteArray, length: Int): Inbound? {
        if (length < 48) return null
        val nextHeader = buffer[6].toInt() and 0xFF
        val payloadLength = readU16(buffer, 4)
        val packetEnd = if (payloadLength > 0 && 40 + payloadLength <= length) 40 + payloadLength else length
        val source = ByteArray(16)
        val dest = ByteArray(16)
        System.arraycopy(buffer, 8, source, 0, 16)
        System.arraycopy(buffer, 24, dest, 0, 16)
        // Extension headers are rare for DNS clients; if present, walk them.
        var offset = 40
        var header = nextHeader
        var hops = 0
        while (header != PROTO_UDP && header != PROTO_TCP && hops < 4 && offset + 8 <= packetEnd) {
            val extensionLength = (buffer[offset + 1].toInt() and 0xFF)
            header = buffer[offset].toInt() and 0xFF
            offset += (extensionLength + 1) * 8
            hops++
        }
        if (header != PROTO_UDP && header != PROTO_TCP) return null
        return parseTransport(6, header, buffer, offset, packetEnd, source, dest)
    }

    private fun parseTransport(
        ipVersion: Int,
        protocol: Int,
        buffer: ByteArray,
        offset: Int,
        packetEnd: Int,
        source: ByteArray,
        dest: ByteArray
    ): Inbound? {
        if (offset + 8 > packetEnd) return null
        return if (protocol == PROTO_UDP) {
            val sourcePort = readU16(buffer, offset)
            val destPort = readU16(buffer, offset + 2)
            val udpLength = readU16(buffer, offset + 4)
            val end = if (udpLength in 8..(packetEnd - offset)) offset + udpLength else packetEnd
            val payload = ByteArray((end - offset - 8).coerceAtLeast(0))
            if (payload.isNotEmpty()) System.arraycopy(buffer, offset + 8, payload, 0, payload.size)
            Inbound(ipVersion, protocol, source, sourcePort, dest, destPort, payload, 0, 0, 0, 0)
        } else {
            val sourcePort = readU16(buffer, offset)
            val destPort = readU16(buffer, offset + 2)
            val seq = readU32(buffer, offset + 4)
            val ack = readU32(buffer, offset + 8)
            val dataOffset = ((buffer[offset + 12].toInt() and 0xF0) shr 4) * 4
            val flags = buffer[offset + 13].toInt() and 0xFF
            val window = readU16(buffer, offset + 14)
            val payloadStart = offset + dataOffset
            val payload = if (payloadStart < packetEnd) {
                ByteArray(packetEnd - payloadStart).also {
                    System.arraycopy(buffer, payloadStart, it, 0, it.size)
                }
            } else {
                ByteArray(0)
            }
            Inbound(ipVersion, protocol, source, sourcePort, dest, destPort, payload, seq, ack, flags, window)
        }
    }

    // ---------------------------------------------------------------- DNS message parsing

    /**
     * Builds a minimal recursive query, used to prove a DoH endpoint answers before the app saves
     * it. The id is fixed on purpose: the reply is checked against it.
     */
    fun buildQuery(name: String, type: Int = TYPE_A, id: Int = 0x4242): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        out.write((id ushr 8) and 0xFF)
        out.write(id and 0xFF)
        out.write(0x01) // standard query, recursion desired
        out.write(0x00)
        out.write(0x00); out.write(0x01) // one question
        out.write(0x00); out.write(0x00); out.write(0x00); out.write(0x00)
        out.write(0x00); out.write(0x00)
        for (label in name.trim('.').split('.')) {
            out.write(label.length)
            out.write(label.toByteArray(Charsets.US_ASCII))
        }
        out.write(0x00)
        out.write((type ushr 8) and 0xFF); out.write(type and 0xFF)
        out.write(0x00); out.write(0x01) // class IN
        return out.toByteArray()
    }

    /** True when [response] is a reply to [query]: same id, a response bit, and the same question. */
    fun looksLikeAnswer(response: ByteArray, query: ByteArray): Boolean {
        if (response.size < 12 || query.size < 12) return false
        if (response[0] != query[0] || response[1] != query[1]) return false
        val flags = ((response[2].toInt() and 0xFF) shl 8) or (response[3].toInt() and 0xFF)
        if (flags and 0x8000 == 0) return false // not a response
        if (flags and 0x000F != 0) return false // an error rcode is not a working endpoint
        val questions = ((response[4].toInt() and 0xFF) shl 8) or (response[5].toInt() and 0xFF)
        if (questions < 1) return false
        // The question section starts at byte 12 in both messages; compare it byte for byte.
        val questionEnd = query.size
        if (response.size < questionEnd) return false
        for (i in 12 until questionEnd) {
            if (response[i] != query[i]) return false
        }
        return true
    }

    fun parseDns(payload: ByteArray): DnsQuestion? {
        if (payload.size < DNS_HEADER_SIZE) return null
        val id = readU16(payload, 0)
        val flags = readU16(payload, 2)
        var offset = DNS_HEADER_SIZE
        val name = StringBuilder()
        var jumps = 0
        var cursor = offset
        while (cursor < payload.size) {
            val labelLength = payload[cursor].toInt() and 0xFF
            if (labelLength == 0) {
                cursor++
                break
            }
            if (labelLength and 0xC0 == 0xC0) {
                if (cursor + 1 >= payload.size || jumps > 8) return null
                val pointer = ((labelLength and 0x3F) shl 8) or (payload[cursor + 1].toInt() and 0xFF)
                jumps++
                cursor = pointer
                continue
            }
            if (cursor + 1 + labelLength > payload.size) return null
            if (name.isNotEmpty()) name.append('.')
            for (i in 0 until labelLength) {
                name.append((payload[cursor + 1 + i].toInt() and 0xFF).toChar())
            }
            cursor += 1 + labelLength
        }
        if (cursor + 4 > payload.size) return null
        val type = readU16(payload, cursor)
        val questionEnd = cursor + 4
        val questionBytes = ByteArray(questionEnd - DNS_HEADER_SIZE)
        System.arraycopy(payload, DNS_HEADER_SIZE, questionBytes, 0, questionBytes.size)
        return DnsQuestion(id, flags, name.toString().lowercase(), type, questionBytes)
    }

    // ---------------------------------------------------------------- DNS response building

    /**
     * A reply pointing the name at an unusable address: 0.0.0.0 for A, :: for AAAA.
     * Any other record type is answered with NXDOMAIN, which is what a DNS sinkhole does for
     * MX/TXT/HTTPS lookups of a blocked name.
     */
    fun buildSinkholeResponse(question: DnsQuestion): ByteArray {
        if (question.type != TYPE_A && question.type != TYPE_AAAA) return buildNxdomainResponse(question)
        val addressLength = if (question.type == TYPE_AAAA) 16 else 4
        val answerType = question.type
        val answerRecordLength = 12 + addressLength
        val response = ByteArray(DNS_HEADER_SIZE + question.questionBytes.size + answerRecordLength)
        writeU16(response, 0, question.id)
        // QR=1, RD copied, RA=1, RCODE=0
        val flags = 0x8000 or (question.flags and 0x0100) or 0x0080
        writeU16(response, 2, flags)
        writeU16(response, 4, 1) // QDCOUNT
        writeU16(response, 6, 1) // ANCOUNT
        writeU16(response, 8, 0)
        writeU16(response, 10, 0)
        System.arraycopy(question.questionBytes, 0, response, DNS_HEADER_SIZE, question.questionBytes.size)
        var offset = DNS_HEADER_SIZE + question.questionBytes.size
        writeU16(response, offset, 0xC00C) // pointer to the question name
        offset += 2
        writeU16(response, offset, answerType)
        offset += 2
        writeU16(response, offset, 1) // IN
        offset += 2
        writeU32(response, offset, 60L) // short TTL so a change of mind takes effect quickly
        offset += 4
        writeU16(response, offset, addressLength)
        offset += 2
        // rdata is already zero-filled: 0.0.0.0 / ::
        return response
    }

    /** NXDOMAIN for record types we cannot answer meaningfully (MX, TXT, HTTPS, ...). */
    fun buildNxdomainResponse(question: DnsQuestion): ByteArray = buildErrorResponse(question, RCODE_NXDOMAIN)

    /** SERVFAIL, used when every upstream failed so the client retries instead of hanging. */
    fun buildServfailResponse(question: DnsQuestion): ByteArray = buildErrorResponse(question, RCODE_SERVFAIL)

    fun buildErrorResponse(question: DnsQuestion, rcode: Int): ByteArray {
        val response = ByteArray(DNS_HEADER_SIZE + question.questionBytes.size)
        writeU16(response, 0, question.id)
        val flags = 0x8000 or (question.flags and 0x0100) or 0x0080 or (rcode and 0x0F)
        writeU16(response, 2, flags)
        writeU16(response, 4, 1)
        System.arraycopy(question.questionBytes, 0, response, DNS_HEADER_SIZE, question.questionBytes.size)
        return response
    }

    // ---------------------------------------------------------------- response packets

    /** Wraps [dnsPayload] in IP+UDP headers addressed back to the client. */
    fun buildUdpResponse(query: Inbound, dnsPayload: ByteArray): ByteArray {
        val udpLength = 8 + dnsPayload.size
        return if (query.ipVersion == 4) {
            buildIpv4Packet(query.destAddress, query.sourceAddress, PROTO_UDP, udpLength) { packet, offset ->
                writeU16(packet, offset, query.destPort)
                writeU16(packet, offset + 2, query.sourcePort)
                writeU16(packet, offset + 4, udpLength)
                writeU16(packet, offset + 6, 0)
                System.arraycopy(dnsPayload, 0, packet, offset + 8, dnsPayload.size)
                val checksum = udpChecksum(packet, offset, udpLength, query.destAddress, query.sourceAddress, false)
                writeU16(packet, offset + 6, if (checksum == 0) 0xFFFF else checksum)
            }
        } else {
            buildIpv6Packet(query.destAddress, query.sourceAddress, PROTO_UDP, udpLength) { packet, offset ->
                writeU16(packet, offset, query.destPort)
                writeU16(packet, offset + 2, query.sourcePort)
                writeU16(packet, offset + 4, udpLength)
                writeU16(packet, offset + 6, 0)
                System.arraycopy(dnsPayload, 0, packet, offset + 8, dnsPayload.size)
                val checksum = udpChecksum(packet, offset, udpLength, query.destAddress, query.sourceAddress, true)
                writeU16(packet, offset + 6, if (checksum == 0) 0xFFFF else checksum)
            }
        }
    }

    /** Wraps a TCP segment carrying [dnsPayload] (already length-prefixed) back to the client. */
    fun buildTcpSegment(
        query: Inbound,
        sequence: Long,
        acknowledgement: Long,
        flags: Int,
        dnsPayload: ByteArray
    ): ByteArray {
        val tcpLength = 20 + dnsPayload.size
        return if (query.ipVersion == 4) {
            buildIpv4Packet(query.destAddress, query.sourceAddress, PROTO_TCP, tcpLength) { packet, offset ->
                writeTcpHeader(packet, offset, query.destPort, query.sourcePort, sequence, acknowledgement, flags, dnsPayload)
                val checksum = tcpChecksum(packet, offset, tcpLength, query.destAddress, query.sourceAddress, false)
                writeU16(packet, offset + 16, checksum)
            }
        } else {
            buildIpv6Packet(query.destAddress, query.sourceAddress, PROTO_TCP, tcpLength) { packet, offset ->
                writeTcpHeader(packet, offset, query.destPort, query.sourcePort, sequence, acknowledgement, flags, dnsPayload)
                val checksum = tcpChecksum(packet, offset, tcpLength, query.destAddress, query.sourceAddress, true)
                writeU16(packet, offset + 16, checksum)
            }
        }
    }

    private fun writeTcpHeader(
        packet: ByteArray,
        offset: Int,
        sourcePort: Int,
        destPort: Int,
        sequence: Long,
        acknowledgement: Long,
        flags: Int,
        payload: ByteArray
    ) {
        writeU16(packet, offset, sourcePort)
        writeU16(packet, offset + 2, destPort)
        writeU32(packet, offset + 4, sequence)
        writeU32(packet, offset + 8, acknowledgement)
        packet[offset + 12] = 0x50 // data offset 5 words
        packet[offset + 13] = flags.toByte()
        writeU16(packet, offset + 14, 65535)
        writeU16(packet, offset + 16, 0)
        writeU16(packet, offset + 18, 0)
        if (payload.isNotEmpty()) System.arraycopy(payload, 0, packet, offset + 20, payload.size)
    }

    private inline fun buildIpv4Packet(
        source: ByteArray,
        dest: ByteArray,
        protocol: Int,
        payloadLength: Int,
        fill: (ByteArray, Int) -> Unit
    ): ByteArray {
        val packet = ByteArray(20 + payloadLength)
        packet[0] = 0x45
        packet[1] = 0
        writeU16(packet, 2, 20 + payloadLength)
        writeU16(packet, 4, nextIpId())
        writeU16(packet, 6, 0x4000) // don't fragment
        packet[8] = 64
        packet[9] = protocol.toByte()
        writeU16(packet, 10, 0)
        System.arraycopy(source, 0, packet, 12, 4)
        System.arraycopy(dest, 0, packet, 16, 4)
        fill(packet, 20)
        writeU16(packet, 10, checksum(packet, 0, 20))
        return packet
    }

    private inline fun buildIpv6Packet(
        source: ByteArray,
        dest: ByteArray,
        nextHeader: Int,
        payloadLength: Int,
        fill: (ByteArray, Int) -> Unit
    ): ByteArray {
        val packet = ByteArray(40 + payloadLength)
        packet[0] = 0x60
        writeU16(packet, 4, payloadLength)
        packet[6] = nextHeader.toByte()
        packet[7] = 64
        System.arraycopy(source, 0, packet, 8, 16)
        System.arraycopy(dest, 0, packet, 24, 16)
        fill(packet, 40)
        return packet
    }

    private fun udpChecksum(
        packet: ByteArray,
        offset: Int,
        udpLength: Int,
        source: ByteArray,
        dest: ByteArray,
        ipv6: Boolean
    ): Int {
        var sum = 0L
        var i = 0
        while (i + 1 < udpLength) {
            sum += readU16(packet, offset + i).toLong()
            i += 2
        }
        if (udpLength % 2 != 0) sum += (packet[offset + udpLength - 1].toInt() and 0xFF).toLong() shl 8
        if (ipv6) {
            var j = 0
            while (j < 16) {
                sum += readU16(source, j).toLong()
                sum += readU16(dest, j).toLong()
                j += 2
            }
            sum += udpLength.toLong()
            sum += 17
        } else {
            sum += readU16(source, 0).toLong()
            sum += readU16(source, 2).toLong()
            sum += readU16(dest, 0).toLong()
            sum += readU16(dest, 2).toLong()
            sum += 17L
            sum += udpLength.toLong()
        }
        return foldChecksum(sum)
    }

    private fun tcpChecksum(
        packet: ByteArray,
        offset: Int,
        tcpLength: Int,
        source: ByteArray,
        dest: ByteArray,
        ipv6: Boolean
    ): Int {
        var sum = 0L
        var i = 0
        while (i + 1 < tcpLength) {
            sum += readU16(packet, offset + i).toLong()
            i += 2
        }
        if (tcpLength % 2 != 0) sum += (packet[offset + tcpLength - 1].toInt() and 0xFF).toLong() shl 8
        if (ipv6) {
            var j = 0
            while (j < 16) {
                sum += readU16(source, j).toLong()
                sum += readU16(dest, j).toLong()
                j += 2
            }
            sum += tcpLength.toLong()
            sum += 6
        } else {
            sum += readU16(source, 0).toLong()
            sum += readU16(source, 2).toLong()
            sum += readU16(dest, 0).toLong()
            sum += readU16(dest, 2).toLong()
            sum += 6L
            sum += tcpLength.toLong()
        }
        return foldChecksum(sum)
    }

    private fun checksum(packet: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var i = 0
        while (i + 1 < length) {
            sum += readU16(packet, offset + i).toLong()
            i += 2
        }
        if (length % 2 != 0) sum += (packet[offset + length - 1].toInt() and 0xFF).toLong() shl 8
        return foldChecksum(sum)
    }

    private fun foldChecksum(sum: Long): Int {
        var folded = sum
        while (folded shr 16 != 0L) {
            folded = (folded and 0xFFFF) + (folded shr 16)
        }
        return (folded.inv() and 0xFFFF).toInt()
    }

    private var ipIdCounter = 0

    private fun nextIpId(): Int {
        ipIdCounter = (ipIdCounter + 1) and 0xFFFF
        return ipIdCounter
    }

    fun readU16(buffer: ByteArray, offset: Int): Int =
        ((buffer[offset].toInt() and 0xFF) shl 8) or (buffer[offset + 1].toInt() and 0xFF)

    fun readU32(buffer: ByteArray, offset: Int): Long =
        ((buffer[offset].toLong() and 0xFF) shl 24) or
            ((buffer[offset + 1].toLong() and 0xFF) shl 16) or
            ((buffer[offset + 2].toLong() and 0xFF) shl 8) or
            (buffer[offset + 3].toLong() and 0xFF)

    fun writeU16(buffer: ByteArray, offset: Int, value: Int) {
        buffer[offset] = ((value shr 8) and 0xFF).toByte()
        buffer[offset + 1] = (value and 0xFF).toByte()
    }

    fun writeU32(buffer: ByteArray, offset: Int, value: Long) {
        buffer[offset] = ((value shr 24) and 0xFF).toByte()
        buffer[offset + 1] = ((value shr 16) and 0xFF).toByte()
        buffer[offset + 2] = ((value shr 8) and 0xFF).toByte()
        buffer[offset + 3] = (value and 0xFF).toByte()
    }
}
