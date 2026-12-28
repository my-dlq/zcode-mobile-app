package ai.zcode.remote.ui.main

import ai.zcode.remote.R
import ai.zcode.remote.data.model.UpdateInfo
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.security.MessageDigest

internal enum class ApkProblem(val message: Int) {
    MISSING(R.string.update_apk_missing),
    DAMAGED(R.string.update_apk_damaged),
    WRONG_PACKAGE(R.string.update_apk_wrong_package),
    WRONG_VERSION(R.string.update_apk_wrong_version),
    DOWNGRADE(R.string.update_apk_downgrade),
    SIGNATURE(R.string.update_apk_signature),
    UNVERIFIED(R.string.update_apk_unverified),
}

internal data class ApkIdentity(
    val packageName: String,
    val versionName: String?,
    val versionCode: Long,
    val signers: Set<String>,
    val history: Set<String> = emptySet(),
) {
    fun check(expectedVersion: String, installed: ApkIdentity?): ApkProblem? {
        if (packageName != RELEASE_PACKAGE) return ApkProblem.WRONG_PACKAGE
        if (signers.isEmpty()) return ApkProblem.UNVERIFIED
        // Debug 安装正式包属于新装；只比较同包名的已安装版本。
        if (installed != null && installed.packageName == packageName) {
            if (installed.signers.isEmpty()) return ApkProblem.UNVERIFIED
            // 仅接受新包签名历史中包含当前证书的正向轮换，多签名必须完全相同。
            val rotated = installed.signers.size == 1 && signers.size == 1 &&
                installed.signers.single() in history
            if (signers != installed.signers && !rotated) return ApkProblem.SIGNATURE
            if (versionCode < installed.versionCode) return ApkProblem.DOWNGRADE
        }
        if (versionName != expectedVersion) return ApkProblem.WRONG_VERSION
        return null
    }

    companion object {
        const val RELEASE_PACKAGE = "ai.zcode.remote"
    }
}

/** 解析 APK 和校验摘要都在下载线程执行，授权返回时再次读取磁盘上的文件。 */
internal object UpdateApkValidator {
    internal fun checkFile(file: File, info: UpdateInfo): ApkProblem? {
        if (!file.isFile) return ApkProblem.MISSING
        if (file.length() == 0L || (info.fileSize > 0 && file.length() != info.fileSize)) {
            return ApkProblem.DAMAGED
        }
        if (info.sha256 != null && !info.sha256.equals(sha256(file), ignoreCase = true)) {
            return ApkProblem.DAMAGED
        }

        return null
    }

    @Suppress("DEPRECATION") // Android 7/8 只提供 GET_SIGNATURES。
    fun check(context: Context, file: File, info: UpdateInfo): ApkProblem? {
        checkFile(file, info)?.let { return it }
        val manager = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
            else PackageManager.GET_SIGNATURES
        val archive = manager.getPackageArchiveInfo(file.absolutePath, flags) ?: return ApkProblem.DAMAGED
        if (archive.packageName != ApkIdentity.RELEASE_PACKAGE) return ApkProblem.WRONG_PACKAGE
        val installed = try {
            manager.getPackageInfo(ApkIdentity.RELEASE_PACKAGE, flags).identity()
        } catch (_: PackageManager.NameNotFoundException) {
            if (context.packageName == ApkIdentity.RELEASE_PACKAGE) return ApkProblem.UNVERIFIED
            null
        }
        return archive.identity().check(info.versionName, installed)
    }

    @Suppress("DEPRECATION")
    private fun PackageInfo.identity(): ApkIdentity {
        val signing = if (Build.VERSION.SDK_INT >= 28) signingInfo else null
        val current = if (Build.VERSION.SDK_INT >= 28) signing?.apkContentsSigners else signatures
        val history = if (Build.VERSION.SDK_INT >= 28 && signing?.hasMultipleSigners() == false) {
            signing.signingCertificateHistory
        } else null
        return ApkIdentity(
            packageName, versionName, PackageInfoCompat.getLongVersionCode(this),
            current.orEmpty().map { it.toCharsString() }.toSet(),
            history.orEmpty().map { it.toCharsString() }.toSet(),
        )
    }

    internal fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
