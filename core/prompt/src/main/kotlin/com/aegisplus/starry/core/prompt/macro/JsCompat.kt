package com.aegisplus.starry.core.prompt.macro

import java.math.BigDecimal

/** Port of ST `getStringHash` (cyrb53) from `public/scripts/utils.js`. */
internal object StHash {
    fun getStringHash(str: String, seed: Int = 0): Long {
        var h1 = 0xdeadbeef.toInt() xor seed
        var h2 = 0x41c6ce57 xor seed
        for (ch in str) {
            val c = ch.code
            h1 = (h1 xor c) * 2654435761L.toInt()
            h2 = (h2 xor c) * 1597334677
        }
        h1 = ((h1 xor (h1 ushr 16)) * 2246822507L.toInt()) xor ((h2 xor (h2 ushr 13)) * 3266489909L.toInt())
        h2 = ((h2 xor (h2 ushr 16)) * 2246822507L.toInt()) xor ((h1 xor (h1 ushr 13)) * 3266489909L.toInt())
        return 4294967296L * (2097151 and h2).toLong() + (h1.toLong() and 0xFFFFFFFFL)
    }
}

/**
 * Port of David Bau's `seedrandom` 3.0.5 default (ARC4) generator, so seeded picks match ST.
 */
internal class SeedRandom(seed: String) {
    private val s = IntArray(WIDTH)
    private var i = 0
    private var j = 0

    init {
        val key = mixKey(seed)
        val keyLen = key.size
        for (k in 0 until WIDTH) s[k] = k
        var jj = 0
        for (k in 0 until WIDTH) {
            val t = s[k]
            jj = MASK and (jj + key[k % keyLen] + t)
            s[k] = s[jj]
            s[jj] = t
        }
        g(WIDTH)
    }

    private fun g(count: Int): Double {
        var r = 0.0
        var ii = i
        var jj = j
        repeat(count) {
            ii = MASK and (ii + 1)
            val t = s[ii]
            jj = MASK and (jj + t)
            s[ii] = s[jj]
            s[jj] = t
            r = r * WIDTH + s[MASK and (s[ii] + s[jj])]
        }
        i = ii
        j = jj
        return r
    }

    /** A double in [0, 1), identical to `seedrandom(seed)()`. */
    fun nextDouble(): Double {
        var n = g(CHUNKS)
        var d = START_DENOM
        var x = 0L
        while (n < SIGNIFICANCE) {
            n = (n + x) * WIDTH
            d *= WIDTH
            x = g(1).toLong()
        }
        while (n >= OVERFLOW) {
            n /= 2
            d /= 2
            x = x ushr 1
        }
        return (n + x) / d
    }

    companion object {
        private const val WIDTH = 256
        private const val MASK = WIDTH - 1
        private const val CHUNKS = 6
        private val START_DENOM = Math.pow(WIDTH.toDouble(), CHUNKS.toDouble())
        private val SIGNIFICANCE = Math.pow(2.0, 52.0)
        private val OVERFLOW = SIGNIFICANCE * 2

        private fun mixKey(seed: String): IntArray {
            val key = IntArray(minOf(maxOf(seed.length, 1), WIDTH))
            var smear = 0
            for (jj in seed.indices) {
                val idx = MASK and jj
                smear = smear xor (key[idx] * 19)
                key[idx] = MASK and (smear + seed[jj].code)
            }
            return key
        }
    }
}

/** JavaScript number conversions used by macros (`Number(x)`, `String(n)`). */
internal object JsNumbers {
    /** `Number(str)`: NaN when not numeric; empty/blank strings are 0. */
    fun toNumber(str: String): Double {
        val t = str.trim { isJsWhitespace(it) }
        if (t.isEmpty()) return 0.0
        when (t) {
            "Infinity", "+Infinity" -> return Double.POSITIVE_INFINITY
            "-Infinity" -> return Double.NEGATIVE_INFINITY
        }
        if (Regex("^0[xX][0-9a-fA-F]+$").matches(t)) return t.substring(2).toLong(16).toDouble()
        if (Regex("^0[bB][01]+$").matches(t)) return t.substring(2).toLong(2).toDouble()
        if (Regex("^0[oO][0-7]+$").matches(t)) return t.substring(2).toLong(8).toDouble()
        if (!Regex("^[+-]?(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?$").matches(t)) return Double.NaN
        return t.toDouble()
    }

    /** `String(number)` for doubles. */
    fun toString(value: Double): String {
        if (value.isNaN()) return "NaN"
        if (value.isInfinite()) return if (value > 0) "Infinity" else "-Infinity"
        if (value == 0.0) return "0"
        if (value == Math.rint(value) && Math.abs(value) < 1e21) {
            return BigDecimal(value).toPlainString()
        }
        val abs = Math.abs(value)
        if (abs >= 1e-6 && abs < 1e21) {
            return BigDecimal(value.toString()).stripTrailingZeros().toPlainString()
        }
        // Exponent form like JS: 1e+21, 1.5e-7
        val s = value.toString() // e.g. 1.5E-7
        val (mantissa, exp) = s.split('E', 'e').let { it[0] to it.getOrElse(1) { "0" }.toInt() }
        val m = mantissa.removeSuffix(".0")
        return m + "e" + (if (exp >= 0) "+" else "-") + Math.abs(exp)
    }
}
