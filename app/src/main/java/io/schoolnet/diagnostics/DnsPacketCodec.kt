package io.schoolnet.diagnostics

/**
 * Small IPv4 + UDP DNS packet bridge for the dedicated /32 DNS route.
 * Not a general-purpose TCP/UDP VPN or packet forwarder.
 */
internal object DnsPacketCodec {
    private const val MAX_DNS = 1200

    data class Question(
        val sourceIp: ByteArray,
        val destinationIp: ByteArray,
        val sourcePort: Int,
        val id: Int,
        val query: ByteArray
    )

    private fun u16(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 255) shl 8) or (data[offset + 1].toInt() and 255)

    private fun put16(data: ByteArray, offset: Int, value: Int) {
        data[offset] = (value ushr 8).toByte()
        data[offset + 1] = value.toByte()
    }

    fun decode(packet: ByteArray): Question? {
        if (packet.size < 40 || (packet[0].toInt() and 0xf0) != 0x40) return null
        val ihl = (packet[0].toInt() and 0x0f) * 4
        if (ihl < 20 || ihl + 20 > packet.size) return null
        if (packet[9].toInt() != 17) return null
        val fragment = u16(packet, 6)
        if (fragment and 0x3fff != 0) return null
        if (u16(packet, 2) > packet.size) return null
        if (u16(packet, ihl + 2) != 53) return null
        val udpLength = u16(packet, ihl + 4)
        if (udpLength < 20 || ihl + udpLength > packet.size) return null
        val dnsStart = ihl + 8
        val dns = packet.copyOfRange(dnsStart, ihl + udpLength)
        if (dns.size !in 12..MAX_DNS) return null
        if ((dns[2].toInt() and 0x80) != 0) return null // QR must indicate a question
        if ((packet[16].toInt() and 0xff) != 10 ||
            (packet[17].toInt() and 0xff) != 233 ||
            (packet[18].toInt() and 0xff) != 0 ||
            (packet[19].toInt() and 0xff) != 1) return null
        return Question(
            packet.copyOfRange(12, 16),
            packet.copyOfRange(16, 20),
            u16(packet, ihl),
            u16(dns, 0),
            dns
        )
    }

    fun servfail(question: Question): ByteArray = ByteArray(12).apply {
        put16(this, 0, question.id)
        this[2] = 0x81.toByte()
        this[3] = 0x82.toByte()
    }

    private fun checksum(bytes: ByteArray, start: Int, length: Int, initial: Long = 0L): Int {
        var sum = initial
        var i = start
        val end = start + length
        while (i + 1 < end) {
            sum += (((bytes[i].toInt() and 255) shl 8) or
                (bytes[i + 1].toInt() and 255)).toLong()
            i += 2
        }
        if (i < end) sum += ((bytes[i].toInt() and 255) shl 8).toLong()
        while (sum ushr 16 != 0L) sum = (sum and 0xffff) + (sum ushr 16)
        return (sum.inv().toInt() and 0xffff)
    }

    fun response(question: Question, candidate: ByteArray): ByteArray {
        val dns = if (candidate.size in 12..MAX_DNS &&
            u16(candidate, 0) == question.id &&
            ((candidate[2].toInt() and 0x80) != 0)
        ) candidate else servfail(question)

        val udpLength = dns.size + 8
        val total = udpLength + 20
        val packet = ByteArray(total)
        packet[0] = 0x45
        put16(packet, 2, total)
        packet[8] = 64
        packet[9] = 17
        System.arraycopy(question.destinationIp, 0, packet, 12, 4)
        System.arraycopy(question.sourceIp, 0, packet, 16, 4)
        put16(packet, 10, checksum(packet, 0, 20))
        put16(packet, 20, 53)
        put16(packet, 22, question.sourcePort)
        put16(packet, 24, udpLength)
        System.arraycopy(dns, 0, packet, 28, dns.size)
        val pseudo = ByteArray(12).apply {
            System.arraycopy(question.destinationIp, 0, this, 0, 4)
            System.arraycopy(question.sourceIp, 0, this, 4, 4)
            this[9] = 17
            put16(this, 10, udpLength)
        }
        val pseudoSum = (checksum(pseudo, 0, pseudo.size).inv() and 0xffff).toLong()
        val udpChecksum = checksum(packet, 20, udpLength, pseudoSum)
        put16(packet, 26, if (udpChecksum == 0) 0xffff else udpChecksum)
        return packet
    }
}
