package ai.zcode.remote.ui.remote.event

enum class ListenerStatus { LISTENING, RETRYING, INTERRUPTED, IDLE }

data class ListenerSnapshot(
    val sourceId: String,
    val status: ListenerStatus,
    val heartbeatMs: Long,
    val attempt: Int,
) {
    fun statusFor(id: String) = if (sourceId == id) status else ListenerStatus.IDLE
}

/** 只记录当前事件源的传输与脚本心跳。时间均为 elapsedRealtime，避免用户改时间造成误判。 */
class ListenerHealth(val sourceId: String, startedMs: Long) {
    private var connectedAt: Long? = null
    private var waitingSince = startedMs
    private var heartbeatMs = 0L
    private var failed = false
    private var attempt = 0

    @Synchronized
    fun nextPage(now: Long, manual: Boolean = false) = ListenerHealth(sourceId, now).also {
        if (connectedAt == null) it.waitingSince = waitingSince
        it.heartbeatMs = heartbeatMs
        it.attempt = attempt
        it.retry(now, manual)
    }

    /** 自动刷新不能无限延长重连宽限期，也不能继承旧页面的在线状态。 */
    @Synchronized
    fun loading(now: Long) {
        if (connectedAt != null) waitingSince = now
        connectedAt = null
    }

    @Synchronized
    fun retry(now: Long, manual: Boolean = false) {
        loading(now)
        if (manual) waitingSince = now
        attempt = if (manual) 1 else attempt + 1
    }

    @Synchronized
    fun failedToStart() {
        failed = true
    }

    @Synchronized
    fun connected(now: Long) {
        if (connectedAt == null) connectedAt = now
        attempt = 0
    }

    @Synchronized
    fun heartbeat(now: Long) {
        heartbeatMs = now
    }

    @Synchronized
    fun snapshot(now: Long, staleMs: Long, offline: Boolean = false): ListenerSnapshot {
        val opened = connectedAt
        val status = when {
            offline || failed -> ListenerStatus.INTERRUPTED
            opened != null && now - maxOf(opened, heartbeatMs) < staleMs -> ListenerStatus.LISTENING
            opened != null || now - waitingSince >= START_TIMEOUT_MS -> ListenerStatus.INTERRUPTED
            else -> ListenerStatus.RETRYING
        }
        return ListenerSnapshot(sourceId, status, heartbeatMs, attempt)
    }

    companion object {
        const val START_TIMEOUT_MS = 20_000L
    }
}
