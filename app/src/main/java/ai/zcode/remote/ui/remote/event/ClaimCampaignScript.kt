package ai.zcode.remote.ui.remote.event

/** Uses the connected desktop's authenticated services, with no separate account/token storage. */
object ClaimCampaignScript {
    val js = """
(function () {
    if (window.__zcodeClaims) return;
    var bridge = window.__zcodeNative;
    if (!bridge) return;
    var services = null, servicesFoundAt = -1, servicesGeneration = 0;
    var offers = [], busy = false, querying = false, lastQuery = 0;
    var REFRESH_MS = 10 * 60 * 1000;
    var activeClaimKey = '', lastStatus = '', captchaSequence = 0;
    var claimDialog = null;
    var CANCELLED = '已取消验证，可重新点击领取';
    var api = window.__zcodeClaims = {};

    function usablePlanService(value) {
        try {
            return value && typeof value.getManualClaimPlanPreviews === 'function' &&
                (typeof value.getRequestVerificationConfig === 'function' || typeof value.getCaptchaConfig === 'function') &&
                typeof value.claimManualPlan === 'function';
        } catch (e) { return false; }
    }
    function checkServiceContext(value) {
        if (!value || (typeof value !== 'object' && typeof value !== 'function')) return false;
        try {
            if (usablePlanService(value.codingPlanSubscriptionService)) {
                services = value; servicesFoundAt = servicesGeneration; return true;
            }
        } catch (e) {}
        return false;
    }
    function findServices() {
        if (services && servicesFoundAt === servicesGeneration) return services;
        // 优先读取当前页面的服务上下文，避免跨工作区搜索时拿到旧代理。
        var anchor = document.querySelector('[data-testid="login-trigger"]') ||
            document.querySelector('[data-testid="manual-claim-plan-banner"]') ||
            document.querySelector('[data-session-id]');
        if (anchor) {
            var key = Object.keys(anchor).find(function (k) { return k.indexOf('__reactFiber') === 0; });
            var fiber = key && anchor[key];
            for (var depth = 0; fiber && depth < 80; depth++, fiber = fiber.return) {
                var st = fiber.memoizedState;
                for (var n = 0; st && n < 40; st = st.next, n++) {
                    if (checkServiceContext(st.memoizedState)) return services;
                }
                if (checkServiceContext(fiber.stateNode)) return services;
            }
        }
        var elements = document.querySelectorAll('*'), roots = [], seen = new Set();
        for (var i = 0; i < elements.length; i++) {
            var key = Object.keys(elements[i]).find(function (k) { return k.indexOf('__reactFiber') === 0; });
            if (!key) continue;
            var root = elements[i][key];
            while (root.return) root = root.return;
            if (roots.indexOf(root) < 0) roots.push(root);
            if (roots.length >= 4) break;
        }
        function check(o) {
            if (!o || (typeof o !== 'object' && typeof o !== 'function') || seen.has(o)) return false;
            seen.add(o);
            try {
                if (checkServiceContext(o)) return true;
            } catch (e) {}
            return false;
        }
        var stack = roots.slice(), count = 0;
        while (stack.length && count++ < 20000) {
            var f = stack.pop(), st = f.memoizedState;
            for (var n = 0; st && n < 40; st = st.next, n++) if (check(st.memoizedState)) return services;
            if (check(f.stateNode)) return services;
            var props = f.memoizedProps || {}, keys = Object.keys(props);
            for (var p = 0; p < keys.length && p < 40; p++) {
                var v = props[keys[p]];
                if (check(v) || check(v && v.value) || check(v && v.current)) return services;
            }
            if (f.child) stack.push(f.child);
            if (f.sibling) stack.push(f.sibling);
        }
        return null;
    }
    function planOf(delivery) {
        var banner = delivery.banner || delivery.popup;
        if (!banner) return null;
        var action = (banner.buttons || []).map(function (b) { return b.action; }).find(function (a) {
            return a && a.type === 'claim_zcode_plan' && a.args && a.args.plan_id;
        });
        if (!action) return null;
        var resource = banner.background || banner.hero;
        var plan = resource && resource.args && resource.args.zcode_plan;
        return { id: action.args.plan_id, name: plan && plan.name || '可领取活动',
            benefits: plan && plan.entitlements || [], delivery: delivery, banner: banner };
    }
    function compactNumber(value) {
        var number = Number(value || 0);
        if (!isFinite(number) || number <= 0) return '';
        if (number >= 100000000) return (number / 100000000).toFixed(number % 100000000 ? 1 : 0) + ' 亿';
        if (number >= 10000) return (number / 10000).toFixed(number % 10000 ? 1 : 0) + ' 万';
        return number.toLocaleString('en-US');
    }
    // Mirrors the desktop banner: max model-usage grant is the headline, model names are the caption.
    function bannerText(offer) {
        var all = offer.plan.benefits;
        var usage = all.filter(function (e) { return e.meter === 'model_usage'; });
        if (!usage.length) usage = all;
        var models = usage.map(function (e) { return e.showName || e.show_name || ''; }).filter(Boolean).join(' · ');
        var amount = usage.reduce(function (max, e) {
            return Math.max(max, Number(e.grantUnits || e.grant_units || 0));
        }, 0);
        var unit = usage.length ? (usage[0].unitType || usage[0].unit_type || '') : '';
        return {
            title: offer.plan.name,
            detail: amount > 0 ? compactNumber(amount) + ' ' + (unit === 'token' ? 'TOKENS' : unit.toUpperCase()) : '活动权益可领取',
            models: models
        };
    }
    // Keep the offer visible in the task list; the conversation dialog remains the native fallback.
    function renderOffers() {
        var host = document.getElementById('zcode-claim-offers');
        var footer = document.querySelector('[data-testid="login-trigger"]');
        // The same WebView can be showing a conversation; remove a stale home banner.
        if (document.querySelector('[data-session-id]') || !footer || !offers.length) {
            if (host) host.remove();
            return;
        }
        var footerRow = footer.parentElement;
        var footerBar = footerRow && footerRow.parentElement;
        if (!footerRow || !footerBar) { if (host) host.remove(); return; }
        var signature = JSON.stringify([busy, activeClaimKey, offers.map(function (o) {
            return [o.key, o.plan.name, bannerText(o), o.plan.banner && o.plan.banner.background];
        })]);
        if (host && host.dataset.signature === signature && host.parentElement === footerBar) return;
        if (host) host.remove();
        host = document.createElement('section');
        host.id = 'zcode-claim-offers';
        host.dataset.signature = signature;
        host.setAttribute('aria-label', '可领取活动');
        host.style.cssText = 'display:flex;flex-direction:column;gap:8px;padding:8px 8px 4px;flex:none;';
        offers.forEach(function (offer) {
            var text = bannerText(offer);
            var card = document.createElement('article');
            card.style.cssText = 'position:relative;overflow:hidden;border-radius:14px;padding:14px;' +
                'min-height:86px;color:#fff;background:linear-gradient(120deg,#111 0%,#24212e 58%,#30235e 100%);';
            var title = document.createElement('div');
            title.textContent = text.title;
            title.style.cssText = 'font-size:12px;line-height:1.4;font-weight:700;letter-spacing:.02em;' +
                'opacity:.9;padding-right:82px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;';
            var benefit = document.createElement('div');
            benefit.textContent = text.detail;
            benefit.style.cssText = 'font-size:22px;line-height:1.2;font-weight:800;margin-top:4px;' +
                'padding-right:82px;overflow-wrap:anywhere;letter-spacing:-.01em;';
            var models = document.createElement('div');
            models.textContent = text.models;
            models.style.cssText = 'font-size:11px;line-height:1.4;margin-top:5px;opacity:.72;' +
                'padding-right:82px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;';
            var action = document.createElement('button');
            action.type = 'button';
            action.textContent = busy && offer.key === activeClaimKey ? '处理中' : '领取';
            action.disabled = busy;
            action.setAttribute('data-zcode-inject', '1');
            action.setAttribute('aria-label', '领取 ' + offer.plan.name);
            action.style.cssText = 'position:absolute;right:12px;top:50%;transform:translateY(-50%);' +
                'min-width:56px;min-height:36px;padding:0 12px;border:1px solid rgba(255,255,255,.7);' +
                'border-radius:999px;background:rgba(255,255,255,.12);color:#fff;font-size:13px;font-weight:600;';
            action.onclick = function (event) {
                event.stopPropagation();
                api.claim(offer.key);
            };
            var orb = document.createElement('span');
            orb.textContent = 'Z';
            orb.setAttribute('aria-hidden', 'true');
            orb.style.cssText = 'position:absolute;right:68px;bottom:-18px;width:72px;height:72px;' +
                'display:flex;align-items:center;justify-content:center;border-radius:18px;' +
                'transform:rotate(18deg);background:linear-gradient(145deg,#5f5cff,#8e5cff);' +
                'box-shadow:0 0 28px rgba(112,84,255,.55);font-size:34px;font-weight:900;opacity:.75;';
            card.appendChild(title);
            card.appendChild(benefit);
            card.appendChild(models);
            card.appendChild(orb);
            card.appendChild(action);
            host.appendChild(card);
        });
        footerBar.insertBefore(host, footerRow);
    }
    async function verificationConfig(svc) {
        // 2026-10-24：桌面 3.16.2 已改名，远程静态页仍调用旧接口。
        // RPC Proxy 对任意属性都返回函数，必须依据实际调用结果判断兼容性。
        if (typeof svc.getRequestVerificationConfig === 'function') {
            try { return await svc.getRequestVerificationConfig(); }
            catch (e) {
                if (!/^Method not found:\s*getRequestVerificationConfig\s*$/i.test(String(e && e.message || e))) throw e;
            }
        }
        if (typeof svc.getCaptchaConfig !== 'function') throw Error('桌面端暂不支持领取验证，请更新 ZCode 后重试');
        return await svc.getCaptchaConfig();
    }
    function status(text, successful) {
        lastStatus = text;
        if (activeClaimKey && typeof bridge.onClaimCampaignStatus === 'function') {
            bridge.onClaimCampaignStatus(activeClaimKey, text, !busy, successful === true, true);
        }
    }
    function dialogElement(tag, id, className, text) {
        var el = document.createElement(tag);
        if (id) el.id = id;
        if (className) el.className = className;
        if (text) el.textContent = text;
        return el;
    }
    function makeDialogPrimary(dialog, id) {
        if (dialog.primary) dialog.primary.remove();
        var button = dialogElement('button', id, 'zc-claim-primary');
        button.type = 'button';
        button.setAttribute('data-zcode-inject', '1');
        dialog.actions.appendChild(button);
        dialog.primary = button;
    }
    function openClaimDialog(offer) {
        if (claimDialog) claimDialog.overlay.remove();
        var overlay = dialogElement('div', 'zcode-claim-dialog');
        overlay.setAttribute('data-zcode-inject', '1');
        var panel = dialogElement('section', null, 'zc-claim-panel');
        panel.setAttribute('role', 'dialog');
        panel.setAttribute('aria-modal', 'true');
        panel.setAttribute('aria-labelledby', 'zcode-claim-dialog-title');
        var style = document.createElement('style');
        style.textContent = '#zcode-claim-dialog{position:fixed!important;inset:0!important;z-index:999999;display:flex!important;align-items:center;justify-content:center;padding:20px;box-sizing:border-box;background:#050508a6;pointer-events:auto!important;}' +
            '#zcode-claim-dialog .zc-claim-panel{box-sizing:border-box;width:100%;max-width:304px;max-height:100%;overflow:auto;padding:23px 17px 18px;border:1px solid #45454b;border-radius:21px;background:#29292d;color:#eeeef2;text-align:center;box-shadow:0 15px 45px #0006;}' +
            '#zcode-claim-dialog .zc-claim-icon{width:57px;height:57px;margin:0 auto 15px;display:grid;place-items:center;border-radius:50%;font-size:29px;font-weight:600;background:#3b335e;color:#c1b7ff;}' +
            '#zcode-claim-dialog .zc-claim-icon.good{background:#284839;color:#94dfa9;}#zcode-claim-dialog .zc-claim-icon.error{background:#523e2b;color:#f5c18e;}' +
            '#zcode-claim-dialog .zc-claim-icon.wait:after{content:"";width:28px;height:28px;border:3px solid #b6acf44d;border-top-color:#a99df8;border-radius:50%;animation:zc-claim-spin .75s linear infinite;}' +
            '@keyframes zc-claim-spin{to{transform:rotate(360deg);}}' +
            '#zcode-claim-dialog h3{margin:0 0 10px;font-size:19px;font-weight:700;line-height:1.4;}' +
            '#zcode-claim-dialog .zc-claim-amount{font-size:15px;line-height:1.5;font-weight:600;color:#d9d1ff;margin:0 0 12px;overflow-wrap:anywhere;}' +
            '#zcode-claim-dialog .zc-claim-detail{font-size:13px;line-height:1.55;color:#b3b3be;overflow-wrap:anywhere;margin:0;}' +
            '#zcode-claim-dialog .zc-claim-actions{display:flex;gap:9px;margin-top:21px;}' +
            '#zcode-claim-dialog button{box-sizing:border-box;min-width:0;height:auto;min-height:44px;padding:10px 12px;border-radius:10px;font-size:14px;font-weight:600;white-space:normal;pointer-events:auto!important;cursor:pointer;}' +
            '#zcode-claim-dialog button[hidden]{display:none!important;}#zcode-claim-dialog button:disabled{opacity:.72;cursor:default;}' +
            '#zcode-claim-dialog .zc-claim-primary{flex:1;border:0;background:#7765e6;color:#fff;}' +
            '#zcode-claim-dialog .zc-claim-secondary{flex:.7;border:1px solid #515159;color:#bcbcc6;background:transparent;}' +
            'html.light #zcode-claim-dialog .zc-claim-panel,html[data-theme="light"] #zcode-claim-dialog .zc-claim-panel{background:#fff;color:#23242d;border-color:#dedde5;}' +
            'html.light #zcode-claim-dialog .zc-claim-detail,html[data-theme="light"] #zcode-claim-dialog .zc-claim-detail{color:#656575;}' +
            'html.light #zcode-claim-dialog .zc-claim-amount,html[data-theme="light"] #zcode-claim-dialog .zc-claim-amount{color:#6452c2;}' +
            'html.light #zcode-claim-dialog .zc-claim-secondary,html[data-theme="light"] #zcode-claim-dialog .zc-claim-secondary{color:#585868;border-color:#dedde5;}';
        var icon = dialogElement('div', null, 'zc-claim-icon');
        icon.setAttribute('aria-hidden', 'true');
        var title = dialogElement('h3', 'zcode-claim-dialog-title');
        var benefit = bannerText(offer);
        var amount = dialogElement('div', null, 'zc-claim-amount', benefit.detail + (benefit.models ? ' · ' + benefit.models : ''));
        var detail = dialogElement('p', 'zcode-claim-dialog-detail', 'zc-claim-detail');
        detail.setAttribute('role', 'status');
        var actions = dialogElement('div', 'zcode-claim-dialog-actions', 'zc-claim-actions');
        var secondary = dialogElement('button', 'zcode-claim-dialog-secondary', 'zc-claim-secondary');
        secondary.type = 'button';
        secondary.setAttribute('data-zcode-inject', '1');
        actions.appendChild(secondary);
        var dialog = {offer:offer, overlay:overlay, icon:icon, title:title, detail:detail, actions:actions,
            secondary:secondary, primary:null, phase:'loading', controller:new AbortController(), successful:false};
        makeDialogPrimary(dialog, 'zcode-claim-captcha-trigger-' + (++captchaSequence));
        panel.appendChild(icon); panel.appendChild(title); panel.appendChild(amount);
        panel.appendChild(detail); panel.appendChild(actions);
        overlay.appendChild(style); overlay.appendChild(panel);
        document.body.appendChild(overlay);
        claimDialog = dialog;
        return dialog;
    }
    function closeClaimDialog(dialog) {
        if (claimDialog !== dialog || busy) return;
        dialog.overlay.remove();
        claimDialog = null;
        if (typeof bridge.onClaimCampaignStatus === 'function') {
            bridge.onClaimCampaignStatus(dialog.offer.key, lastStatus, true, dialog.successful, false);
        }
    }
    function updateClaimDialog(dialog, phase, message) {
        dialog.phase = phase;
        dialog.overlay.setAttribute('data-phase', phase);
        var waiting = phase === 'loading' || phase === 'submitting' || phase === 'awaiting-success';
        var retryVerification = phase === 'manual-retry';
        var succeeded = phase === 'success';
        var failed = phase === 'error';
        dialog.icon.className = 'zc-claim-icon' + (waiting ? ' wait' : succeeded ? ' good' : failed ? ' error' : '');
        dialog.icon.textContent = waiting ? '' : succeeded ? '✓' : failed ? '!' : '↗';
        dialog.title.textContent = phase === 'loading' ? '正在准备安全验证' : phase === 'manual' ? '请完成安全验证' :
            retryVerification ? '请继续安全验证' : phase === 'awaiting-success' ? '正在确认验证结果' :
            phase === 'submitting' ? '正在发放权益' : succeeded ? '领取成功' : /取消/.test(message) ? '已取消验证' :
            /超时|验证未完成/.test(message) ? '验证超时' : /验证码校验失败/.test(message) ? '验证没有通过' : '领取未完成';
        dialog.detail.textContent = message;
        dialog.secondary.hidden = phase === 'submitting' || succeeded;
        dialog.secondary.textContent = failed ? '稍后' : '取消';
        dialog.secondary.onclick = failed ? function () { closeClaimDialog(dialog); } : function () { dialog.controller.abort(); };
        dialog.primary.disabled = waiting;
        dialog.primary.textContent = phase === 'loading' ? '正在准备…' : phase === 'manual' ? '开始验证' :
            retryVerification ? '继续验证' : phase === 'awaiting-success' ? '等待验证结果…' :
            phase === 'submitting' ? '正在领取…' : succeeded ? '完成' : '重新领取';
        if (succeeded) dialog.primary.onclick = function () { closeClaimDialog(dialog); };
        else if (failed) dialog.primary.onclick = function () {
            if (!api.claim(dialog.offer.key)) dialog.detail.textContent = '活动尚未就绪或已结束，请稍后重试';
        };
    }
    async function marketingContext(svc) {
        // 2026-11-04：远程 RPC 未开放 marketing-touch，旧套餐预览接口也已停止返回数据。
        // 兼容请求只发往当前官方 HTTPS 站点；凭证留在页面内，不交给原生或持久化。
        var page = new URL(window.location.href);
        if (page.origin !== 'https://zcode.z.ai') throw Error('unsupported marketing origin');
        var mid = page.searchParams.get('mid');
        var version = page.searchParams.get('app_version');
        if (!mid || !version || !/^\d+\.\d+\.\d+(?:[-+][\w.-]+)?$/.test(version)) {
            throw Error('missing desktop identity');
        }
        var token = await svc.credentialService.load('zcodejwttoken');
        if (typeof token !== 'string' || !token.trim()) throw Error('desktop not signed in');
        token = token.trim();
        // 账户切换必须生成不同通知身份；摘要不能还原凭证，也不会把凭证明文写进通知键。
        var digest = await window.crypto.subtle.digest('SHA-256', new TextEncoder().encode(
            JSON.stringify([page.origin, mid, token])));
        var scope = 'web-' + Array.from(new Uint8Array(digest)).map(function (b) {
            return b.toString(16).padStart(2, '0');
        }).join('');
        return {origin:page.origin, scope:scope, token:token, headers:{
            'Authorization':'Bearer ' + token, 'X-Device-Mid':mid,
            'X-Client-Language':'zh-CN', 'X-ZCode-App-Version':version
        }};
    }
    async function marketingRequest(svc, action) {
        var context = await marketingContext(svc);
        if (action && action.scope !== context.scope) throw Error('marketing identity changed');
        var controller = new AbortController();
        var timer = setTimeout(function () { controller.abort(); }, 15000);
        try {
            var path = '/api/v1/marketing/touch' + (action ? '/action' : '?seq=' + Date.now());
            var headers = Object.assign({}, context.headers);
            if (action) headers['Content-Type'] = 'application/json';
            var response = await fetch(context.origin + path, {
                method:action ? 'POST' : 'GET', headers:headers, signal:controller.signal,
                credentials:'omit', redirect:'error', cache:'no-store',
                body:action ? JSON.stringify({campaign_id:action.campaignId, action_type:'confirm'}) : undefined
            });
            if (!response.ok) throw Error('marketing HTTP ' + response.status);
            var body = await response.json();
            if (!body || body.code !== 0) throw Error('marketing response rejected');
            if ((await svc.credentialService.load('zcodejwttoken') || '').trim() !== context.token) {
                throw Error('marketing identity changed');
            }
            if (action) return;
            if (!body.data || !Array.isArray(body.data.deliveries)) throw Error('invalid marketing data');
            return {scope:context.scope, serverTime:Number(body.data.server_time || 0) * 1000,
                deliveries:body.data.deliveries, httpFallback:true};
        } finally { clearTimeout(timer); }
    }
    async function queryCampaigns(svc) {
        try { return await svc.marketingTouchService.query({locale:'zh-CN'}); }
        catch (e) {
            // 只在能力缺失时切换通道；普通网络/鉴权失败仍交回重试，不改变接口语义。
            var reason = String(e && e.name || '') + ': ' + String(e && e.message || e);
            if (!/Unknown channel:.*marketing-touch|Method not found:\s*query\s*$/i.test(reason)) throw e;
            console.info('[ZCodeClaim] marketing RPC unavailable; using official HTTPS API');
            return await marketingRequest(svc);
        }
    }
    async function refresh(force) {
        if (querying || (!force && Date.now() - lastQuery < REFRESH_MS)) return;
        var svc = findServices();
        if (!svc) {
            servicesGeneration++;
            return;
        }
        querying = true;
        try {
            var result = await queryCampaigns(svc);
            if (!result || !Array.isArray(result.deliveries) || !result.scope) throw Error('invalid delivery');
            offers = result.deliveries.map(function (d) {
                var plan = planOf(d);
                return plan && { plan: plan, key: result.scope + '|' + d.campaign_id + '|' + plan.id,
                    scope: result.scope, httpFallback: result.httpFallback === true };
            }).filter(Boolean);
            lastQuery = Date.now();
            renderOffers();
            bridge.onClaimCampaigns(JSON.stringify(result));
            console.info('[ZCodeClaim] campaign query succeeded; claimable=' + offers.length);
        } catch (e) {
            // Older desktops may only expose plan previews. These provide an entry, without manufacturing deliveries.
            try {
                var preview = await svc.codingPlanSubscriptionService.getManualClaimPlanPreviews();
                offers = (preview.plans || []).filter(function (p) { return p.planId; }).map(function (p) {
                    return {key: 'preview|' + p.planId, scope: '', plan: {id:p.planId, name:p.name || '可领取活动', benefits:p.entitlements || []}};
                });
                lastQuery = Date.now(); renderOffers();
            } catch (ignored) {
                console.warn('[ZCodeClaim] campaign query and legacy preview both failed; will retry');
                services = null;
                servicesGeneration++;
            }
        } finally { querying = false; }
    }
    function waitForVerificationConfig(svc, signal) {
        return new Promise(function (resolve, reject) {
            var timer, settled = false;
            function finish(error, cfg) {
                if (settled) return;
                settled = true;
                clearTimeout(timer);
                signal.removeEventListener('abort', cancel);
                if (error) reject(error); else resolve(cfg);
            }
            function cancel() { finish(Error(CANCELLED)); }
            signal.addEventListener('abort', cancel, {once:true});
            if (signal.aborted) { cancel(); return; }
            timer = setTimeout(function () { finish(Error('领取验证配置加载超时，请重试')); }, 15000);
            verificationConfig(svc).then(function (cfg) { finish(null, cfg); }, finish);
        });
    }
    function loadCaptcha(cfg, signal) {
        if (signal.aborted) return Promise.reject(Error(CANCELLED));
        window.AliyunCaptchaConfig = {region:cfg.region || 'cn', prefix:cfg.prefix || ''};
        if (typeof window.initAliyunCaptcha === 'function') return Promise.resolve();
        return new Promise(function (resolve, reject) {
            var script = document.createElement('script');
            script.src = 'https://o.alicdn.com/captcha-frontend/aliyunCaptcha/AliyunCaptcha.js';
            function finish(error) {
                clearTimeout(timer);
                signal.removeEventListener('abort', cancel);
                script.onload = script.onerror = null;
                if (error) { script.remove(); reject(Error(error)); }
                else resolve();
            }
            function cancel() { finish(CANCELLED); }
            var timer = setTimeout(function () { finish('验证服务加载超时，请重试'); }, 15000);
            signal.addEventListener('abort', cancel, {once:true});
            script.onload = function () {
                finish(typeof window.initAliyunCaptcha === 'function' ? null : '验证服务加载失败，请重试');
            };
            script.onerror = function () { finish('验证服务加载失败，请重试'); };
            document.head.appendChild(script);
        });
    }
    function disposeCaptcha(instance) {
        if (!instance) return;
        try {
            if (typeof instance.destroyCaptcha === 'function') instance.destroyCaptcha();
            else if (typeof instance.destroy === 'function') instance.destroy();
            else if (typeof instance.hide === 'function') instance.hide();
        } catch (e) { console.warn('[ZCodeClaim] captcha cleanup failed'); }
    }
    function captchaFailureInfo(value) {
        var raw = value;
        if (typeof raw === 'string' && raw.length < 4096 && raw.trim().indexOf('{') === 0) {
            try { raw = JSON.parse(raw); } catch (e) {}
        }
        var result = raw && typeof raw === 'object' ? (raw.Result || raw.result || raw) : {};
        var code = result.VerifyCode || result.verifyCode || result.code || result.Code ||
            (raw && typeof raw === 'object' && (raw.VerifyCode || raw.verifyCode || raw.code || raw.Code)) || raw;
        // 仅提取明确的验证码错误码，不记录回调原文、设备标识或验签参数。
        var safeCode = typeof code === 'string' && /^[FT]\d{3}$/.test(code) ? code : '';
        var success = typeof raw === 'object' && raw !== null && (raw.success === true || raw.Success === true);
        var verifyResult = typeof result.verifyResult === 'boolean' ? result.verifyResult : result.VerifyResult;
        return {code:safeCode, success:success, verifyResult:verifyResult};
    }
    function verify(cfg, dialog) {
        return new Promise(function (resolve, reject) {
            var settled = false, instance = null, upgradeShown = false;
            var signal = dialog.controller.signal;
            var holder = document.createElement('div');
            var trigger = dialog.primary;
            holder.id = 'zcode-claim-captcha-' + captchaSequence;
            holder.setAttribute('data-zcode-inject', '1');
            document.body.appendChild(holder);
            function finish(error, value) {
                if (settled) return;
                settled = true;
                clearTimeout(timer);
                signal.removeEventListener('abort', cancel);
                disposeCaptcha(instance);
                holder.remove();
                // SDK 可能在触发按钮上保留监听器；领取后续阶段换成独立按钮，避免重试时重复拉起验证码。
                makeDialogPrimary(dialog, 'zcode-claim-dialog-primary');
                if (error) reject(Error(error)); else resolve(value);
            }
            function cancel() { finish(CANCELLED); }
            function showCaptcha() {
                try {
                    if (instance && typeof instance.show === 'function') instance.show();
                } catch (e) { console.info('[ZCodeClaim] manual captcha trigger required'); }
            }
            function handleFailure(value) {
                if (settled) return;
                var info = captchaFailureInfo(value);
                console.info('[ZCodeClaim] captcha callback fail', {code:info.code || 'unknown',
                    requestSucceeded:info.success, verifyResult:info.verifyResult});
                // 交互答案不通过时，SDK 会在有效周期内刷新题目，用户可继续在同一实例重试。
                if (instance && info.code === 'F015') {
                    var retryMessage = '本次验证操作未通过，请在验证码中重试，或点击继续验证。';
                    updateClaimDialog(dialog, 'manual-retry', retryMessage);
                    status(retryMessage);
                    return;
                }
                // 无痕验证的请求成功、验证未通过可能表示 SDK 需要升级为二次人机验证。
                // 此时保持原验证码实例，让服务端决定并完成交互挑战，避免 destroy 后不断回到首次验证。
                if (instance && info.success && info.verifyResult === false) {
                    var message = '安全服务需要进行进一步验证，若验证码未弹出，请点击继续验证。';
                    updateClaimDialog(dialog, 'manual-retry', message);
                    status(message);
                    if (!upgradeShown) { upgradeShown = true; showCaptcha(); }
                    return;
                }
                // 部分 SDK 会在正式 success 回调前上报中间结果；只等待真实 success 回调返回的验签参数。
                if (instance && ((info.success && info.verifyResult === true) || info.code === 'T006')) {
                    var waitingMessage = '正在等待安全验证的最终结果，请稍候。';
                    updateClaimDialog(dialog, 'awaiting-success', waitingMessage);
                    status(waitingMessage);
                    return;
                }
                var codeText = info.code ? '（' + info.code + '）' : '';
                var reason = '验证码校验失败' + codeText + '，可重新点击领取';
                if (info.code === 'F010' || info.code === 'F011') {
                    reason = '验证码校验失败' + codeText + '，验证次数过多，请稍后重试';
                } else if (/^F00[149]$|^F01[67]$|^F02[245]$/.test(info.code)) {
                    reason = '验证码校验失败' + codeText + '，安全服务拒绝本次验证，可在 ZCode 桌面端领取';
                }
                finish(reason);
            }
            var timer = setTimeout(function () { finish('验证初始化超时，可重新点击领取'); }, 15000);
            signal.addEventListener('abort', cancel, {once:true});
            if (signal.aborted) { cancel(); return; }
            try {
                window.initAliyunCaptcha({SceneId:cfg.sceneId, mode:'popup', language:'cn', showErrorTip:true,
                    element:'#' + holder.id, button:'#' + trigger.id, zIndex:1000000,
                    getInstance:function (i) {
                        if (settled) { disposeCaptcha(i); return; }
                        instance = i;
                        if (!instance) { finish('验证初始化失败，请重试'); return; }
                        clearTimeout(timer);
                        timer = setTimeout(function () { finish('验证未完成，可重新点击领取'); }, 120000);
                        // 无痕验证首次不能通过 show 弹出时，用户仍能在居中卡片内真实点击验证按钮。
                        updateClaimDialog(dialog, 'manual', '点击开始验证，验证通过后即可领取。');
                        status('请完成验证码后领取');
                        // 标准弹出式验证直接调用 SDK；无痕场景由上面的实体按钮触发，避免模拟点击被拦截。
                        showCaptcha();
                    },
                    success:function (p) { var value = typeof p === 'string' ? p : p && p.captchaVerifyParam;
                        finish(value ? null : '验证结果为空，请重试', value); },
                    fail:handleFailure,
                    onError:function (value) {
                        var code = captchaFailureInfo(value).code;
                        finish('验证服务暂不可用' + (code ? '（' + code + '）' : '') + '，请稍后重试');
                    },
                    onClose:function (reason) {
                        if (reason === 'userDismiss') finish(CANCELLED);
                    }
                });
            } catch (e) { finish('无法初始化验证，请稍后重试'); }
        });
    }
    async function claim(offer, dialog) {
        if (busy) return;
        busy = true;
        activeClaimKey = offer.key;
        var successful = false;
        var signal = dialog.controller.signal;
        try {
            if (offer.scope) bridge.onClaimCampaignClicked(offer.key);
            renderOffers();
            updateClaimDialog(dialog, 'loading', '正在加载验证服务，请稍候。');
            status('正在加载领取验证…');
            var svc = findServices().codingPlanSubscriptionService;
            var cfg = await waitForVerificationConfig(svc, signal);
            if (!cfg || !cfg.enabled || !cfg.sceneId) throw Error('活动暂不可领取，请稍后重试');
            await loadCaptcha(cfg, signal);
            status('请完成验证');
            var param = await verify(cfg, dialog);
            if (signal.aborted) throw Error(CANCELLED);
            updateClaimDialog(dialog, 'submitting', '验证已通过，正在为你的账号领取。');
            status('正在领取…');
            var result = await svc.claimManualPlan({planId:offer.plan.id, captchaVerifyParam:param, captchaRegion:cfg.region || ''});
            if (result && result.success) {
                successful = true;
                if (offer.plan.delivery && findServices().marketingTouchService) {
                    // Report a successful explicit user action, never report close/impression during discovery.
                    var report = {scope:offer.scope, campaignId:offer.plan.delivery.campaign_id,
                        actionType:'confirm', locale:'zh-CN'};
                    await (offer.httpFallback ? marketingRequest(findServices(), report) :
                        findServices().marketingTouchService.report(report)).catch(function () {});
                }
                status(offer.plan.name + ' 领取成功');
                offers = offers.filter(function (o) { return o.key !== offer.key; });
                renderOffers();
                setTimeout(function () { refresh(true); }, 2500);
            } else {
                var messages = {1001:'套餐不存在',1002:'活动已结束或暂不可领取',1003:'该套餐已经领取过',
                    1004:'账号或客户端版本不满足领取条件',1005:'今日领取名额已用完',3007:'验证码校验失败，请重试',401:'请先在桌面端登录'};
                throw Error(result && (result.message || messages[result.code]) || '领取失败，请稍后重试');
            }
        } catch (e) {
            services = null;
            servicesGeneration++;
            status(e.message || '领取失败，请稍后重试');
        }
        finally {
            busy = false;
            dialog.successful = successful;
            // 若配置或脚本加载阶段失败，SDK 还未绑定按钮；统一替换为重试/完成按钮。
            if (dialog.primary.id !== 'zcode-claim-dialog-primary') makeDialogPrimary(dialog, 'zcode-claim-dialog-primary');
            updateClaimDialog(dialog, successful ? 'success' : 'error', successful ? '活动权益已领取。' : lastStatus);
            status(lastStatus, successful);
            activeClaimKey = '';
            renderOffers();
        }
    }
    api.refresh = refresh;
    api.render = renderOffers;
    // Native reminders can claim from a task conversation without a dashboard button.
    api.claim = function (key) {
        var offer = offers.find(function (o) { return o.key === key; });
        if (busy || (claimDialog && claimDialog.offer.key !== key) || !offer || !findServices()) return false;
        if (!document.body) return false;
        claim(offer, openClaimDialog(offer)); return true;
    };
    api.handleBack = function () {
        if (!claimDialog) return false;
        if (!busy) closeClaimDialog(claimDialog);
        else if (claimDialog.phase !== 'submitting') claimDialog.controller.abort();
        return true;
    };
    var scheduled = false;
    new MutationObserver(function () {
        if (scheduled) return; scheduled = true;
        setTimeout(function () {
            scheduled = false;
            renderOffers();
        }, 250);
    }).observe(document, {childList:true, subtree:true});
    // First discovery retries until the remote services have paired; successful queries use desktop cadence.
    setInterval(function () { refresh(false); }, 10000);
    window.addEventListener('online', function () { refresh(false); });
    refresh(false);
})();
""".trimIndent()
}
