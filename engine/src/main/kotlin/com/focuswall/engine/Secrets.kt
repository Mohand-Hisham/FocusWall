package com.focuswall.engine

import kotlinx.serialization.Serializable
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

@Serializable
data class PinHash(val salt: String, val hash: String) {
    fun matches(pin: String): Boolean =
        MessageDigest.isEqual(derive(pin, Base32.decode(salt)!!).toByteArray(), hash.toByteArray())

    companion object {
        fun isValid(pin: String): Boolean = pin.length in 4..10 && pin.all { it in '0'..'9' }

        fun create(pin: String, random: SecureRandom = SecureRandom()): PinHash {
            val salt = ByteArray(16).also(random::nextBytes)
            return PinHash(Base32.encode(salt), derive(pin, salt))
        }

        private fun derive(pin: String, salt: ByteArray): String {
            val spec = PBEKeySpec(pin.toCharArray(), salt, 20_000, 256)
            return Base32.encode(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded)
        }
    }
}

object Base32 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun encode(bytes: ByteArray): String = buildString {
        var buffer = 0
        var bits = 0
        for (b in bytes) {
            buffer = (buffer shl 8) or (b.toInt() and 0xff)
            bits += 8
            while (bits >= 5) {
                append(ALPHABET[(buffer shr (bits - 5)) and 31])
                bits -= 5
            }
            buffer = buffer and ((1 shl bits) - 1)
        }
        if (bits > 0) append(ALPHABET[(buffer shl (5 - bits)) and 31])
    }

    fun decode(text: String): ByteArray? {
        val clean = text.filterNot { it.isWhitespace() || it == '-' }.uppercase()
        val out = ArrayList<Byte>()
        var buffer = 0
        var bits = 0
        for (c in clean) {
            val v = ALPHABET.indexOf(c)
            if (v < 0) return null
            buffer = (buffer shl 5) or v
            bits += 5
            if (bits >= 8) {
                out += (buffer shr (bits - 8)).toByte()
                bits -= 8
            }
            buffer = buffer and ((1 shl bits) - 1)
        }
        return out.toByteArray()
    }
}

/** What the QR code carries from the locked phone to the trusted person's phone. */
@Serializable
data class Pairing(val secret: String, val name: String) {
    fun toUri(): String = "$PREFIX?s=$secret&n=${URLEncoder.encode(name, "UTF-8")}"

    companion object {
        private const val PREFIX = "focuswall://pair"

        fun create(name: String, random: SecureRandom = SecureRandom()): Pairing =
            Pairing(Base32.encode(ByteArray(20).also(random::nextBytes)), name)

        fun parse(uri: String): Pairing? {
            if (!uri.startsWith("$PREFIX?")) return null
            val params = uri.substringAfter('?').split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
            val secret = params["s"]?.takeIf { isValidSecret(it) } ?: return null
            val name = runCatching { URLDecoder.decode(params["n"].orEmpty(), "UTF-8") }.getOrDefault("")
            return Pairing(secret, name.take(60))
        }

        fun isValidSecret(secret: String): Boolean = Base32.decode(secret)?.size == 20
    }
}

/** Time-based one-time codes (RFC 6238, SHA-1, 6 digits) with a 60 second step, so both phones can be offline. */
object ApprovalCodes {
    const val STEP = 60 * SECOND
    private const val TOLERANCE = 2L

    fun step(now: Long): Long = Math.floorDiv(now, STEP)

    fun code(secret: String, step: Long): String {
        val mac = Mac.getInstance("HmacSHA1").apply { init(SecretKeySpec(Base32.decode(secret)!!, "HmacSHA1")) }
        val counter = ByteArray(8) { i -> (step shr (56 - 8 * i)).toByte() }
        val digest = mac.doFinal(counter)
        val offset = digest.last().toInt() and 0xf
        val value = (0..3).fold(0) { acc, i -> (acc shl 8) or (digest[offset + i].toInt() and 0xff) } and 0x7fffffff
        return (value % 1_000_000).toString().padStart(6, '0')
    }

    /** Accepts codes up to two minutes off, because the two phone clocks may differ. */
    fun matchingStep(secret: String, input: String, now: Long): Long? {
        val code = input.filter { it.isDigit() }.map { Character.getNumericValue(it) }.joinToString("")
        val current = step(now)
        return (current - TOLERANCE..current + TOLERANCE).firstOrNull { code(secret, it) == code }
    }
}
