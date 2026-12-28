package ai.zcode.remote.ui.main

import ai.zcode.remote.R
import ai.zcode.remote.data.model.RemoteConnection
import ai.zcode.remote.ui.remote.event.ListenerSnapshot
import ai.zcode.remote.ui.remote.event.ListenerStatus
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.view.descendants
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConnectionDetailsDialogTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = RemoteConnection(name = "设备甲", url = "https://a.example/remote")
    private val other = RemoteConnection(name = "设备乙", url = "https://b.example/remote")

    @Test fun statusDotOnlyOpensDetailsAndRowStillConnects() = instrumentation.runOnMainSync {
        val context = ContextThemeWrapper(instrumentation.targetContext, R.style.Theme_ZCodeRemote)
        val actions = mutableListOf<String>()
        val adapter = ConnectionAdapter(
            mutableListOf(device),
            onConnectClick = { actions.add("连接") },
            onSettingsClick = { actions.add("设置") },
            onEditClick = { actions.add("编辑") },
            onDeleteClick = { actions.add("删除") },
            onDetailsClick = { actions.add("详情") },
            onLoginClick = { actions.add("登录") },
        )
        val holder = adapter.onCreateViewHolder(FrameLayout(context), 0)
        adapter.onBindViewHolder(holder, 0)
        holder.itemView.findViewById<View>(R.id.btnConnectionDetails).performClick()
        assertEquals(listOf("详情"), actions)
        holder.itemView.performClick()
        assertEquals(listOf("详情", "连接"), actions)
    }

    @Test fun detailsHaveNoButtonsAcrossAllListenerStates() = instrumentation.runOnMainSync {
        val context = ContextThemeWrapper(instrumentation.targetContext, R.style.Theme_ZCodeRemote)
        val dialog = ConnectionDetailsDialog(context, device.loginSpace.sourceId)
        dialog.refreshPermission()
        val sheet = dialog.findViewById<ViewGroup>(com.google.android.material.R.id.design_bottom_sheet)!!
        for (state in ListenerStatus.values()) {
            // 查看未监听的设备时，仍展示当前实际监听的另一台设备。
            val target = if (state == ListenerStatus.IDLE) other else device
            val active = if (state == ListenerStatus.IDLE) ListenerStatus.LISTENING else state
            dialog.render(device, target, ListenerSnapshot(target.loginSpace.sourceId, active, 0, 0))
            assertEquals(context.getString(state.labelRes), sheet.findViewById<TextView>(R.id.status).text)
            assertEquals(target.name, sheet.findViewById<TextView>(R.id.target).text)
            assertFalse(sheet.descendants.any { it is Button || it is ImageButton || it.hasOnClickListeners() })
        }
    }
}
