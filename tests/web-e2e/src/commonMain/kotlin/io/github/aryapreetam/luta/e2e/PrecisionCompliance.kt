package io.github.aryapreetam.luta.e2e

internal expect fun computeWebCryptoSha256Hex(
    input: String,
    onResult: (String) -> Unit,
    onError: (String) -> Unit
)

internal expect fun verifyPlatformTrapSemantics(): String?

internal object PrecisionCompliance {
    private const val EXPECTED_ABC_SHA256 =
        "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

    const val COMPLIANCE_PAYLOAD = "Luta-Zero-Skiko-Compliance-v1"

    private val SHA256_K = intArrayOf(
        0x428a2f98, 0x71374491, 0xb5c0fbcf.toInt(), 0xe9b5dba5.toInt(),
        0x3956c25b, 0x59f111f1, 0x923f82a4.toInt(), 0xab1c5ed5.toInt(),
        0xd807aa98.toInt(), 0x12835b01, 0x243185be, 0x550c7dc3,
        0x72be5d74, 0x80deb1fe.toInt(), 0x9bdc06a7.toInt(), 0xc19bf174.toInt(),
        0xe49b69c1.toInt(), 0xefbe4786.toInt(), 0x0fc19dc6, 0x240ca1cc,
        0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
        0x983e5152.toInt(), 0xa831c66d.toInt(), 0xb00327c8.toInt(), 0xbf597fc7.toInt(),
        0xc6e00bf3.toInt(), 0xd5a79147.toInt(), 0x06ca6351, 0x14292967,
        0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13,
        0x650a7354, 0x766a0abb, 0x81c2c92e.toInt(), 0x92722c85.toInt(),
        0xa2bfe8a1.toInt(), 0xa81a664b.toInt(), 0xc24b8b70.toInt(), 0xc76c51a3.toInt(),
        0xd192e819.toInt(), 0xd6990624.toInt(), 0xf40e3585.toInt(), 0x106aa070,
        0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5,
        0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
        0x748f82ee, 0x78a5636f, 0x84c87814.toInt(), 0x8cc70208.toInt(),
        0x90befffa.toInt(), 0xa4506ceb.toInt(), 0xbef9a3f7.toInt(), 0xc67178f2.toInt()
    )

    private fun rotr(x: Int, n: Int): Int = (x ushr n) or (x shl (32 - n))

    fun sha256Hex(input: String): String {
        val msg = input.encodeToByteArray()
        val bitLen = msg.size.toLong() * 8L
        val paddedLen = (((msg.size + 9) + 63) / 64) * 64
        val padded = ByteArray(paddedLen)
        msg.copyInto(padded)
        padded[msg.size] = 0x80.toByte()
        for (i in 0 until 8) {
            padded[paddedLen - 1 - i] = ((bitLen ushr (i * 8)) and 0xFFL).toByte()
        }

        val h = intArrayOf(
            0x6a09e667, 0xbb67ae85.toInt(), 0x3c6ef372, 0xa54ff53a.toInt(),
            0x510e527f, 0x9b05688c.toInt(), 0x1f83d9ab, 0x5be0cd19
        )
        val w = IntArray(64)

        var offset = 0
        while (offset < paddedLen) {
            for (i in 0 until 16) {
                val j = offset + i * 4
                w[i] = ((padded[j].toInt() and 0xFF) shl 24) or
                    ((padded[j + 1].toInt() and 0xFF) shl 16) or
                    ((padded[j + 2].toInt() and 0xFF) shl 8) or
                    (padded[j + 3].toInt() and 0xFF)
            }
            for (i in 16 until 64) {
                val s0 = rotr(w[i - 15], 7) xor rotr(w[i - 15], 18) xor (w[i - 15] ushr 3)
                val s1 = rotr(w[i - 2], 17) xor rotr(w[i - 2], 19) xor (w[i - 2] ushr 10)
                w[i] = w[i - 16] + s0 + w[i - 7] + s1
            }

            var a = h[0]
            var b = h[1]
            var c = h[2]
            var d = h[3]
            var e = h[4]
            var f = h[5]
            var g = h[6]
            var hh = h[7]

            for (i in 0 until 64) {
                val s1 = rotr(e, 6) xor rotr(e, 11) xor rotr(e, 25)
                val ch = (e and f) xor (e.inv() and g)
                val temp1 = hh + s1 + ch + SHA256_K[i] + w[i]
                val s0 = rotr(a, 2) xor rotr(a, 13) xor rotr(a, 22)
                val maj = (a and b) xor (a and c) xor (b and c)
                val temp2 = s0 + maj

                hh = g
                g = f
                f = e
                e = d + temp1
                d = c
                c = b
                b = a
                a = temp1 + temp2
            }

            h[0] += a
            h[1] += b
            h[2] += c
            h[3] += d
            h[4] += e
            h[5] += f
            h[6] += g
            h[7] += hh
            offset += 64
        }

        val hexDigits = "0123456789abcdef"
        val sb = StringBuilder(64)
        for (word in h) {
            for (shift in 28 downTo 0 step 4) {
                sb.append(hexDigits[(word ushr shift) and 0xF])
            }
        }
        return sb.toString()
    }

    private fun longToHex64(value: Long): String {
        val hexDigits = "0123456789abcdef"
        val sb = StringBuilder(16)
        for (shift in 60 downTo 0 step 4) {
            sb.append(hexDigits[((value ushr shift) and 0xFL).toInt()])
        }
        return sb.toString()
    }

    private fun runIeee754AndTrapChecks(): Result<String> {
        // Store inputs in a mutable array so compiler constant folding cannot bypass IEEE 754 semantics.
        val d = doubleArrayOf(
            0.0,
            -0.0,
            1234567.89,
            0.05,
            Double.MIN_VALUE,
            Double.POSITIVE_INFINITY,
            Double.NEGATIVE_INFINITY,
            Double.NaN,
            1_000_000.0,
            0.004166666666666667
        )
        val f = floatArrayOf(0.0f, -0.0f, 1.0f)

        if (d[1].toRawBits() != Long.MIN_VALUE) return Result.failure(IllegalStateException("neg_zero_bits"))
        val invNegZero = 1.0 / d[1]
        if (invNegZero != Double.NEGATIVE_INFINITY) return Result.failure(IllegalStateException("div_neg_zero"))
        val nanFromZero = d[0] / d[0]
        if (!nanFromZero.isNaN() || nanFromZero == nanFromZero) return Result.failure(IllegalStateException("nan_eq"))
        if (!(d[5] - d[5]).isNaN()) return Result.failure(IllegalStateException("inf_sub"))
        if (!(d[0] * d[5]).isNaN()) return Result.failure(IllegalStateException("zero_times_inf"))
        if (!(d[4] > 0.0 && d[4] / 2.0 == 0.0)) return Result.failure(IllegalStateException("subnormal"))
        if (!d[7].isNaN() || (d[7] == d[7])) return Result.failure(IllegalStateException("nan_cmp"))
        if (f[1].toRawBits() != Int.MIN_VALUE) return Result.failure(IllegalStateException("float_neg_zero"))
        if ((f[2] / f[1]) != Float.NEGATIVE_INFINITY) return Result.failure(IllegalStateException("float_div_neg_zero"))

        val trapErr = verifyPlatformTrapSemantics()
        if (trapErr != null) return Result.failure(IllegalStateException(trapErr))

        val taxProduct = d[2] * d[3]
        var compound = d[8]
        val factor = 1.0 + d[9]
        for (i in 0 until 360) {
            compound *= factor
        }

        // Kahan compensated sum vs descending addition sensitivity check
        var kahanSum = 0.0
        var comp = 0.0
        for (i in 0 until 1000) {
            val x = if (i == 0) 1e12 else 0.0001
            val y = x - comp
            val t = kahanSum + y
            comp = (t - kahanSum) - y
            kahanSum = t
        }

        var digest = 0x9e3779b97f4a7c15uL.toLong()
        val samples = longArrayOf(
            d[1].toRawBits(),
            invNegZero.toRawBits(),
            (1.0 / d[6]).toRawBits(),
            taxProduct.toRawBits(),
            compound.toRawBits(),
            kahanSum.toRawBits(),
            (f[2] / f[1]).toRawBits().toLong() and 0xFFFF_FFFFL
        )
        for (s in samples) {
            digest = (digest * 0x100000001b3L) xor s
        }
        return Result.success(longToHex64(digest))
    }

    private fun runLong64Checks(): Result<String> {
        val v = longArrayOf(
            Long.MAX_VALUE,
            Long.MIN_VALUE,
            0x123456789ABCDEF0L,
            0x7FFF_FFFF_FFFF_FFFDL,
            6364136223846793005L,
            1442695040888963407L,
            97L
        )
        if (v[0] + 1L != Long.MIN_VALUE) return Result.failure(IllegalStateException("long_overflow"))
        if ((v[1] ushr 1) != 0x4000_0000_0000_0000L) return Result.failure(IllegalStateException("long_min_ushr"))
        if (((-1L) ushr 1) != Long.MAX_VALUE) return Result.failure(IllegalStateException("long_neg1_ushr"))
        if ((v[1] shr 63) != -1L) return Result.failure(IllegalStateException("long_shr"))
        if ((v[1] % v[6]) != -79L) return Result.failure(IllegalStateException("long_mod"))

        val shlVal = v[2] shl 13
        var lcg = v[3]
        for (i in 0 until 8) {
            lcg = lcg * v[4] + v[5]
        }
        val xorVal = (-1L) xor 0x5555_5555_5555_5555L
        val modVal = (v[1] - 13L) % v[6]
        val combined = shlVal xor lcg xor xorVal xor (modVal * 0x9e3779b97f4a7c15uL.toLong())
        return Result.success(longToHex64(combined))
    }

    fun executeAll(onComplete: (String) -> Unit) {
        val ieeeRes = runIeee754AndTrapChecks()
        if (ieeeRes.isFailure) {
            onComplete("FAIL|ieee754:${ieeeRes.exceptionOrNull()?.message}")
            return
        }
        val longRes = runLong64Checks()
        if (longRes.isFailure) {
            onComplete("FAIL|long64:${longRes.exceptionOrNull()?.message}")
            return
        }
        val abcHash = sha256Hex("abc")
        if (abcHash != EXPECTED_ABC_SHA256) {
            onComplete("FAIL|kotlin_sha256_abc:$abcHash")
            return
        }
        val expectedHash = sha256Hex(COMPLIANCE_PAYLOAD)

        computeWebCryptoSha256Hex(
            input = COMPLIANCE_PAYLOAD,
            onResult = { webCryptoHash ->
                if (webCryptoHash != expectedHash) {
                    onComplete("FAIL|webcrypto_mismatch:$webCryptoHash!=$expectedHash")
                } else {
                    onComplete("PASS|${ieeeRes.getOrThrow()}|${longRes.getOrThrow()}|$webCryptoHash")
                }
            },
            onError = { err ->
                onComplete("FAIL|webcrypto_error:$err")
            }
        )
    }
}
