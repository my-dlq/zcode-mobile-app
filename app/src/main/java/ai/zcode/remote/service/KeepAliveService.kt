package ai.zcode.remote.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.net.ConnectivityManager
import android.net.Uri
import android.util.Log
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import ai.zcode.remote.R
import ai.zcode.remote.data.model.RemoteConnection
import ai.zcode.remote.data.repository.AppSettingsRepository
import ai.zcode.remote.data.repository.ConnectionRepository
import ai.zcode.remote.ui.remote.RemoteControlActivity
import ai.zcode.remote.ui.remote.event.EventCaptureScript
import ai.zcode.remote.ui.remote.event.ListenerHealth
import ai.zcode.remote.ui.remote.event.ListenerSnapshot
import ai.zcode.remote.ui.remote.event.TaskEventBridge
import ai.zcode.remote.ui.remote.event.TaskNotifier
import ai.zcode.remote.ui.main.MainActivity
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import ai.zcode.remote.ui.remote.web.ConnectionWebProfile

/**
 * 后台保活前台服务：远程会话期间息屏/切后台后保持进程存活，避免 WebView 会话
 * 被系统回收导致重连。保活机制：
 * - 常驻低优先级通知（IMPORTANCE_LOW，无声音不弹窗）
 * - 息屏时持有 PARTIAL_WAKE_LOCK，防止 CPU 休眠中断 WebSocket 长连接；
 *   亮屏释放（亮屏时系统本身不会深度休眠，无需额外持有）
 * - startForeground 失败（部分 ROM 限制后台启动）时延迟重试一次
 *
 * 事件源托管（单一事件源原则）：远端会话同一时刻只允许一个控制端，因此
 * 主页面 WebView 存活期间本服务绝不创建第二个连接同一远端的 WebView；
 * 只有主页面销毁/进程被系统回收后才用隐藏 WebView 接管事件监听，并在
 * 主页面再次出现时立即销毁隐藏 WebView，避免双 WebView 互相踢线。
 */
class KeepAliveService : Service() {

    companion object {
        @Volatile
        var isRunning = false
            private set

        /** 主页面是否正在接管事件源（进程内唯一）。置真时保活服务不得创建隐藏事件源。 */
        @Volatile
        var activityOwnsEventSource = false
            private set

        @Volatile private var currentService: KeepAliveService? = null
        /** 过滤同一进程内迟到的旧启动命令，不能覆盖新页面选中的目标。 */
        @Volatile private var expectedSourceId: String = ""

        /** 同空间编辑只同步现有目标；不启动服务，也不改变页面选中的预期身份。 */
        fun syncConnection(sourceId: String) {
            val service = currentService ?: return
            service.handler.post {
                if (currentService === service && service.monitorSourceId == sourceId) {
                    service.syncMonitorConnection()
                }
            }
        }

        /** 删除目标时只清理现有服务，不为清理动作另启动前台服务。 */
        fun forgetConnection(id: String, url: String, sourceId: String = id) {
            // 可能尚无 Service 实例，也可能 B 的启动命令正在排队；只能遗忘匹配的 A。
            if (expectedSourceId == sourceId) expectedSourceId = ""
            val service = currentService ?: return
            service.handler.post {
                if (currentService !== service) return@post
                if (expectedSourceId == sourceId) expectedSourceId = ""
                if (service.monitorSourceId == sourceId ||
                    ((service.monitorSourceId.isBlank() || service.monitorSourceId == service.monitorUrl) && service.monitorUrl == url)
                ) {
                    service.disposeEventSource()
                    service.monitorUrl = ""
                    service.monitorName = ""
                    service.monitorSourceId = ""
                    service.monitorHealth = null
                    if (expectedSourceId.isBlank() && !RemoteControlActivity.hasLiveInstance()) {
                        activityOwnsEventSource = false
                        if (!AppSettingsRepository.getInstance(service).isKeepAliveEnabled()) service.stopSelf()
                    }
                }
            }
        }

        private const val CHANNEL_ID = "zcode_keepalive"
        private const val NOTIFICATION_ID = 901
        private const val WAKE_LOCK_TAG = "zcode-mobile-app:keepalive"
        private const val RETRY_MS = 2000L
        /** 隐藏事件源 WebView 心跳超时阈值。 */
        private const val MONITOR_HEARTBEAT_TIMEOUT_MS = 35_000L
        /** 主 Activity 事件源心跳/流量超时阈值：超过即视为渲染进程已被系统回收。 */
        private const val ACTIVITY_EVENT_SOURCE_STALE_MS = 60_000L

        private const val EXTRA_URL = "extra_keepalive_url"
        private const val EXTRA_NAME = "extra_keepalive_name"
        private const val EXTRA_SOURCE_ID = "extra_keepalive_source_id"
        private const val TAG = "ZCodeKeepAlive"
        private const val MONITOR_HEALTH_INTERVAL_MS = 30_000L
        private const val MONITOR_DOWN_RETRY_MS = 5_000L

        fun keepAlive(
            context: Context,
            url: String = "",
            name: String = "",
            sourceId: String = "",
        ) {
            if (ConnectionRepository.getInstance(context).isSourceDeleted(sourceId.ifBlank { url })) return
            val intent = Intent(context, KeepAliveService::class.java).apply {
                if (url.isNotEmpty()) putExtra(EXTRA_URL, url)
                if (name.isNotEmpty()) putExtra(EXTRA_NAME, name)
                if (sourceId.isNotEmpty()) putExtra(EXTRA_SOURCE_ID, sourceId)
            }
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        /** 兼容旧调用点：保留签名语义（更新目标并保持服务运行）。 */
        fun start(
            context: Context,
            url: String = "",
            name: String = "",
            sourceId: String = "",
        ) = keepAlive(context, url, name, sourceId)

        /** 主页面取得事件源所有权。必须在加载远程页面前调用，请求服务销毁残留隐藏源。 */
        fun acquireEventSource(context: Context, url: String, name: String, sourceId: String) {
            expectedSourceId = sourceId
            activityOwnsEventSource = true
            // 等待 onStartCommand 才销毁会让新页面与隐藏连接短暂并存，必须先停止旧源。
            currentService?.disposeEventSource()
            currentService?.monitorHealth = null
            keepAlive(context, url, name, sourceId)
        }

        /** 主页面销毁后交还事件源所有权，保活服务接管后台事件监听。 */
        fun releaseEventSource(context: Context, url: String, name: String, sourceId: String) {
            expectedSourceId = sourceId
            activityOwnsEventSource = false
            keepAlive(context, url, name, sourceId)
        }

        /** 主线程读取唯一事件源，不因为查看详情创建 WebView。 */
        internal fun listenerSnapshot(): ListenerSnapshot? {
            val now = SystemClock.elapsedRealtime()
            if (activityOwnsEventSource || RemoteControlActivity.hasLiveInstance()) {
                return RemoteControlActivity.listenerSnapshot(now, ACTIVITY_EVENT_SOURCE_STALE_MS)
            }
            val service = currentService ?: return null
            val health = service.monitorHealth?.takeIf { it.sourceId == service.monitorSourceId } ?: return null
            val offline = service.getSystemService(ConnectivityManager::class.java)?.activeNetwork == null
            return health.snapshot(now, MONITOR_HEARTBEAT_TIMEOUT_MS, offline)
        }

        internal fun listen(context: Context, connection: RemoteConnection) {
            val sourceId = connection.loginSpace.sourceId
            if (RemoteControlActivity.retryListener(sourceId)) return
            val service = currentService
            if (service != null && !activityOwnsEventSource && !RemoteControlActivity.hasLiveInstance() &&
                service.monitorSourceId == sourceId
            ) {
                service.restartHiddenMonitor(manual = true)
                return
            }
            RemoteControlActivity.releaseListener()
            releaseEventSource(context, connection.url, connection.name, sourceId)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, KeepAliveService::class.java))
        }
    }

    private var wakeLock: PowerManager.WakeLock? = null
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var monitorWebView: WebView? = null
    private var monitorBridge: TaskEventBridge? = null
    private var monitorHealth: ListenerHealth? = null
    private var monitorCaptureScript: ScriptHandler? = null
    private var monitorUrl: String = ""
    private var monitorName: String = ""
    private var monitorSourceId: String = ""
    private var monitorActiveSourceId: String = ""
    private var monitorStartedAtElapsedMs: Long = 0L
    /** 渲染进程死亡后不能再调用 stopLoading 等页面 API，只允许销毁该实例。 */
    private var deadMonitorWebView: WebView? = null

    // 本地服务测试可注入独立仓库，避免替换进程单例或触碰真实连接数据。
    internal var monitorRepository: ConnectionRepository? = null
    internal var monitorWebViewFactory: ((Context) -> WebView)? = null
    private val connectionRepository: ConnectionRepository
        get() = monitorRepository ?: ConnectionRepository.getInstance(this)

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> holdWakeLock()
                Intent.ACTION_SCREEN_ON -> releaseWakeLock()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        currentService = this
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(screenReceiver, filter)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        isRunning = true
        // 即使目标已被删除，也先履行前台服务启动约定再退出，避免迟到启动命令
        // 留下系统的 startForeground 超时检查（2026-10-27，API 35 模拟器复现）。
        val promoted = promoteToForeground()
        intent?.getStringExtra(EXTRA_URL)?.takeIf { it.isNotEmpty() }?.let {
            val sourceId = intent.getStringExtra(EXTRA_SOURCE_ID).orEmpty().ifBlank { it }
            // 删除前已排队的旧启动命令不能重新覆盖恢复目标。
            if ((expectedSourceId.isBlank() || expectedSourceId == sourceId) &&
                !connectionRepository.isSourceDeleted(sourceId)) {
                connectionRepository.findBySourceId(sourceId)?.let { connection ->
                    monitorUrl = connection.url
                    monitorName = connection.name
                    monitorSourceId = connection.loginSpace.sourceId
                }
            }
        }
        refreshEventSource()
        if (monitorUrl.isBlank() && !RemoteControlActivity.hasLiveInstance() &&
            !AppSettingsRepository.getInstance(this).isKeepAliveEnabled()
        ) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!promoted) {
            handler.postDelayed({
                if (isRunning && !promoteToForeground()) stopSelf()
            }, RETRY_MS)
        }
        // 启动时屏幕已灭则直接持有（服务可能在后台被拉起）
        if (!powerManager.isInteractive) holdWakeLock()
        scheduleHealthCheck()
        return START_STICKY
    }

    private fun promoteToForeground(): Boolean = try {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        true
    } catch (e: Exception) {
        false
    }

    override fun onDestroy() {
        if (currentService === this) currentService = null
        handler.removeCallbacksAndMessages(null)
        try {
            unregisterReceiver(screenReceiver)
        } catch (e: Exception) {
        }
        disposeEventSource()
        releaseWakeLock()
        isRunning = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private val powerManager: PowerManager
        get() = getSystemService(POWER_SERVICE) as PowerManager

    private fun buildNotification(): Notification {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.keepalive_channel_name), NotificationManager.IMPORTANCE_LOW).apply {
                    description = getString(R.string.keepalive_channel_desc)
                    setShowBadge(false)
                }
            )
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder.apply {
            if (Build.VERSION.SDK_INT >= 26) {
                setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
            }
        }
            .setContentTitle(getString(R.string.keepalive_notif_title))
            .setContentText(getString(R.string.keepalive_notif_text))
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            // 任务审批/提问是高优先级通知。若保活通知未分组，Android 会把
            // 两者自动聚合成一组，通知栏只显示“2 条”并稀释任务提醒。
            .setGroup(CHANNEL_ID)
            .build()
    }

    @SuppressLint("WakelockTimeout")
    private fun holdWakeLock() {
        val lock = wakeLock ?: powerManager
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)
            .also {
                it.setReferenceCounted(false)
                wakeLock = it
            }
        if (!lock.isHeld) lock.acquire()
    }

    private fun releaseWakeLock() {
        wakeLock?.takeIf { it.isHeld }?.release()
    }

    /** 按完整 sourceId 验证代际，绝不凭裸 connectionId 跟随到重置后的新空间。 */
    private fun syncMonitorConnection(): RemoteConnection? {
        val connection = connectionRepository.findBySourceId(monitorSourceId) ?: return null
        monitorUrl = connection.url
        monitorName = connection.name
        monitorSourceId = connection.loginSpace.sourceId
        return connection
    }

    private fun startHiddenMonitor(manual: Boolean) {
        // refresh 后主页面仍可能取得所有权；创建前再次防止出现双事件源。
        if (activityOwnsEventSource || RemoteControlActivity.hasLiveInstance()) return
        val connection = syncMonitorConnection() ?: return
        val url = connection.url
        if (url.isBlank()) {
            Log.w(TAG, "hidden monitor skipped: no target url")
            return
        }
        val space = connection.loginSpace
        val webView = monitorWebViewFactory?.invoke(this) ?: WebView(this)
        try {
            ConnectionWebProfile.bind(webView, space)
        } catch (failure: Exception) {
            webView.destroy()
            throw failure
        }
        monitorWebView = webView
        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.allowFileAccess = true
        settings.allowContentAccess = true
        settings.userAgentString =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "+
                "(KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"
        settings.cacheMode = WebSettings.LOAD_DEFAULT

        val sourceId = space.sourceId
        val name = monitorName
        fun isCurrent(): Boolean = monitorWebView === webView && deadMonitorWebView !== webView &&
            connectionRepository.isLoginSpaceCurrent(space)
        val bridge = TaskEventBridge(
            sourceId = sourceId,
            deviceName = monitorName.ifBlank { getString(R.string.default_device_name) },
            defaultTaskName = getString(R.string.task_unnamed_background),
            onConnectionState = {
                // 隐藏监听只补事件，不参与页面自身的恢复调度。
            },
            onEvent = { event ->
                if (isCurrent()) TaskNotifier.notify(this, event)
            },
            onClaimCampaigns = { body ->
                if (isCurrent()) ai.zcode.remote.ui.remote.event.ClaimCampaignNotifier.receive(this, sourceId, name, body)
            },
            onClaimCampaignClicked = { key ->
                if (isCurrent()) ai.zcode.remote.ui.remote.event.ClaimCampaignNotifier.acknowledge(this, sourceId, key)
            },
        )
        monitorHealth?.let { bridge.resumeMonitoring(it, manual) }
        monitorHealth = bridge.health
        monitorBridge = bridge
        monitorActiveSourceId = sourceId
        webView.addJavascriptInterface(bridge, TaskEventBridge.BRIDGE_NAME)
        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                if (isCurrent()) bridge.health.loading(SystemClock.elapsedRealtime())
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (!isCurrent()) return
                view?.evaluateJavascript(
                    EventCaptureScript.build(TaskEventBridge.BRIDGE_NAME),
                    null,
                )
            }

            override fun onRenderProcessGone(
                view: WebView?,
                detail: android.webkit.RenderProcessGoneDetail?,
            ): Boolean {
                Log.e(TAG, "hidden event monitor renderer gone; will recreate on next health check")
                // 渲染进程已死，页面连接随之断开。立即销毁旧 WebView，由下一次巡检
                // 重建——重建前先确认主页面没有重新出现，避免双事件源并存。
                if (monitorWebView === webView) {
                    bridge.health.loading(SystemClock.elapsedRealtime())
                    deadMonitorWebView = webView
                    handler.post { if (monitorWebView === webView) disposeEventSource() }
                }
                return true
            }
        }
        val origin = runCatching {
            val uri = Uri.parse(url)
            if (uri.scheme.isNullOrBlank() || uri.host.isNullOrBlank()) url
            else "${uri.scheme}://${uri.host}${if (uri.port > 0) ":${uri.port}" else ""}"
        }.getOrDefault(url)
        runCatching {
            monitorCaptureScript = WebViewCompat.addDocumentStartJavaScript(
                webView,
                EventCaptureScript.build(TaskEventBridge.BRIDGE_NAME),
                setOf(origin),
            )
        }.onFailure {
            Log.w(TAG, "hidden monitor document-start inject failed: ${it.message}")
        }
        monitorStartedAtElapsedMs = SystemClock.elapsedRealtime()
        webView.loadUrl(url)
        Log.i(TAG, "隐藏事件源已启动：source=$sourceId")
    }


    private fun restartHiddenMonitor(manual: Boolean = false) {
        disposeEventSource()
        refreshEventSource(manual)
    }

    private fun disposeEventSource() {
        val webView = monitorWebView
        val rendererGone = webView != null && deadMonitorWebView === webView
        // 先断开引用，销毁过程中的旧回调不能再被认作当前事件源。
        monitorWebView = null
        if (!rendererGone) monitorCaptureScript?.let {
            runCatching { it.remove() }
        }
        monitorCaptureScript = null
        monitorBridge?.dispose()
        monitorBridge = null
        webView?.let {
            if (!rendererGone) runCatching { it.stopLoading() }
            runCatching { it.destroy() }
        }
        deadMonitorWebView = null
        monitorActiveSourceId = ""
        monitorStartedAtElapsedMs = 0L
    }

    private fun scheduleHealthCheck() {
        handler.removeCallbacks(healthCheckRunnable)
        handler.postDelayed(healthCheckRunnable, MONITOR_HEALTH_INTERVAL_MS)
    }

    private val healthCheckRunnable = object : Runnable {
        override fun run() {
            if (!isRunning) return
            refreshEventSource()
            handler.postDelayed(this, MONITOR_HEALTH_INTERVAL_MS)
        }
    }

    private fun refreshEventSource(manual: Boolean = false) {
        val repository = connectionRepository
        // 同空间二维码临时参数/名称可变，健康实例不重载；下次重建必须用仓库最新值。
        // 旧代或已删除目标只清理，不通过 connectionId 升代到新的登录空间。
        if (repository.isSourceDeleted(monitorSourceId.ifBlank { monitorUrl }) ||
            (monitorSourceId.isNotBlank() && syncMonitorConnection() == null)
        ) {
            disposeEventSource()
            monitorUrl = ""
            monitorName = ""
            monitorSourceId = ""
            monitorHealth = null
            return
        }
        if (activityOwnsEventSource || RemoteControlActivity.hasLiveInstance()) {
            // 主页面活着不等于事件源健康：vivo 等 ROM 会在后台回收 WebView 渲染
            // 进程而保留 Activity（前台服务保住了宿主进程）。渲染进程死后页面 JS
            // 心跳/流量停止，事件捕获整条失效，表现为“弹几个通知后彻底收不到”。
            // 周期巡检发现心跳超时且 Activity 后台不可见时，让 Activity 交接事件源
            // 给本服务的隐藏监听（Activity 内部负责释放所有权并销毁自身）。
            val handedOver = RemoteControlActivity
                .requestEventSourceHandoverIfStale(ACTIVITY_EVENT_SOURCE_STALE_MS)
            if (!handedOver && monitorWebView != null) {
                Log.i(TAG, "primary activity alive; stopping hidden monitor")
                disposeEventSource()
            }
            return
        }
        if (monitorUrl.isBlank()) {
            val connection = repository.getLastActiveConnection()
            if (connection == null) {
                // 无任何历史连接：隐藏事件源没有可接管目标，保持空转等用户下次连接。
                disposeEventSource()
                return
            }
            monitorUrl = connection.url
            monitorName = connection.name
            monitorSourceId = connection.loginSpace.sourceId
        }
        val desiredSourceId = monitorSourceId.ifBlank { monitorUrl }
        if (monitorWebView != null && monitorActiveSourceId == desiredSourceId) {
            // 已有目标一致的隐藏事件源：仅做健康自检。
            checkHiddenMonitorHealth()
            return
        }
        disposeEventSource()
        runCatching { startHiddenMonitor(manual) }
            .onFailure {
                monitorHealth = ListenerHealth(desiredSourceId, SystemClock.elapsedRealtime()).apply { failedToStart() }
                Log.e(TAG, "hidden event monitor start failed", it)
                disposeEventSource()
            }
    }

    /** 隐藏事件源健康自检（仅巡检其自身，不替代主事件源判断）。 */
    private fun checkHiddenMonitorHealth() {
        val bridge = monitorBridge ?: return
        val state = bridge.lastConnectionState
        val now = SystemClock.elapsedRealtime()
        val noTraffic = monitorStartedAtElapsedMs > 0 &&
            now - monitorStartedAtElapsedMs > ListenerHealth.START_TIMEOUT_MS &&
            bridge.lastTrafficAtElapsedMs == 0L
        val heartbeatStale = monitorStartedAtElapsedMs > 0 &&
            now - monitorStartedAtElapsedMs > MONITOR_HEARTBEAT_TIMEOUT_MS &&
            bridge.lastHeartbeatAtElapsedMs > 0L &&
            now - bridge.lastHeartbeatAtElapsedMs > MONITOR_HEARTBEAT_TIMEOUT_MS
        val down = state != null &&
            state.state != TaskEventBridge.ConnectionState.State.UP &&
            now - state.atElapsedMs > MONITOR_DOWN_RETRY_MS
        if (noTraffic || heartbeatStale || down) {
            Log.w(TAG, "hidden event monitor unhealthy; reloading")
            restartHiddenMonitor()
        }
    }
}
