package digital.tonima.kairos.shared.google

import java.security.MessageDigest

actual fun sha256Base64Url(input: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    return PkceGenerator.encodeBase64UrlNoPadding(digest)
}
