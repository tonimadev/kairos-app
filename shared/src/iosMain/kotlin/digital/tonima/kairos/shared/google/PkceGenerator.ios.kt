package digital.tonima.kairos.shared.google

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH

@OptIn(ExperimentalForeignApi::class)
actual fun sha256Base64Url(input: String): String {
    val data = input.encodeToByteArray()
    val hash = ByteArray(CC_SHA256_DIGEST_LENGTH)
    data.usePinned { pinnedInput ->
        hash.usePinned { pinnedHash ->
            CC_SHA256(
                if (data.isEmpty()) null else pinnedInput.addressOf(0),
                data.size.toUInt(),
                pinnedHash.addressOf(0).reinterpret(),
            )
        }
    }
    return PkceGenerator.encodeBase64UrlNoPadding(hash)
}
