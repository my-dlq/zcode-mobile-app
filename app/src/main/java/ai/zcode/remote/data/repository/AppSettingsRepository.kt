package ai.zcode.remote.data.repository

import ai.zcode.remote.data.model.TaskReminderProfile
import ai.zcode.remote.data.model.TaskReminderSound
import ai.zcode.remote.data.model.TaskReminderTone
import ai.zcode.remote.data.model.TaskReminderType
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.Settings
import java.security.MessageDigest
import java.security.SecureRandom

/** 应用级显示设置，与连接数据和更新设置共用现有偏好文件。 */
class AppSettingsRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isFullscreenEnabled(): Boolean = prefs.getBoolean(KEY_FULLSCREEN, true)

    fun setFullscreenEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FULLSCREEN, enabled).apply()
    }

    /**
     * 远程连接页是否显示 App 自己的顶部栏（LOGO + 菜单）。
     * 关闭后该页只剩远程网页内容，配合全屏设置可获得完全沉浸的观感。
     * 与全屏设置相互独立：两者可任意组合。
     */
    fun isRemoteTopBarVisible(): Boolean = prefs.getBoolean(KEY_REMOTE_TOP_BAR, true)

    fun setRemoteTopBarVisible(visible: Boolean) {
        prefs.edit().putBoolean(KEY_REMOTE_TOP_BAR, visible).apply()
    }

    /** 后台保活：息屏时前台服务 + WakeLock 保持远程会话在线。 */
    fun isKeepAliveEnabled(): Boolean = prefs.getBoolean(KEY_KEEP_ALIVE, false)

    fun setKeepAliveEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_KEEP_ALIVE, enabled).apply()
    }

    fun getThemeMode(): ThemeMode {
        return when (prefs.getString(KEY_THEME_MODE, ThemeMode.LIGHT.value)) {
            ThemeMode.DARK.value -> ThemeMode.DARK
            ThemeMode.GRAPHITE.value -> ThemeMode.GRAPHITE
            else -> ThemeMode.LIGHT
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.value).apply()
    }

    /**
     * 应用内语言偏好。
     * 首次启动未设置时返回 [AppLanguage.FOLLOW_SYSTEM]，由 AppCompat per-app language
     * 机制自然回落到系统语言；用户手动选择后写入偏好，启动时据此调用
     * `AppCompatDelegate.setApplicationLocales()`。
     */
    fun getLanguage(): AppLanguage {
        return when (prefs.getString(KEY_APP_LANGUAGE, AppLanguage.FOLLOW_SYSTEM.value)) {
            AppLanguage.ZH_CN.value -> AppLanguage.ZH_CN
            AppLanguage.EN.value -> AppLanguage.EN
            else -> AppLanguage.FOLLOW_SYSTEM
        }
    }

    fun setLanguage(language: AppLanguage) {
        prefs.edit().putString(KEY_APP_LANGUAGE, language.value).apply()
    }

    fun isPatternConfigured(): Boolean = prefs.contains(KEY_PATTERN_HASH)

    fun isPatternEnabled(): Boolean =
        isPatternConfigured() && prefs.getBoolean(KEY_PATTERN_ENABLED, false)

    fun setPatternEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PATTERN_ENABLED, enabled).apply()
    }

    fun setPattern(pattern: List<Int>) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = hashPattern(pattern, salt)
        prefs.edit()
            .putString(KEY_PATTERN_SALT, salt.toHex())
            .putString(KEY_PATTERN_HASH, hash)
            .apply()
    }

    fun verifyPattern(pattern: List<Int>): Boolean {
        val salt = prefs.getString(KEY_PATTERN_SALT, null)?.fromHex() ?: return false
        val expected = prefs.getString(KEY_PATTERN_HASH, null) ?: return false
        val actual = hashPattern(pattern, salt)
        return MessageDigest.isEqual(expected.toByteArray(), actual.toByteArray())
    }

    fun isFingerprintEnabled(): Boolean = prefs.getBoolean(KEY_FINGERPRINT_ENABLED, false)

    fun setFingerprintEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FINGERPRINT_ENABLED, enabled).apply()
    }

    /** 图案解锁：当前窗口内已累计的错误次数（达到阈值触发锁定后清零）。 */
    fun getPatternFailCount(): Int = prefs.getInt(KEY_PATTERN_FAIL_COUNT, 0)

    fun setPatternFailCount(count: Int) {
        prefs.edit().putInt(KEY_PATTERN_FAIL_COUNT, count).apply()
    }

    /** 图案解锁：已触发的锁定档位（1=60s，2=90s，之后每档 3 分钟）。 */
    fun getPatternLockStage(): Int = prefs.getInt(KEY_PATTERN_LOCK_STAGE, 0)

    fun setPatternLockStage(stage: Int) {
        prefs.edit().putInt(KEY_PATTERN_LOCK_STAGE, stage).apply()
    }

    /** 图案解锁：当前锁定截止时间（毫秒时间戳），0 表示未锁定。 */
    fun getPatternLockUntil(): Long = prefs.getLong(KEY_PATTERN_LOCK_UNTIL, 0L)

    fun setPatternLockUntil(until: Long) {
        prefs.edit().putLong(KEY_PATTERN_LOCK_UNTIL, until).apply()
    }

    /** 图案校验正确后清零全部累计：窗口错误次数、锁定档位与截止时间。 */
    fun clearPatternLockState() {
        prefs.edit()
            .putInt(KEY_PATTERN_FAIL_COUNT, 0)
            .putInt(KEY_PATTERN_LOCK_STAGE, 0)
            .putLong(KEY_PATTERN_LOCK_UNTIL, 0L)
            .apply()
    }

    fun isSecurityVerificationEnabled(): Boolean =
        isPatternEnabled() || isFingerprintEnabled()

    // ---- 显示缩放 ----

    /**
     * 远程页面整体缩放百分比（70~150）。
     * 作用于 WebView 的 viewport meta：改布局视口宽度 + initial-scale，
     * 等价于浏览器缩放（会触发远端响应式重排），而非纯渲染放大。
     */
    fun getPageZoom(): Int =
        prefs.getInt(KEY_PAGE_ZOOM, PAGE_ZOOM_DEFAULT).coerceIn(PAGE_ZOOM_MIN, PAGE_ZOOM_MAX)

    fun setPageZoom(percent: Int) {
        prefs.edit().putInt(KEY_PAGE_ZOOM, percent.coerceIn(PAGE_ZOOM_MIN, PAGE_ZOOM_MAX)).apply()
    }

    // 只记住引导进度，字号由各自的文件预览管理。
    fun hasLearnedFileZoom() = prefs.getBoolean(KEY_FILE_ZOOM_LEARNED, false)

    fun lastFileZoomHintAt() = prefs.getLong(KEY_FILE_ZOOM_HINT_AT, 0L)

    fun markFileZoomHintShown() {
        prefs.edit().putLong(KEY_FILE_ZOOM_HINT_AT, System.currentTimeMillis()).apply()
    }

    fun markFileZoomLearned() {
        prefs.edit().putBoolean(KEY_FILE_ZOOM_LEARNED, true).remove(KEY_FILE_ZOOM_HINT_AT).apply()
    }

    /**
     * 「当前设备上的工作区和任务」页（dashboard）用哪套界面：
     * - [DashboardMode.NATIVE]：远程页面原样呈现（默认）；
     * - [DashboardMode.ADAPTIVE]：本项目为窄屏调整过的紧凑布局（横幅隐藏、卡片两行、
     *   任务项紧凑、侧栏收窄等）。
     *
     * 只影响该页的布局适配规则，不影响触控增强（点击热区/FastTouch）——
     * 那些是 App 全局的可用性保障，关掉会让原生模式反而难点。
     */
    fun getDashboardMode(): DashboardMode {
        return when (prefs.getString(KEY_DASHBOARD_MODE, DashboardMode.NATIVE.value)) {
            DashboardMode.ADAPTIVE.value -> DashboardMode.ADAPTIVE
            else -> DashboardMode.NATIVE
        }
    }

    fun setDashboardMode(mode: DashboardMode) {
        prefs.edit().putString(KEY_DASHBOARD_MODE, mode.value).apply()
    }

    // ---- 通知偏好 ----

    /** 通知总开关：关闭后所有任务事件通知都不再弹出。 */
    fun isNotificationEnabled(): Boolean = prefs.getBoolean(KEY_NOTIF_ENABLED, true)

    fun setNotificationEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIF_ENABLED, enabled).apply()
    }

    /** 审批请求通知。 */
    fun isNotifApprovalEnabled(): Boolean = prefs.getBoolean(KEY_NOTIF_APPROVAL, true)

    fun setNotifApprovalEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIF_APPROVAL, enabled).apply()
    }

    /** 提问确认通知。 */
    fun isNotifElicitationEnabled(): Boolean = prefs.getBoolean(KEY_NOTIF_ELICITATION, true)

    fun setNotifElicitationEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIF_ELICITATION, enabled).apply()
    }

    /** 任务完成通知。 */
    fun isNotifCompletedEnabled(): Boolean = prefs.getBoolean(KEY_NOTIF_COMPLETED, true)

    fun setNotifCompletedEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIF_COMPLETED, enabled).apply()
    }

    /** 任务失败通知。 */
    fun isNotifFailedEnabled(): Boolean = prefs.getBoolean(KEY_NOTIF_FAILED, true)

    fun setNotifFailedEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIF_FAILED, enabled).apply()
    }

    internal fun areTaskReminderAlertsEnabled(): Boolean =
        prefs.getBoolean(KEY_TASK_REMINDER_ALERTS_ENABLED, true)

    internal fun setTaskReminderAlertsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TASK_REMINDER_ALERTS_ENABLED, enabled).apply()
    }

    /** 缺省沿用原有提醒方式，另保留前一版用户已经选过的静默。 */
    internal fun taskReminderProfile(type: TaskReminderType): TaskReminderProfile? {
        val saved = prefs.getString("task_reminder_profile_${type.key}", null)?.split('|', limit = 5)
        if (saved != null && saved.size >= 3) {
            val tone = if (saved[0] == "system" && saved.size == 5) {
                val uri = Uri.parse(Uri.decode(saved[3]))
                TaskReminderSound.SystemTone(uri, saved[4]).takeIf {
                    !uri.authority.isNullOrEmpty() && (uri.scheme == "content" || uri.scheme == "android.resource")
                }
            } else {
                TaskReminderTone.entries.firstOrNull { it.key == saved[0] }
            }
            val sound = saved[1].toBooleanStrictOrNull()
            val vibration = saved[2].toBooleanStrictOrNull()
            if (sound != null && vibration != null) {
                return TaskReminderProfile(sound, vibration, tone ?: TaskReminderTone.DEFAULT)
            }
        }
        return if (prefs.getBoolean("task_reminder_silent_${type.key}", false)) {
            TaskReminderProfile(soundEnabled = false, vibrationEnabled = false)
        } else {
            null
        }
    }

    internal fun setTaskReminderProfile(type: TaskReminderType, profile: TaskReminderProfile?) {
        val key = "task_reminder_profile_${type.key}"
        prefs.edit().apply {
            if (profile == null) {
                remove(key)
            } else {
                val switches = "${profile.soundEnabled}|${profile.vibrationEnabled}"
                val stored = when (val tone = profile.tone) {
                    is TaskReminderTone -> "${tone.key}|$switches"
                    is TaskReminderSound.SystemTone -> "system|$switches|${Uri.encode(tone.source.toString())}|${tone.name}"
                }
                putString(key, stored)
            }
            remove("task_reminder_silent_${type.key}")
        }.apply()
    }

    /** 仅在升级后初始化缺失的独立设置时读取旧版偏好。 */
    internal fun previousTaskReminderMode(type: TaskReminderType): String? =
        prefs.getString("task_reminder_mode_${type.key}", null)

    /** Android 7 不支持通知渠道。空字符串表示静默，未保存时使用系统默认音。 */
    fun getTaskReminderTone(type: TaskReminderType): String =
        prefs.getString("task_reminder_tone_${type.key}", null)
            ?: prefs.getString("task_reminder_tone_shared", null).takeUnless { previousTaskReminderMode(type) == "CUSTOM" }
            ?: Settings.System.DEFAULT_NOTIFICATION_URI.toString()

    fun isTaskReminderVibrationEnabled(type: TaskReminderType): Boolean {
        val inherited = previousTaskReminderMode(type) == "CUSTOM" || prefs.getBoolean("task_reminder_vibration_shared", true)
        return prefs.getBoolean("task_reminder_vibration_${type.key}", inherited)
    }

    private fun hashPattern(pattern: List<Int>, salt: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt)
        digest.update(pattern.joinToString(",").toByteArray(Charsets.UTF_8))
        return digest.digest().toHex()
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.fromHex(): ByteArray = ByteArray(length / 2) { index ->
        substring(index * 2, index * 2 + 2).toInt(16).toByte()
    }

    enum class ThemeMode(val value: String) {
        LIGHT("light"),
        DARK("dark"),

        /**
         * 石墨灰主题：严格取自 ZCode 远程页暗色方案的中性灰阶
         * （背景 neutral-900 #161616、卡片 neutral-800 #2B2B2B、文字 #D4D4D4）。
         */
        GRAPHITE("graphite")
    }

    /** 「当前设备上的工作区和任务」页的界面来源。 */
    enum class DashboardMode(val value: String) {
        /** 远程原生界面（默认）。 */
        NATIVE("native"),

        /** Zmobile 移动适配界面（本项目为窄屏调整过的紧凑布局）。 */
        ADAPTIVE("adaptive")
    }

    /**
     * 应用内显示语言。
     * [FOLLOW_SYSTEM] 的 value 为空串，与 SharedPreferences 缺省值一致，
     * 表示「跟随系统」；其余值对应 BCP-47 语言标签，直接交给
     * `LocaleListCompat.forLanguageTags()` 使用。
     */
    enum class AppLanguage(val value: String) {
        FOLLOW_SYSTEM(""),
        ZH_CN("zh-CN"),
        EN("en")
    }

    companion object {
        private const val PREFS_NAME = "zcode_remote_prefs"
        private const val KEY_FULLSCREEN = "key_fullscreen_enabled"
        private const val KEY_REMOTE_TOP_BAR = "key_remote_top_bar_visible"
        private const val KEY_KEEP_ALIVE = "key_keepalive_enabled"
        private const val KEY_THEME_MODE = "key_theme_mode"
        private const val KEY_PATTERN_SALT = "key_pattern_salt"
        private const val KEY_PATTERN_HASH = "key_pattern_hash"
        private const val KEY_PATTERN_ENABLED = "key_pattern_enabled"
        private const val KEY_FINGERPRINT_ENABLED = "key_fingerprint_enabled"
        private const val KEY_PATTERN_FAIL_COUNT = "key_pattern_fail_count"
        private const val KEY_PATTERN_LOCK_STAGE = "key_pattern_lock_stage"
        private const val KEY_PATTERN_LOCK_UNTIL = "key_pattern_lock_until"
        private const val KEY_NOTIF_ENABLED = "key_notif_enabled"
        private const val KEY_NOTIF_APPROVAL = "key_notif_approval"
        private const val KEY_NOTIF_ELICITATION = "key_notif_elicitation"
        private const val KEY_NOTIF_COMPLETED = "key_notif_completed"
        private const val KEY_NOTIF_FAILED = "key_notif_failed"
        private const val KEY_TASK_REMINDER_ALERTS_ENABLED = "task_reminder_alerts_enabled"
        private const val KEY_PAGE_ZOOM = "key_page_zoom"
        private const val KEY_FILE_ZOOM_LEARNED = "key_file_zoom_learned"
        private const val KEY_FILE_ZOOM_HINT_AT = "key_file_zoom_hint_at"
        private const val KEY_DASHBOARD_MODE = "key_dashboard_mode"
        private const val KEY_APP_LANGUAGE = "key_app_language"

        /** 页面缩放百分比范围与默认值：UI 滑杆与存储 clamp 共用，避免两处写死不一致。 */
        const val PAGE_ZOOM_MIN = 50
        const val PAGE_ZOOM_MAX = 150
        const val PAGE_ZOOM_DEFAULT = 100

        @Volatile
        private var instance: AppSettingsRepository? = null

        fun getInstance(context: Context): AppSettingsRepository {
            return instance ?: synchronized(this) {
                instance ?: AppSettingsRepository(context.applicationContext).also { instance = it }
            }
        }
    }
}
