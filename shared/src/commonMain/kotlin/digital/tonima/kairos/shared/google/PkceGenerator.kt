package digital.tonima.kairos.shared.google

import kotlin.random.Random

object PkceGenerator {
    private const val VERIFIER_LENGTH = 64
    private const val STATE_LENGTH = 32
    private const val UNRESERVED_CHARS =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"
    private const val STATE_CHARS =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
    private const val BASE64_URL_CHARS =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    fun generateCodeVerifier(random: Random = Random.Default): String =
        buildString(VERIFIER_LENGTH) {
            for (i in 0 until VERIFIER_LENGTH) {
                append(UNRESERVED_CHARS[random.nextInt(UNRESERVED_CHARS.length)])
            }
        }

    fun generateOAuthState(random: Random = Random.Default): String =
        buildString(STATE_LENGTH) {
            for (i in 0 until STATE_LENGTH) {
                append(STATE_CHARS[random.nextInt(STATE_CHARS.length)])
            }
        }

    fun codeChallengeS256(verifier: String): String = sha256Base64Url(verifier)

    fun encodeBase64UrlNoPadding(bytes: ByteArray): String {
        val out = StringBuilder((bytes.size * 4 + 2) / 3)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val hasB1 = i + 1 < bytes.size
            val hasB2 = i + 2 < bytes.size
            val b1 = if (hasB1) bytes[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) bytes[i + 2].toInt() and 0xFF else 0

            val c0 = b0 ushr 2
            val c1 = ((b0 and 0x03) shl 4) or (b1 ushr 4)
            val c2 = ((b1 and 0x0F) shl 2) or (b2 ushr 6)
            val c3 = b2 and 0x3F

            out.append(BASE64_URL_CHARS[c0])
            out.append(BASE64_URL_CHARS[c1])
            if (hasB1) out.append(BASE64_URL_CHARS[c2])
            if (hasB2) out.append(BASE64_URL_CHARS[c3])
            i += 3
        }
        return out.toString()
    }
}

expect fun sha256Base64Url(input: String): String
