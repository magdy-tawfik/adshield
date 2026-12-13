package com.magdytawfik.adshield.filter

/**
 * A compact probabilistic pre-filter over 64-bit domain hashes.
 *
 * The filter engine is asked about every DNS query and every WebView request, so the first
 * check has to be as cheap as possible: most hosts are not blocked, and one array read per
 * hash rejects them. A hit here only means "maybe", and the exact [DomainSet] lookup decides.
 *
 * Sized for a false-positive rate at or below 0.1% at the expected rule counts.
 */
class BloomFilter private constructor(
    private val bits: LongArray,
    private val mask: Int,
    private val hashCount: Int
) {

    fun mightContain(hash: Long): Boolean {
        var h = hash
        val delta = (h ushr 32) or 1L
        var index = h.toInt() and mask
        var i = 0
        while (i < hashCount) {
            val word = bits[index ushr 6]
            val bit = 1L shl (index and 63)
            if (word and bit == 0L) return false
            h += delta
            index = h.toInt() and mask
            i++
        }
        return true
    }

    fun bitCount(): Int = bits.size * 64

    class Builder(expectedItems: Int) {
        private val itemCount = expectedItems.coerceAtLeast(16)
        // 14.4 bits per item ≈ 0.1% false positives with 10 hashes.
        private val bitCount: Int = nextPowerOfTwo(itemCount * 15)
        private val hashCount: Int = 10
        private val bits = LongArray(bitCount / 64)

        fun add(hash: Long) {
            var h = hash
            val delta = (h ushr 32) or 1L
            var index = h.toInt() and (bitCount - 1)
            var i = 0
            while (i < hashCount) {
                bits[index ushr 6] = bits[index ushr 6] or (1L shl (index and 63))
                h += delta
                index = h.toInt() and (bitCount - 1)
                i++
            }
        }

        fun build(): BloomFilter = BloomFilter(bits, bitCount - 1, hashCount)

        private fun nextPowerOfTwo(value: Int): Int {
            var v = 1
            while (v < value) v = v shl 1
            return v
        }
    }

    companion object {
        /** 64-bit FNV-1a over the ASCII bytes of a host name. Stable across processes. */
        fun hash(host: String): Long {
            var h = -0x340d631b7bdddcdbL // FNV offset basis 0xcbf29ce484222325
            var i = 0
            while (i < host.length) {
                h = h xor host[i].code.toLong()
                h *= 0x100000001b3L
                i++
            }
            return h
        }
    }
}
