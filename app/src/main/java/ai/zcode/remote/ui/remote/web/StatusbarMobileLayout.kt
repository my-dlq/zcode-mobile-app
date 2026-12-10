package ai.zcode.remote.ui.remote.web

import org.json.JSONObject

/** 只覆盖远控页中状态条脚本的界面。样式独立于用户导入的脚本文件。 */
internal object StatusbarMobileLayout {
    private val css = """
        @media (max-width: 600px), (pointer: coarse) and (max-height: 500px) {
            .zusage-panel.zu-settings[role="dialog"] {
                width: calc(100vw - 16px) !important;
                max-width: 620px !important;
                height: min(720px, calc(100dvh - 16px)) !important;
                max-height: calc(100dvh - 16px) !important;
                top: 50% !important;
                left: 50% !important;
                transform: translate(-50%, -50%) !important;
            }

            .zusage-panel.zu-settings .zu-settings-head {
                min-height: 48px;
                padding: 4px 10px 4px 14px;
            }
            .zusage-panel.zu-settings .zu-settings-close {
                min-width: 40px;
                min-height: 40px;
            }
            .zusage-panel.zu-settings .zu-settings-layout {
                flex-direction: column;
                overflow: hidden;
            }
            .zusage-panel.zu-settings[role="dialog"] .zu-settings-nav {
                display: grid;
                grid-template-columns: repeat(3, minmax(0, 1fr));
                gap: 4px;
                flex: 0 0 auto;
                width: 100%;
                min-width: 0;
                max-height: 34dvh;
                padding: 6px 8px;
                overflow: auto;
                border-inline-end: 0;
                border-bottom: 1px solid var(--zu-ui-c-border, var(--color-border, rgba(127, 127, 127, .25)));
            }
            .zusage-panel.zu-settings .zu-settings-navgroup {
                display: contents;
            }
            .zusage-panel.zu-settings .zu-navcap {
                display: none;
            }
            .zusage-panel.zu-settings[role="dialog"] .zu-navitem {
                justify-content: center;
                flex-direction: column;
                gap: 2px;
                min-width: 0;
                width: 100%;
                min-height: 44px;
                height: auto;
                padding: 5px 2px;
                border-radius: 8px;
            }
            .zusage-panel.zu-settings[role="dialog"] .zu-nav-label {
                display: block !important;
                flex: 0 0 auto;
                position: static;
                width: auto;
                max-width: 100%;
                height: auto;
                margin: 0;
                clip: auto;
                clip-path: none;
                overflow: visible;
                white-space: normal;
                overflow-wrap: anywhere;
                font-size: 11px;
                line-height: 13px;
                text-align: center;
            }
            .zusage-panel.zu-settings .zu-nav-ic {
                flex: 0 0 auto;
                width: 15px;
                height: 15px;
            }
            .zusage-panel.zu-settings .zu-nav-ic svg {
                width: 100%;
                height: 100%;
            }
            .zusage-panel.zu-settings .zu-navitem[aria-current] {
                background: color-mix(in srgb, var(--zu-ui-c-accent, #3b82f6) 15%, transparent);
                color: var(--zu-ui-c-accent, #3b82f6);
            }
            .zusage-panel.zu-settings .zu-settings-body {
                padding: 12px 12px 16px;
                scrollbar-gutter: auto;
            }
            .zusage-panel.zu-settings .zu-settings-body::-webkit-scrollbar {
                width: 4px;
            }

            .zusage-panel.zu-settings label:has(> input[type="radio"]) {
                box-sizing: border-box;
                min-height: 38px;
            }
            .zusage-panel.zu-settings input[type="checkbox"]:not(.zu-notes-body *) {
                box-sizing: border-box;
                flex-basis: 36px;
                width: 36px;
                height: 22px;
            }
            .zusage-panel.zu-settings input[type="checkbox"]:not(.zu-notes-body *)::before {
                top: 3px;
                left: 3px;
                width: 14px;
                height: 14px;
            }
            .zusage-panel.zu-settings input[type="checkbox"]:checked:not(.zu-notes-body *)::before {
                left: calc(100% - 17px);
            }
            .zusage-panel.zu-settings .zu-layout-action {
                min-width: 36px;
                min-height: 36px;
            }
            .zusage-panel.zu-settings .zu-settings-foot {
                min-height: 40px;
                padding: 4px 12px;
            }
            .zusage-panel.zu-settings .zu-settings-foot button {
                min-height: 32px;
            }

            .zusage-root .zu-gear, .zusage-root .zu-more {
                flex-shrink: 0;
                min-width: 40px;
                min-height: 36px;
            }

            /* 弹层仍由脚本定位，限制尺寸后把滚动留在卡片内。 */
            .zusage-tip-root.tip[role="tooltip"], .zusage-panel.zu-sub-pop {
                box-sizing: border-box;
                min-width: 0;
                max-width: calc(100vw - 16px) !important;
                max-height: calc(100dvh - 76px) !important;
                overscroll-behavior: contain;
            }
            .zusage-tip-root.tip {
                overflow: hidden !important;
            }
            .zusage-tip-root.tip[role="tooltip"] > .tbody {
                box-sizing: border-box;
                max-width: 100%;
                max-height: calc(100dvh - 100px) !important;
                overflow-x: hidden !important;
                overflow-y: auto !important;
                overscroll-behavior-y: contain;
            }

            .zusage-tip-root.tip .zu-speed-body .zu-sc-wrap:not(.wide) .zu-sc-plot {
                width: auto;
                min-width: 0;
                margin-inline-end: 8px;
            }
            .zusage-tip-root.tip .zu-speed-body .zu-sc-wrap.wide {
                overscroll-behavior-x: contain;
            }

            .zusage-panel.zu-sub-pop .zu-spb,
            .zusage-panel.zu-sub-pop .zu-spbody {
                min-height: 0;
            }
            .zusage-panel.zu-sub-pop .zu-spbody {
                overscroll-behavior-y: contain;
            }
            .zusage-panel.zu-sub-pop .zu-spnav-item {
                box-sizing: border-box;
                width: calc(100% - 16px);
                min-height: 40px;
                margin-inline: 8px;
            }
            .zusage-panel.zu-sub-pop .zu-spnav-label {
                display: inline !important;
                min-width: 0;
                overflow-wrap: anywhere;
            }
            .zusage-panel.zu-sub-pop .zu-sph-x {
                min-width: 36px;
                min-height: 36px;
            }

            .zu-more-panel {
                overscroll-behavior: contain;
            }
        }

        @media (max-width: 600px) {
            /* 速度摘要在窄屏纵向排列，把完整宽度留给趋势图。 */
            .zusage-tip-root.tip .zu-speed-body {
                flex-direction: column;
                gap: 10px;
            }
            .zusage-tip-root.tip .zu-speed-left,
            .zusage-tip-root.tip .zu-speed-chart {
                flex: 0 0 auto;
                width: 100%;
                max-width: 100%;
            }
            .zusage-tip-root.tip:has(.zu-speed-body) .zu-legend-row {
                flex-direction: column;
                align-items: flex-start;
                gap: 4px;
            }
            .zusage-tip-root.tip:has(.zu-speed-body) .zu-legend-grid {
                width: 100%;
                min-width: 0;
            }
        }

        @media (max-width: 420px) {
            /* 普通趋势图在窄屏上隔列显示时间，保留首末轮和选中的柱。 */
            .zusage-tip-root.tip .zu-speed-chart .zu-sc-wrap:not(.wide)
                .zu-sc-col:is(:nth-child(even), :nth-last-child(2)):not(:first-child, :last-child, :focus-within, .cur) .zu-sc-x {
                visibility: hidden;
            }
        }

        /* 横屏或键盘占用下方空间时，改用可横滑的一排入口。 */
        @media (max-width: 600px) and (max-height: 500px), (pointer: coarse) and (max-height: 500px) {
            .zusage-panel.zu-settings[role="dialog"] .zu-settings-nav {
                display: flex;
            }
            .zusage-panel.zu-settings[role="dialog"] .zu-navitem {
                width: auto;
                flex: 0 0 auto;
                flex-direction: row;
                gap: 4px;
                min-height: 36px;
                padding: 4px 8px;
            }
            .zusage-panel.zu-settings[role="dialog"] .zu-nav-label {
                white-space: nowrap;
            }
        }
    """.trimIndent()

    val script: String by lazy {
        """
        (function() {
            if (document.getElementById('zcode-statusbar-mobile-style')) return;
            const style = document.createElement('style');
            style.id = 'zcode-statusbar-mobile-style';
            style.textContent = ${JSONObject.quote(css)};
            (document.head || document.documentElement).appendChild(style);
        })();
        """.trimIndent()
    }
}
