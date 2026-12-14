package ai.zcode.remote.ui.remote.web

import ai.zcode.remote.data.model.UserScript
import ai.zcode.remote.data.repository.UserScriptRepository
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.WebView
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.util.concurrent.Executors
import java.util.concurrent.Future

internal class UserScriptInjection(private val repository: UserScriptRepository) {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var pending: Future<*>? = null
    private var generation = 0
    private val registered = linkedMapOf<UserScript, ScriptHandler>()

    fun hasDeletedScripts(url: String): Boolean {
        if (registered.isEmpty() || !UserScriptPage.matches(url)) return false
        val remainingIds = repository.getState().scripts.mapTo(hashSetOf()) { it.id }
        return registered.keys.any { it.id !in remainingIds }
    }

    fun prepare(webView: WebView, url: String, navigate: () -> Unit) {
        cancelPending()
        val wanted = scriptsFor(url)
        if (wanted == registered.keys.toList()) {
            navigate()
            return
        }
        removeRegistered()
        if (wanted.isEmpty()) {
            navigate()
            return
        }

        val request = generation
        pending = worker.submit {
            // 大脚本的读盘、解码和转义都在后台完成。
            val sources = wanted.mapNotNull { script ->
                if (Thread.currentThread().isInterrupted) return@submit
                repository.readScript(script)?.let { script to UserScriptPage.wrap(it) }
            }
            main.post {
                if (request != generation) return@post
                pending = null
                if (wanted != scriptsFor(url)) {
                    prepare(webView, url, navigate)
                    return@post
                }
                if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                    sources.forEach { (script, source) ->
                        try {
                            registered[script] = WebViewCompat.addDocumentStartJavaScript(
                                webView, source, setOf(UserScriptPage.ORIGIN)
                            )
                        } catch (e: RuntimeException) {
                            Log.w(TAG, "注册用户脚本失败", e)
                        }
                    }
                }
                navigate()
            }
        }
    }

    private fun scriptsFor(url: String): List<UserScript> {
        if (!UserScriptPage.matches(url)) return emptyList()
        val scripts = repository.getState().enabledScripts
        return if (scripts.isNotEmpty() && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            scripts
        } else {
            emptyList()
        }
    }

    fun reset() {
        cancelPending()
        removeRegistered()
    }

    fun dispose() {
        cancelPending()
        // WebView.destroy 会释放注册；渲染进程退出时不能再调用 ScriptHandler。
        registered.clear()
        worker.shutdownNow()
    }

    private fun cancelPending() {
        generation++
        pending?.cancel(true)
        pending = null
        main.removeCallbacksAndMessages(null)
    }

    private fun removeRegistered() {
        if (registered.isNotEmpty() && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            registered.values.forEach { script ->
                try {
                    script.remove()
                } catch (e: RuntimeException) {
                    Log.w(TAG, "移除用户脚本失败", e)
                }
            }
        }
        registered.clear()
    }

    companion object {
        private const val TAG = "ZCodeUserScripts"
    }
}
