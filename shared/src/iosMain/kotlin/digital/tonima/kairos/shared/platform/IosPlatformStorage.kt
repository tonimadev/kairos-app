package digital.tonima.kairos.shared.platform

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class IosPlatformStorage : PlatformStorage {
    private val basePath: String by lazy {
        val dirs = NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true)
        val root = (dirs.firstOrNull() as? String) ?: "."
        val kairosDir = "$root/Kairos"
        NSFileManager.defaultManager.createDirectoryAtPath(
            path = kairosDir,
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )
        kairosDir
    }

    override fun readText(fileName: String): String? {
        val path = "$basePath/$fileName"
        if (!NSFileManager.defaultManager.fileExistsAtPath(path)) return null
        return NSString.stringWithContentsOfFile(path, encoding = NSUTF8StringEncoding, error = null)
    }

    override fun writeText(
        fileName: String,
        content: String,
    ): Boolean {
        val path = "$basePath/$fileName"
        val nsString = NSString.create(string = content)
        return nsString.writeToFile(path, atomically = true, encoding = NSUTF8StringEncoding, error = null)
    }

    override fun storageDirectoryPath(): String = basePath
}
