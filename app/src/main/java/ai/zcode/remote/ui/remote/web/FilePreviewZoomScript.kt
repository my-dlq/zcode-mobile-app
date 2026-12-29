package ai.zcode.remote.ui.remote.web

import ai.zcode.remote.data.repository.AppSettingsRepository
import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject

/** 仅调整侧栏文件预览。首次引导在各连接间共享，手势和字号按预览节点隔离。 */
internal object FilePreviewZoomScript {
    fun register(view: WebView, settings: AppSettingsRepository) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return
        WebViewCompat.addWebMessageListener(view, "ZCodeFileZoom", setOf(UserScriptPage.ORIGIN)) {
                webView, message, _, mainFrame, _ ->
            if (!mainFrame || !UserScriptPage.matches(webView.url.orEmpty()) || settings.hasLearnedFileZoom()) {
                return@addWebMessageListener
            }
            if (message.type != androidx.webkit.WebMessageCompat.TYPE_STRING) return@addWebMessageListener
            when (message.data) {
                "hint" -> settings.markFileZoomHintShown()
                "learned" -> settings.markFileZoomLearned()
            }
        }
    }

    fun build(hint: String, settings: AppSettingsRepository): String = """
        (function(hint, learned, lastHint) {
            if (window.__zcodeFileZoom) return;
            window.__zcodeFileZoom = true;
            const views = new WeakMap();
            let gesture, tip, timer;

            // 旧版 WebView 没有消息监听接口时，仅在当前登录空间保留引导记录。
            const key = 'zmobile.fileZoomGuide';
            if (!window.ZCodeFileZoom && !learned) {
                try {
                    const saved = localStorage.getItem(key);
                    learned = saved === 'learned';
                    lastHint = Number(saved) || lastHint;
                } catch (_) {}
            }

            function remember(event) {
                try {
                    if (window.ZCodeFileZoom) window.ZCodeFileZoom.postMessage(event);
                    else localStorage.setItem(key, learned ? 'learned' : String(lastHint));
                } catch (_) {}
            }

            function hideAfter(delay) {
                clearTimeout(timer);
                timer = setTimeout(function() {
                    tip.style.opacity = '0';
                    timer = setTimeout(function() { tip.remove(); tip = null; }, 150);
                }, delay - 150);
            }

            function show(view, text) {
                clearTimeout(timer);
                if (!tip) {
                    tip = document.createElement('div');
                    tip.id = 'zcode-file-zoom-hint';
                    tip.setAttribute('role', 'status');
                    tip.style.cssText = 'position:fixed;z-index:2147483647;pointer-events:none;transform:translateX(-50%);' +
                        'background:rgba(30,31,36,.94);color:white;border:1px solid #ffffff30;border-radius:14px;' +
                        'font:500 13px/20px sans-serif;padding:7px 13px;text-align:center;width:max-content;box-sizing:border-box;' +
                        'transition:opacity 150ms';
                    document.body.appendChild(tip);
                }
                const rect = view.getBoundingClientRect();
                tip.style.left = (rect.left + rect.width / 2) + 'px';
                tip.style.top = (Math.max(0, rect.top) + 12) + 'px';
                tip.style.maxWidth = (rect.width - 16) + 'px';
                tip.style.opacity = '1';
                tip.textContent = text;
            }

            // 2026-12-29 vivo：文件树、Git 差异和「查看源码」共用 Shadow DOM，
            // 只改外层 font-size 不会影响正文。两个变量同步控制代码、行号和行距。
            function preview(target) {
                const host = target.closest?.('aside diffs-container');
                if (host?.shadowRoot?.querySelector('pre[data-file],pre[data-diff]')) return host;
                return target.closest?.('aside [data-markdown-preview="true"]')?.querySelector(':scope > .p-4');
            }

            function resize(g, size) {
                const {host, view, state} = g;
                if (size === state.size) return;
                const ratio = size / state.size;
                const top = view.scrollTop;
                const code = host.shadowRoot?.querySelector('code[data-code]');
                const left = code?.scrollLeft;
                if (host.shadowRoot) {
                    host.style.setProperty('--diffs-font-size', size + 'px');
                    host.style.setProperty('--diffs-line-height', Math.round(size * state.spacing) + 'px');
                } else {
                    // Markdown 包含独立字号的标题和代码块，只缩放正文，保留排版层级。
                    host.style.zoom = size / state.base;
                }
                state.size = size;
                // 保留双指中点附近的阅读位置，不修改页面视口或全局缩放设置。
                view.scrollTop = (top + g.y) * ratio - g.y;
                if (code) code.scrollLeft = (left + g.x) * ratio - g.x;
                if (!learned) {
                    learned = true;
                    remember('learned');
                }
                g.resized = true;
                show(view, size + 'px');
            }

            function move(e) {
                if (!gesture || !e.isTrusted || e.touches.length !== 2) return;
                const g = gesture;
                if (!g.host.isConnected) return;
                if (e.cancelable) e.preventDefault();
                const [a, b] = e.touches;
                const distance = Math.hypot(a.clientX - b.clientX, a.clientY - b.clientY);
                if (!g.moved) {
                    if (Math.abs(distance - g.start) < Math.max(10, g.start * 0.08)) return;
                    g.moved = true;
                    // 冷却仅限制提示，不影响第二次手势的确认窗口。
                    if (!g.confirm) {
                        const now = Date.now();
                        if (!lastHint || now < lastHint || now - lastHint >= 600000) {
                            lastHint = now;
                            show(g.view, hint);
                            hideAfter(2000);
                            remember('hint');
                        }
                    }
                }
                if (g.confirm) resize(g, Math.max(9, Math.min(30, Math.round(g.size * distance / g.start))));
            }

            function finish(e) {
                if (!gesture || !e.isTrusted) return;
                if (e.type === 'touchend' && e.touches.length) return;
                const g = gesture;
                gesture = null;
                document.removeEventListener('touchmove', move, true);
                if (g.resized) hideAfter(800);
                if (e.type === 'touchend' && g.moved && !learned) {
                    g.state.until = performance.now() + 3000;
                }
            }

            document.addEventListener('touchstart', function(e) {
                if (!e.isTrusted) return;
                // 一次手势中抬起一指再补上，不算第二次；三指操作中止本次识别。
                if (gesture) { finish(e); return; }
                if (e.touches.length !== 2) return;
                const [a, b] = e.touches;
                const host = preview(a.target);
                if (!host || preview(b.target) !== host) return;
                const start = Math.hypot(a.clientX - b.clientX, a.clientY - b.clientY);
                if (start < 12) return;
                const view = host.parentElement;
                const rect = view.getBoundingClientRect();
                if (!views.has(host)) {
                    const style = getComputedStyle(host);
                    const base = parseFloat(style.fontSize);
                    views.set(host, {base, size: base, spacing: parseFloat(style.lineHeight) / base, until: 0});
                }
                const state = views.get(host);
                gesture = {host, view, state, start, size: state.size, confirm: learned || performance.now() < state.until,
                    x: (a.clientX + b.clientX) / 2 - rect.left, y: (a.clientY + b.clientY) / 2 - rect.top};
                if (e.cancelable) e.preventDefault();
                document.addEventListener('touchmove', move, {capture:true, passive:false});
            }, {capture:true, passive:false});
            document.addEventListener('touchend', finish, true);
            document.addEventListener('touchcancel', finish, true);
        })(${JSONObject.quote(hint)}, ${settings.hasLearnedFileZoom()}, ${settings.lastFileZoomHintAt()});
    """.trimIndent()
}
