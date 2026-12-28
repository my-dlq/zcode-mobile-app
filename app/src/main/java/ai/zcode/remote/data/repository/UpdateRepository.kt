package ai.zcode.remote.data.repository

import ai.zcode.remote.data.model.UpdateInfo
import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson

/**
 * 更新功能持久化仓库：启动静默检查开关 + 被忽略的版本号。
 * 复用 ConnectionRepository 的 prefs 文件与单例写法（双检锁）。
 */
class UpdateRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** 启动时是否自动检查更新（悬浮控制面板中的开关控制，默认开启） */
    fun isAutoCheckEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_CHECK, true)

    fun setAutoCheckEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_CHECK, enabled).apply()
    }

    /** 用户选择「忽略此版本」的版本号（不含 v 前缀），仅静默检查时生效；空串表示未忽略 */
    fun getIgnoredVersion(): String = prefs.getString(KEY_IGNORED_VERSION, "") ?: ""

    fun setIgnoredVersion(version: String) {
        prefs.edit().putString(KEY_IGNORED_VERSION, version).apply()
    }

    /** 只保存已校验的正式包。文件位置由版本号在应用私有目录推导。 */
    fun savePending(info: UpdateInfo) {
        // 下载线程上落盘完成后才能打开设置，有些系统切换安装权限时会回收进程。
        val json = Gson().toJson(info.copy(releaseNotes = ""))
        check(prefs.edit().putString(KEY_PENDING, json).commit())
    }

    fun pendingUpdate(): UpdateInfo? {
        val json = prefs.getString(KEY_PENDING, null) ?: return null
        return runCatching {
            Gson().fromJson(json, UpdateInfo::class.java)?.takeIf {
                it.versionName.matches(UpdateInfo.VERSION_PATTERN) && it.downloadUrl.startsWith("https://")
            }
        }.getOrNull()
    }

    fun clearPending(version: String) {
        if (pendingUpdate()?.versionName == version) prefs.edit().remove(KEY_PENDING).apply()
    }

    companion object {
        private const val KEY_PENDING = "pending_update_apk"
        private const val PREFS_NAME = "zcode_remote_prefs"
        private const val KEY_AUTO_CHECK = "key_auto_check_update"
        private const val KEY_IGNORED_VERSION = "key_ignored_version"

        @Volatile
        private var instance: UpdateRepository? = null

        fun getInstance(context: Context): UpdateRepository {
            return instance ?: synchronized(this) {
                instance ?: UpdateRepository(context.applicationContext).also { instance = it }
            }
        }
    }
}
