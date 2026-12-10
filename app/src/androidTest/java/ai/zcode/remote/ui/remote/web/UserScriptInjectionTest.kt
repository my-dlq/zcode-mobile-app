package ai.zcode.remote.ui.remote.web

import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class UserScriptInjectionTest {
    @Test
    fun runsBeforePageCodeInOrderAndStaysInTheRemoteMainFrame() {
        assumeTrue(WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT))
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val origin = UserScriptPage.ORIGIN
        val remoteUrl = "$origin/remote/probe"
        val otherUrl = "$origin/settings"
        val finished = ArrayBlockingQueue<String>(8)
        lateinit var webView: WebView
        instrumentation.runOnMainSync {
            webView = WebView(instrumentation.targetContext)
            webView.settings.javaScriptEnabled = true
            webView.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                    val frame = if (request.url.toString() == remoteUrl) {
                        """<iframe src="$origin/remote/frame"></iframe>"""
                    } else {
                        ""
                    }
                    return WebResourceResponse("text/html", "UTF-8", """
                        <!doctype html><script>window.beforePage = window.probe || 'none';</script>$frame
                    """.trimIndent().byteInputStream())
                }

                override fun onPageFinished(view: WebView, url: String) {
                    finished.offer(url)
                }
            }
        }
        try {
            fun load(url: String) {
                instrumentation.runOnMainSync { webView.loadUrl(url) }
                val loaded = finished.poll(10, TimeUnit.SECONDS)
                assertEquals(url, loaded)
            }

            fun evaluate(script: String): String {
                val result = ArrayBlockingQueue<String>(1)
                instrumentation.runOnMainSync { webView.evaluateJavascript(script) { result.offer(it) } }
                return requireNotNull(result.poll(5, TimeUnit.SECONDS))
            }

            lateinit var first: androidx.webkit.ScriptHandler
            instrumentation.runOnMainSync {
                val origins = setOf(origin)
                first = WebViewCompat.addDocumentStartJavaScript(
                    webView, UserScriptPage.wrap("window.probe = 'first';"), origins
                )
                WebViewCompat.addDocumentStartJavaScript(
                    webView, UserScriptPage.wrap("window.probe = (window.probe || '') + 'second';"), origins
                )
            }

            load(remoteUrl)
            assertEquals("\"firstsecond\"", evaluate("window.beforePage"))
            assertEquals("\"none\"", evaluate("document.querySelector('iframe').contentWindow.beforePage"))

            load(otherUrl)
            assertEquals("\"none\"", evaluate("window.beforePage"))

            instrumentation.runOnMainSync { first.remove() }
            load(remoteUrl)
            assertEquals("\"second\"", evaluate("window.beforePage"))
        } finally {
            instrumentation.runOnMainSync { webView.destroy() }
        }
    }
}
