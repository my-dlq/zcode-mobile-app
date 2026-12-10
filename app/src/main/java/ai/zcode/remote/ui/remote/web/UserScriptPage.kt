package ai.zcode.remote.ui.remote.web

import org.json.JSONObject
import java.net.URI
import java.net.URISyntaxException

internal object UserScriptPage {
    const val ORIGIN = "https://zcode.z.ai"
    private const val HOST = "zcode.z.ai"
    private const val PATH = "/remote"

    fun matches(url: String): Boolean {
        val uri = try {
            URI(url).normalize()
        } catch (_: URISyntaxException) {
            return false
        }
        val path = uri.rawPath.orEmpty()
        return uri.scheme.equals("https", ignoreCase = true) &&
            uri.host.equals(HOST, ignoreCase = true) &&
            uri.rawUserInfo == null &&
            (uri.port == -1 || uri.port == 443) &&
            (path == PATH || path.startsWith("$PATH/"))
    }

    fun wrap(source: String): String {
        // 将源码作为字符串传入，避免文件内容越过主页面与路径检查。
        val quoted = JSONObject.quote(source)
            .replace("\u2028", "\\u2028")
            .replace("\u2029", "\\u2029")
        return """
            (function() {
                if (window !== window.top || location.origin !== '$ORIGIN') return;
                const path = location.pathname;
                if (path !== '$PATH' && !path.startsWith('$PATH/')) return;
                (0, eval)($quoted);
            })();
        """.trimIndent()
    }
}
