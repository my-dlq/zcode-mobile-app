package ai.zcode.remote.data.repository

import ai.zcode.remote.data.model.UserScript
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import android.webkit.URLUtil
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.nio.charset.CharacterCodingException
import java.util.UUID
import java.util.concurrent.TimeUnit

class UserScriptRepository private constructor(context: Context) {
    data class State(val enabled: Boolean, val scripts: List<UserScript>) {
        val enabledScripts: List<UserScript>
            get() = if (enabled) scripts.filter { it.enabled } else emptyList()
    }

    enum class ImportResult { IMPORTED, INVALID_FILE, TOO_LARGE, IO_ERROR, INVALID_URL, DOWNLOAD_ERROR }

    private val resolver = context.contentResolver
    private val prefs = context.getSharedPreferences("user_scripts", Context.MODE_PRIVATE)
    private val directory = File(context.filesDir, "user_scripts")
    private val downloadClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            // 允许 GitHub Release 跳转到下载域名，整个下载过程保持 HTTPS。
            .followSslRedirects(false)
            .build()
    }

    init {
        val state = getState()
        if (state.enabled && state.scripts.isNotEmpty() && state.enabledScripts.isEmpty()) {
            setEnabled(false)
        }
    }

    @Synchronized
    fun getState(): State {
        val array = try {
            JSONArray(prefs.getString(KEY_SCRIPTS, "[]") ?: "[]")
        } catch (_: JSONException) {
            JSONArray()
        }
        val scripts = (0 until array.length()).mapNotNull { index ->
            val entry = array.optJSONObject(index) ?: return@mapNotNull null
            val id = entry.optString("id")
            val name = entry.optString("name")
            if (!SCRIPT_ID.matches(id) || name.isBlank()) return@mapNotNull null
            UserScript(id, name, entry.optBoolean("enabled"))
        }
        return State(prefs.getBoolean(KEY_ENABLED, false), scripts)
    }

    fun observe(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun stopObserving(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    @Synchronized
    fun setEnabled(enabled: Boolean) {
        val editor = prefs.edit().putBoolean(KEY_ENABLED, enabled)
        val scripts = getState().scripts
        if (enabled && scripts.any { !it.enabled }) {
            editor.putString(KEY_SCRIPTS, encode(scripts.map { it.copy(enabled = true) }))
        }
        editor.apply()
    }

    fun importScript(uri: Uri): ImportResult {
        return try {
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                } ?: uri.lastPathSegment.orEmpty()
            if (!name.endsWith(".js", ignoreCase = true)) return ImportResult.INVALID_FILE
            saveImport(name) { resolver.openInputStream(uri) }
        } catch (_: IOException) {
            ImportResult.IO_ERROR
        } catch (_: SecurityException) {
            ImportResult.IO_ERROR
        } catch (_: IllegalArgumentException) {
            ImportResult.INVALID_FILE
        } catch (e: RuntimeException) {
            Log.w(TAG, "文件提供方读取失败", e)
            ImportResult.IO_ERROR
        }
    }

    fun importFromUrl(address: String): ImportResult {
        val url = parseImportUrl(address) ?: return ImportResult.INVALID_URL
        return try {
            val request = Request.Builder().url(url).build()
            downloadClient.newCall(request).execute().use { response ->
                val body = response.body ?: return ImportResult.DOWNLOAD_ERROR
                if (response.code != HttpURLConnection.HTTP_OK) return ImportResult.DOWNLOAD_ERROR
                val contentType = body.contentType()?.let { "${it.type}/${it.subtype}" }
                if (contentType == "text/html" || contentType == "application/xhtml+xml") {
                    return ImportResult.INVALID_FILE
                }
                val finalUrl = response.request.url
                val suggestedName = URLUtil.guessFileName(
                    finalUrl.toString(), response.header("Content-Disposition"), null
                )
                val name = listOf(suggestedName, finalUrl.pathSegments.last(), url.pathSegments.last())
                    .firstOrNull { it.endsWith(".js", ignoreCase = true) }
                    ?: if (contentType in JAVASCRIPT_TYPES) "script.js" else return ImportResult.INVALID_FILE
                if (body.contentLength() > MAX_SCRIPT_BYTES) return ImportResult.TOO_LARGE
                saveImport(name, rejectMarkup = true, openSource = body::byteStream)
            }
        } catch (_: IOException) {
            ImportResult.DOWNLOAD_ERROR
        }
    }

    private fun saveImport(
        name: String,
        rejectMarkup: Boolean = false,
        openSource: () -> InputStream?,
    ): ImportResult {
        var temporary: File? = null
        return try {
            if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
                return ImportResult.IO_ERROR
            }
            val file = File.createTempFile("import-", ".tmp", directory)
            temporary = file
            val input = openSource() ?: return ImportResult.IO_ERROR
            input.use { stream ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val count = stream.read(buffer)
                        if (count == -1) break
                        total += count
                        if (total > MAX_SCRIPT_BYTES) return ImportResult.TOO_LARGE
                        output.write(buffer, 0, count)
                    }
                }
            }
            if (!isValidSource(file, rejectMarkup)) return ImportResult.INVALID_FILE
            val script = UserScript(UUID.randomUUID().toString(), name)
            synchronized(this) {
                val scripts = getState().scripts
                val destination = sourceFile(script)
                if (!file.renameTo(destination)) return ImportResult.IO_ERROR
                if (!saveScripts(scripts + script)) {
                    destination.delete()
                    return ImportResult.IO_ERROR
                }
            }
            ImportResult.IMPORTED
        } catch (_: CharacterCodingException) {
            ImportResult.INVALID_FILE
        } finally {
            temporary?.delete()
        }
    }

    @Synchronized
    fun deleteScript(id: String): Boolean {
        val scripts = getState().scripts
        val target = scripts.firstOrNull { it.id == id } ?: return true
        // 先持久化列表，避免保存失败时丢失仍在列表里的脚本内容。
        if (!saveScripts(scripts.filterNot { it.id == id })) return false
        val file = sourceFile(target)
        if (file.exists() && !file.delete()) {
            saveScripts(scripts)
            return false
        }
        return true
    }

    fun readScript(script: UserScript): String? {
        val file = sourceFile(script)
        return try {
            if (file.length() in 1..MAX_SCRIPT_BYTES) {
                file.readText(Charsets.UTF_8).removePrefix("\uFEFF")
            } else {
                null
            }
        } catch (_: IOException) {
            Log.w(TAG, "读取用户脚本失败")
            null
        }
    }

    private fun isValidSource(file: File, rejectMarkup: Boolean): Boolean {
        // 逐块验证 UTF-8，导入时无需在内存里保留大文件。
        return InputStreamReader(file.inputStream(), Charsets.UTF_8.newDecoder()).use { reader ->
            val buffer = CharArray(DEFAULT_BUFFER_SIZE)
            var hasCode = false
            while (true) {
                val count = reader.read(buffer)
                if (count == -1) break
                for (index in 0 until count) {
                    val character = buffer[index]
                    if (character == '\u0000') return false
                    if (!hasCode && !character.isWhitespace() && character != '\uFEFF') {
                        // 一些下载站会把登录页或错误页以二进制类型返回。
                        if (rejectMarkup && character == '<') return false
                        hasCode = true
                    }
                }
            }
            hasCode
        }
    }

    private fun sourceFile(script: UserScript) = File(directory, "${script.id}.js")

    private fun saveScripts(scripts: List<UserScript>): Boolean {
        val previous = prefs.getString(KEY_SCRIPTS, null)
        val saved = prefs.edit().putString(KEY_SCRIPTS, encode(scripts)).commit()
        // SharedPreferences 即使写盘失败也会先更新内存。
        if (!saved) prefs.edit().putString(KEY_SCRIPTS, previous).apply()
        return saved
    }

    private fun encode(scripts: List<UserScript>): String {
        val array = JSONArray()
        scripts.forEach { script ->
            array.put(JSONObject().apply {
                put("id", script.id)
                put("name", script.name)
                put("enabled", script.enabled)
            })
        }
        return array.toString()
    }

    companion object {
        const val MAX_SCRIPT_MIB = 16
        private const val MAX_SCRIPT_BYTES = MAX_SCRIPT_MIB * 1024L * 1024L
        private const val KEY_ENABLED = "enabled"
        private const val KEY_SCRIPTS = "scripts"
        private const val TAG = "UserScriptRepository"
        private val SCRIPT_ID = Regex("[0-9a-f-]{36}")
        private val JAVASCRIPT_TYPES = setOf(
            "application/javascript", "text/javascript", "application/x-javascript",
            "application/ecmascript", "text/ecmascript",
        )

        internal fun parseImportUrl(address: String): HttpUrl? = address.trim().toHttpUrlOrNull()?.takeIf {
            it.isHttps && it.username.isEmpty() && it.password.isEmpty()
        }

        @Volatile private var instance: UserScriptRepository? = null

        fun getInstance(context: Context): UserScriptRepository =
            instance ?: synchronized(this) {
                instance ?: UserScriptRepository(context.applicationContext).also { instance = it }
            }
    }
}
