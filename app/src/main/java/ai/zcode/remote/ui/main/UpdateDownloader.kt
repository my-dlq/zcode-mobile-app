package ai.zcode.remote.ui.main

import ai.zcode.remote.data.model.UpdateInfo
import ai.zcode.remote.data.repository.UpdateRepository
import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** 每次准备安装使用一个任务。只有完成校验的文件能成为待安装包。 */
internal class UpdateDownloader(private val context: Context) {
    fun interface ProgressListener {
        fun onProgress(percent: Int, downloadedBytes: Long, totalBytes: Long)
    }

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val repository = UpdateRepository.getInstance(context)

    @Volatile private var cancelled = false
    @Volatile private var connection: HttpURLConnection? = null

    fun prepare(
        info: UpdateInfo,
        reuseOnly: Boolean,
        listener: ProgressListener,
        onCompleted: (File) -> Unit,
        onInvalid: (ApkProblem) -> Unit,
        onError: (String) -> Unit,
    ) {
        executor.execute {
            var partial: File? = null
            try {
                val dir = File(context.filesDir, "apk").apply { mkdirs() }
                val target = apkFile(dir, info)
                val saved = repository.pendingUpdate()
                val cached = saved?.takeIf { it.versionName == info.versionName }
                val file = if (cached != null && target.isFile) {
                    target
                } else {
                    if (reuseOnly) {
                        repository.clearPending(info.versionName)
                        post { onInvalid(ApkProblem.MISSING) }
                        return@execute
                    }
                    // 未完成的下载与正式包分离，取消或重建时不能覆盖已校验的文件。
                    val temp = File.createTempFile("update-", ".apk", context.cacheDir)
                    partial = temp
                    download(info, temp, listener)
                    temp
                }
                if (cancelled) return@execute
                val expected = if (file == target) info.copy(sha256 = info.sha256 ?: cached?.sha256) else info
                val failure = runCatching { UpdateApkValidator.check(context, file, expected) }
                    .getOrDefault(ApkProblem.UNVERIFIED)
                if (cancelled) return@execute
                if (failure != null) {
                    if (file == target) {
                        repository.clearPending(info.versionName)
                        file.delete()
                    }
                    post { onInvalid(failure) }
                    return@execute
                }
                val verified = expected.copy(sha256 = expected.sha256 ?: UpdateApkValidator.sha256(file))
                if (cancelled) return@execute
                if (file != target && !file.renameTo(target)) {
                    post { onInvalid(ApkProblem.UNVERIFIED) }
                    return@execute
                }
                repository.savePending(verified)
                if (saved != null && saved.versionName != info.versionName) apkFile(dir, saved).delete()
                post { onCompleted(target) }
            } catch (e: Exception) {
                post { onError(e.message.orEmpty()) }
            } finally {
                partial?.delete()
            }
        }
    }

    private fun download(info: UpdateInfo, file: File, listener: ProgressListener) {
        val http = (URL(info.downloadUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
        }
        connection = http
        try {
            if (cancelled) return
            val code = http.responseCode
            if (code != HttpURLConnection.HTTP_OK) throw java.io.IOException("HTTP $code")
            val total = http.contentLengthLong.takeIf { it > 0 } ?: info.fileSize
            var downloaded = 0L
            var lastPercent = -1
            http.inputStream.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (!cancelled) {
                        val count = input.read(buffer)
                        if (count == -1) break
                        output.write(buffer, 0, count)
                        downloaded += count
                        if (total > 0) {
                            val percent = (downloaded * 100 / total).coerceAtMost(100).toInt()
                            if (percent != lastPercent) {
                                lastPercent = percent
                                val bytes = downloaded
                                post { listener.onProgress(percent, bytes, total) }
                            }
                        }
                    }
                }
            }
        } finally {
            connection = null
            http.disconnect()
        }
    }

    private fun post(action: () -> Unit) {
        mainHandler.post { if (!cancelled) action() }
    }

    fun shutdown() {
        cancelled = true
        connection?.disconnect()
        executor.shutdownNow()
    }

    companion object {
        internal fun apkFile(directory: File, info: UpdateInfo): File {
            require(info.versionName.matches(UpdateInfo.VERSION_PATTERN))
            return File(directory, "zcode-mobile-app-v${info.versionName}.apk")
        }
    }
}
