package ai.zcode.remote.ui.main

/** 只有从本次设置请求返回时才自动续装。普通恢复或点击稍后，均保留手动安装入口。 */
internal enum class UpdateInstallState {
    DOWNLOAD, SAVED, WAITING_FOR_SETTINGS, RECHECKING;

    val localOnly get() = this != DOWNLOAD
    val resumeAfterRecreation get() = this == WAITING_FOR_SETTINGS || this == RECHECKING

    fun settingsReturned(allowed: Boolean): UpdateInstallState {
        if (this != WAITING_FOR_SETTINGS) return this
        return if (allowed) RECHECKING else SAVED
    }

    companion object {
        fun restore(waiting: Boolean, hasSavedApk: Boolean) = when {
            waiting -> WAITING_FOR_SETTINGS
            hasSavedApk -> SAVED
            else -> DOWNLOAD
        }
    }
}
