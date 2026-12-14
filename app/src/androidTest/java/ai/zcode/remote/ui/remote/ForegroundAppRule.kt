package ai.zcode.remote.ui.remote

import ai.zcode.remote.ui.main.MainActivity
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import org.junit.rules.ExternalResource

/**
 * vivo 会冻结后台测试进程，甚至在测试进程内启动首个 Activity 时就可能超时。
 * 通过系统启动测试包首页，保持前台窗口，也避免进入任务会话触发通知抑制。
 */
class ForegroundAppRule : ExternalResource() {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private var host: MainActivity? = null

    override fun before() {
        val packageName = instrumentation.targetContext.packageName
        val command = "am start -W -n $packageName/${MainActivity::class.java.name}"
        val output = instrumentation.uiAutomation.executeShellCommand(command)
        val result = ParcelFileDescriptor.AutoCloseInputStream(output).bufferedReader().use { it.readText() }
        instrumentation.waitForIdleSync()
        instrumentation.runOnMainSync {
            val resumed = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
            host = resumed.filterIsInstance<MainActivity>().firstOrNull()
        }
        checkNotNull(host) { "测试包首页未进入前台：$result" }
    }

    override fun after() {
        instrumentation.runOnMainSync { host?.finish() }
    }
}
