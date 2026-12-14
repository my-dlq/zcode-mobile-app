package ai.zcode.remote.ui.remote.web

import org.json.JSONObject

/** 适配远控页中状态条脚本的界面与触摸，不修改导入的脚本文件。 */
internal object StatusbarMobileLayout {
    private val css = """
        /* 竖屏给底部状态栏留出空间，避免设置页的反馈按钮盖住齿轮入口。 */
        @media (max-width: 600px) and (min-height: 501px) {
            .zusage-panel.zu-settings[role="dialog"] {
                --zcode-bar-space: 68px;
            }
        }
        @media (max-width: 600px), (pointer: coarse) and (max-height: 500px) {
            /* 只缩小脚本自己的字号令牌，按钮的点击热区单独保留。 */
            :is(.zusage-root, .zusage-tip-root, .zusage-panel, .zu-more-panel,
                .zusage-quota-tip, .zusage-rate-tip, .zusage-git-tip, .zusage-sysmon-tip, .zu-tsb) {
                --ui-font-size: 12px !important;
                --zu-ui-fs-base: 12px !important;
                --zu-ui-fs-sm: 11px !important;
                --zu-ui-fs-xs: 10px !important;
                -webkit-text-size-adjust: 100%;
            }

            .zusage-panel.zu-settings[role="dialog"] {
                width: calc(100vw - 16px) !important;
                max-width: 620px !important;
                height: min(640px, calc(100dvh - 16px - var(--zcode-bar-space, 0px))) !important;
                max-height: calc(100dvh - 16px) !important;
                top: calc(50% - var(--zcode-bar-space, 0px) / 2) !important;
                left: 50% !important;
                transform: translate(-50%, -50%) !important;
            }

            .zusage-panel.zu-settings .zu-settings-head {
                min-height: 44px;
                padding: 2px 8px 2px 12px;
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
                min-height: 38px;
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
                padding: 8px 10px 12px;
                scrollbar-gutter: auto;
            }

            .zusage-panel.zu-settings label:has(> input[type="radio"]) {
                box-sizing: border-box;
                min-height: 38px;
            }
            .zusage-panel.zu-settings label:has(> input[type="checkbox"]) {
                min-height: 36px;
                touch-action: manipulation;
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
            .zusage-root .zu-main .it {
                min-height: 32px;
                touch-action: manipulation;
            }

            /* 弹层仍由脚本定位，限制尺寸后把滚动留在卡片内。 */
            .zusage-tip-root.tip[role="tooltip"], .zusage-panel.zu-sub-pop, .zusage-tps-tip {
                --zcode-stat-card-height: min(72dvh, calc(100dvh - 76px));
                box-sizing: border-box;
                min-width: 0;
                max-width: calc(100vw - 24px) !important;
                max-height: var(--zcode-stat-card-height) !important;
                overscroll-behavior: contain;
            }
            .zusage-tip-root.tip[role="tooltip"] {
                padding: 6px 9px !important;
                overflow: hidden !important;
            }
            .zusage-tip-root.tip[role="tooltip"] > .tbody {
                box-sizing: border-box;
                max-width: 100%;
                max-height: calc(var(--zcode-stat-card-height) - 14px) !important;
                overflow-x: hidden !important;
                overflow-y: auto !important;
                overscroll-behavior-y: contain;
            }
            .zusage-tps-tip.tip {
                overflow-x: hidden;
                overflow-y: auto;
            }
            :is(.zusage-tip-root, .zusage-tps-tip) .zu-sl-main {
                font-size: 27px !important;
                margin-top: 5px;
            }
            :is(.zusage-tip-root, .zusage-tps-tip) .zu-sl-unit {
                font-size: 13px;
            }

            /* 精简模式也是桌面图例，固定五列会把长速度区间挤到相邻格。 */
            :is(.zusage-tip-root.tip, .zusage-tps-tip) .zu-legend-grid:not(.zu-legend-inline) {
                grid-template-columns: repeat(auto-fit, minmax(min(100%, 88px), 1fr));
                gap: 5px 8px;
            }
            :is(.zusage-tip-root.tip, .zusage-tps-tip) .zu-legend-grid:not(.zu-legend-inline) .zu-legend-item {
                gap: 4px;
                padding: 3px 4px;
            }
            :is(.zusage-tip-root.tip, .zusage-tps-tip) .zu-legend-grid:not(.zu-legend-inline) .zu-legend-item > :last-child {
                min-width: 0;
                font-size: 11px;
                line-height: 1.4;
                white-space: normal;
                overflow-wrap: anywhere;
            }

            /* 旧版精简卡在速度主体和摘要末尾各渲染一份相同的颜色对照。 */
            .zusage-tps-tip:has(> .zu-stat-tip--speed > .zu-legend-grid:not(.zu-legend-inline))
                > :is(.zu-legend-head, .zu-legend-grid) {
                display: none;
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
                padding: 8px 10px;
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

            /* 弹层本体与内部列表、图表都沿用已有的 overflow，只隐藏滚动条。 */
            :is(.zusage-tip-root.tip[role="tooltip"], .zusage-panel, .zu-more-panel,
                .zusage-quota-tip, .zusage-rate-tip, .zusage-git-tip, .zusage-sysmon-tip),
            :is(.zusage-tip-root.tip[role="tooltip"], .zusage-panel, .zu-more-panel,
                .zusage-quota-tip, .zusage-rate-tip, .zusage-git-tip, .zusage-sysmon-tip) * {
                scrollbar-width: none !important;
            }
            :is(.zusage-tip-root.tip[role="tooltip"], .zusage-panel, .zu-more-panel,
                .zusage-quota-tip, .zusage-rate-tip, .zusage-git-tip, .zusage-sysmon-tip)::-webkit-scrollbar,
            :is(.zusage-tip-root.tip[role="tooltip"], .zusage-panel, .zu-more-panel,
                .zusage-quota-tip, .zusage-rate-tip, .zusage-git-tip, .zusage-sysmon-tip) *::-webkit-scrollbar {
                display: none !important;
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

            function dismissPopover(element) {
                element?.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', cancelable: true }));
            }

            const popoverContent = '.zusage-panel, .zu-more-panel, .tip[class*="zusage-"], .zu-sv-portal, ' +
                '.zu-arc-logdlg, .zu-rot-pk-dlg, .zu-mp-ov, .zu-compact-dlg, .zu-qd-dlg, .zu-ud-dlg';
            document.addEventListener('pointerup', function(event) {
                if (!event.isTrusted || !event.isPrimary || event.pointerType !== 'touch') return;
                const target = event.target;
                const bars = document.getElementsByClassName('zusage-root');
                if (!bars.length || target.closest?.(popoverContent)) return;

                const panel = document.querySelector('.zusage-panel.open');
                if (panel && !(panel.matches('.zu-settings') && target.closest?.('.zu-gear')) &&
                    !(panel.matches('.zu-sub-pop') && target.closest?.('.zu-sub'))) {
                    dismissPopover(panel);
                }
                for (const bar of bars) {
                    const entry = bar.querySelector('[aria-describedby^="zusage-tip"]');
                    if (entry && !entry.contains(target)) dismissPopover(bar.querySelector('.zu-main'));
                }
                if (!target.closest?.('.zu-tsb') && document.querySelector('.zusage-tps-tip')?.offsetHeight) {
                    dismissPopover(document.querySelector('.zu-tsb'));
                }
            }, true);
            document.addEventListener('mousedown', function(event) {
                if (!event.sourceCapabilities?.firesTouchEvents || !document.activeElement?.matches('.zu-tsb')) return;
                if (event.target.closest?.('.zusage-tps-tip') &&
                    !event.target.closest('input, textarea, select, [contenteditable="true"]')) {
                    event.preventDefault();
                }
            }, true);

            const entrySelector = '.zusage-root .zu-main .it[data-zu-key][tabindex="0"]:not([data-zu-key="system"]), ' +
                '.zusage-root .zu-more, .zu-tsb';
            function cardFor(entry) {
                if (entry.matches('.zu-tsb, .zu-more')) {
                    const subPanel = document.querySelector('.zu-sub-pop.open');
                    if (subPanel) return subPanel;
                }
                if (entry.matches('.zu-tsb')) return document.querySelector('.zusage-tps-tip');
                const id = entry.getAttribute('aria-describedby');
                return id ? document.getElementById(id) : null;
            }

            // 触摸会在 click 前触发聚焦并打开卡片，按下时先记录已展开的入口。
            let openEntry = null;
            document.addEventListener('pointerdown', function(event) {
                if (!event.isTrusted || !event.isPrimary) return;
                const entry = event.pointerType === 'touch' && event.target.closest?.(entrySelector);
                openEntry = entry && cardFor(entry)?.offsetHeight ? entry : null;
            }, true);
            document.addEventListener('pointercancel', function(event) {
                if (event.isPrimary) openEntry = null;
            }, true);
            document.addEventListener('mouseenter', function(event) {
                // 触摸兼容鼠标事件会排一个延迟悬停，导致刚点关的速度卡又弹回来。
                if (event.sourceCapabilities?.firesTouchEvents && event.target.matches?.('.zu-tsb')) {
                    event.stopPropagation();
                }
            }, true);
            document.addEventListener('click', function(event) {
                if (!event.isTrusted ||
                    (event.pointerType !== 'touch' && !event.sourceCapabilities?.firesTouchEvents)) return;
                const entry = event.target.closest?.(entrySelector);
                const closeCard = entry && entry === openEntry;
                openEntry = null;
                if (!entry) return;
                if (closeCard) {
                    event.stopPropagation();
                    dismissPopover(entry.closest('.zusage-root')?.querySelector('.zu-main') || entry);
                    return;
                }
                if (entry.matches('.zu-more') || cardFor(entry)?.offsetHeight) return;
                // 入口仍保留焦点时手动触发已有的聚焦打开逻辑，免等悬停计时。
                if (document.activeElement === entry) entry.blur();
                entry.focus({ preventScroll: true });
            }, true);
        })();
        """.trimIndent()
    }
}
