package ai.zcode.remote.ui.main

import ai.zcode.remote.R
import ai.zcode.remote.data.model.RemoteConnection
import ai.zcode.remote.databinding.DialogConnectionDetailsBinding
import ai.zcode.remote.ui.remote.event.ListenerSnapshot
import ai.zcode.remote.ui.remote.event.ListenerStatus
import android.content.Context
import android.content.res.ColorStateList
import android.os.SystemClock
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog

internal val ListenerStatus.colorRes get() = when (this) {
    ListenerStatus.LISTENING -> R.color.status_connected
    ListenerStatus.RETRYING -> R.color.status_retrying
    ListenerStatus.INTERRUPTED -> R.color.danger
    ListenerStatus.IDLE -> R.color.status_disconnected
}

internal val ListenerStatus.labelRes get() = when (this) {
    ListenerStatus.LISTENING -> R.string.listener_up
    ListenerStatus.RETRYING -> R.string.listener_trying
    ListenerStatus.INTERRUPTED -> R.string.listener_down
    ListenerStatus.IDLE -> R.string.listener_idle
}

internal class ConnectionDetailsDialog(
    context: Context,
    val sourceId: String,
) : BottomSheetDialog(context, R.style.Theme_ZCodeRemote_BottomSheetDialog) {
    private val binding = DialogConnectionDetailsBinding.inflate(layoutInflater)
    private var renderedSnapshot: ListenerSnapshot? = null
    private var renderedDevice: String? = null
    private var renderedTarget: String? = null

    init {
        setContentView(binding.root)
        setOnShowListener { behavior.state = BottomSheetBehavior.STATE_EXPANDED }
    }

    fun refreshPermission() {
        val allowed = NotificationManagerCompat.from(context).areNotificationsEnabled()
        binding.permission.setText(if (allowed) R.string.listener_allowed else R.string.listener_off)
    }

    fun render(device: RemoteConnection, target: RemoteConnection?, snapshot: ListenerSnapshot?) {
        val active = snapshot?.takeIf { it.sourceId == sourceId }
        val state = active?.status ?: ListenerStatus.IDLE
        binding.heartbeat.text = formatHeartbeat(active?.heartbeatMs ?: 0L)
        if (renderedSnapshot == snapshot &&
            renderedDevice == device.name && renderedTarget == target?.name
        ) return
        renderedSnapshot = snapshot
        renderedDevice = device.name
        renderedTarget = target?.name
        with(binding) {
            deviceName.text = device.name
            statusDot.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(context, state.colorRes))
            status.text = if (state == ListenerStatus.RETRYING && active != null && active.attempt > 0) {
                context.getString(R.string.listener_attempt, active.attempt)
            } else {
                context.getString(state.labelRes)
            }
            targetLabel.setText(if (snapshot?.status == ListenerStatus.LISTENING) R.string.listener_current else R.string.listener_target)
            this.target.text = target?.name ?: context.getString(R.string.listener_empty)
            progress.isVisible = state == ListenerStatus.RETRYING
        }
    }

    private fun formatHeartbeat(heartbeatMs: Long): String {
        if (heartbeatMs == 0L) return context.getString(R.string.listener_empty)
        val seconds = (SystemClock.elapsedRealtime() - heartbeatMs).coerceAtLeast(0L) / 1000
        return when {
            seconds < 60 -> context.getString(R.string.listener_seconds, seconds)
            seconds < 3600 -> context.getString(R.string.listener_minutes, seconds / 60)
            else -> context.getString(R.string.listener_hours, seconds / 3600)
        }
    }
}
