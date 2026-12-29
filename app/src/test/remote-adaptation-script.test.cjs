// 直接提取 Kotlin 中的原脚本，验证导航边界及同一文档重注的行为。
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');
const base = path.join(__dirname, '../main/java/ai/zcode/remote/ui/remote');
const jumpSource = fs.readFileSync(path.join(base, 'event/SessionJumpScript.kt'), 'utf8')
  .split('return """')[1].split('"""')[0].replace('$tid', 'target');
const activity = fs.readFileSync(path.join(base, 'RemoteControlActivity.kt'), 'utf8');
const backSource = activity.slice(activity.indexOf('private fun dispatchPageBack()'))
  .split('"""')[1];
const webSource = fs.readFileSync(path.join(base, 'web/ZCodeWebViewClient.kt'), 'utf8');
const cssSource = webSource.split('val css = """')[1].split('"""')[0];
const marker = webSource.indexOf('window.__zcodeDashboardAdaptive =');
const behaviorSource = webSource.slice(webSource.lastIndexOf('(function()', marker), webSource.indexOf('""".trimIndent()', marker));
const settingsSource = webSource.slice(webSource.indexOf('private fun injectSettingsLayoutGuards('))
  .split('"""')[1];
const style = { display: 'block', visibility: 'visible', opacity: '1', pointerEvents: 'auto' };
function el(attrs = {}, parent = null) {
  return { nodeType: 1, isConnected: true, parentElement: parent, hidden: false,
    getAttribute: k => attrs[k] ?? null, hasAttribute: k => k in attrs,
    getClientRects: () => [{}], getBoundingClientRect: () => ({ x: 8, y: 12, left: 8, top: 12, right: 371, bottom: 44, width: 363, height: 32 }),
    querySelector: () => null, closest: () => null, scrollIntoView() {}, textContent: '', click() {} };
}
function jumpHarness({ view = 'home', lateBack = false, targetExists = true, startExpanded = false, coveredBySettings = false, exitOverlay = false, coveredByOnboarding = false } = {}) {
  let clock = 0, groups = 0, backs = 0, rows = 0, forbidden = 0, sid = view === 'chat' ? 'other' : '';
  let expanded = startExpanded;
  const timers = new Map(); let timerId = 0;
  const root = el();
  const entry = el(); entry.closest = () => root;
  const session = el({ 'data-session-id': 'other' }); session.getAttribute = () => sid;
  const group = el(); group.click = () => { groups++; expanded = !expanded; };
  const row = el({ 'data-testid': 'task-item-target' }); row.click = () => { rows++; view = 'chat'; sid = 'target'; };
  const back = el(); back.click = () => { backs++; view = 'home'; sid = ''; };
  const settings = el(), onboarding = el(), exit = el();
  exit.click = () => { coveredBySettings = false; coveredByOnboarding = false; };
  settings.querySelector = onboarding.querySelector = () => exitOverlay ? exit : null;
  root.querySelectorAll = s => s.includes('virtual-project-toggle') &&
    ((s.includes('"false"') && !expanded) || (s.includes('"true"') && expanded)) ? [group] : [];
  const document = { body: {},
    querySelector(s) {
      if (s.includes('settings-page')) return coveredBySettings ? settings : null;
      if (s.includes('onboarding-page')) return coveredByOnboarding ? onboarding : null;
      if (s.includes('task-new-button')) return view === 'home' ? entry : null;
      if (s.includes('返回任务首页')) return view === 'chat' && (!lateBack || clock >= 800) ? back : null;
      return null;
    },
    querySelectorAll(s) {
      if (s === '[data-session-id]') return view === 'chat' ? [session] : [];
      if (s === '[data-testid]') return view === 'home' && expanded && targetExists ? [row] : [];
      if (s.includes('button[aria-expanded')) { forbidden++; return [el()]; }
      return [];
    } };
  const context = { window: { getComputedStyle: () => style }, document, WeakSet,
    Date: { now: () => clock }, MutationObserver: class { observe() {} disconnect() {} },
    setInterval(fn) { timers.set(++timerId, fn); return timerId; }, clearInterval(id) { timers.delete(id); } };
  return { run() { vm.runInNewContext(jumpSource, context); },
    advance(ms) { for (const end = clock + ms; clock < end;) { clock += 400; for (const fn of [...timers.values()]) fn(); } },
    state: () => ({ groups, backs, rows, forbidden, sid, timers: timers.size }), context };
}
test('全折叠且没有任务行时仍能展开并跳到目标', () => {
  const h = jumpHarness(); h.run(); h.advance(1200);
  assert.equal(h.state().sid, 'target'); assert.equal(h.state().rows, 1);
  assert.equal(h.state().groups, 1); assert.equal(h.state().forbidden, 0); assert.equal(h.state().timers, 0);
});
test('返回按钮延迟挂载时继续等待，不误触会话折叠器', () => {
  const h = jumpHarness({ view: 'chat', lateBack: true }); h.run(); h.advance(2000);
  assert.equal(h.state().backs, 1); assert.equal(h.state().sid, 'target'); assert.equal(h.state().forbidden, 0);
});
test('目标不存在时有界超时并恢复脚本展开的项目', () => {
  const h = jumpHarness({ targetExists: false }); h.run(); h.advance(20800);
  assert.equal(h.state().rows, 0); assert.equal(h.state().timers, 0); assert.equal(h.state().groups, 2);
});
test('设置页不展开任何项目或通用折叠器', () => {
  const h = jumpHarness({ view: 'settings' }); h.run(); h.advance(20800);
  assert.equal(h.state().groups, 0); assert.equal(h.state().forbidden, 0);
});
test('设置覆盖层后的任务入口和任务行有尺寸时也不能点击', () => {
  const h = jumpHarness({ startExpanded: true, coveredBySettings: true }); h.run(); h.advance(20800);
  assert.equal(h.state().groups, 0); assert.equal(h.state().rows, 0);
});

test('通知从设置覆盖层退出，再展开项目进入目标会话', () => {
  const h = jumpHarness({ coveredBySettings: true, exitOverlay: true }); h.run(); h.advance(2000);
  assert.equal(h.state().sid, 'target'); assert.equal(h.state().rows, 1);
  assert.equal(h.state().groups, 1); assert.equal(h.state().forbidden, 0);
});

test('通知从引导覆盖层退出，原会话不是目标时返回首页后跳转', () => {
  const h = jumpHarness({ view: 'chat', coveredByOnboarding: true, exitOverlay: true }); h.run(); h.advance(2400);
  assert.equal(h.state().sid, 'target'); assert.equal(h.state().backs, 1);
  assert.equal(h.state().forbidden, 0); assert.equal(h.state().timers, 0);
});
test('新跳转取代旧跳转，旧定时器不会继续导航', () => {
  const h = jumpHarness(); h.run(); h.run(); h.advance(1600);
  assert.equal(h.state().rows, 1); assert.equal(h.state().sid, 'target'); assert.equal(h.state().timers, 0);
});
function backHarness(kind) {
  let deviceClicks = 0, settingClicks = 0;
  const hiddenParent = el({ 'aria-hidden': 'true' });
  const device = el({ 'aria-label': '切换设备' }); device.click = () => deviceClicks++;
  const home = el();
  const settingsBack = el({ 'aria-label': '返回工作区', 'data-testid': 'settings-back-button' }, kind === 'hidden-settings' ? hiddenParent : null);
  settingsBack.click = () => settingClicks++;
  const popup = el();
  const compactCard = el({}, kind === 'hidden-compact' ? hiddenParent : null);
  const document = { body: { innerText: '' }, getElementById: () => null,
    querySelector: () => null,
    querySelectorAll(s) {
      if (kind.includes('compact') && s.includes('.zusage-tps-tip')) return [compactCard];
      if (s.includes('role="menu"')) return kind === 'popup' ? [popup] : [];
      if (s.includes('settings-back-button')) return kind.includes('settings') ? [settingsBack] : [];
      if (s === 'button, a, div[role="button"], span[role="button"]') return [device];
      if (s.includes('task-new-button')) return [home];
      return [];
    } };
  const result = vm.runInNewContext(backSource, { document, window: {
    innerWidth: 379, innerHeight: 742, getComputedStyle: () => style,
    getSelection: () => null, history: { length: 1 },
    __zcodeClaims: kind === 'claim' ? { handleBack: () => true } : undefined,
  } });
  return { result, deviceClicks, settingClicks };
}
test('首页返回交给原生退出，不点击切换设备', () => {
  assert.deepEqual(backHarness('home'), { result: 'finish', deviceClicks: 0, settingClicks: 0 });
});
test('明确设置返回仍有效，后台隐藏的设置返回不可命中', () => {
  assert.equal(backHarness('settings').settingClicks, 1);
  assert.deepEqual(backHarness('hidden-settings'), { result: 'finish', deviceClicks: 0, settingClicks: 0 });
});
test('打开菜单时先关闭菜单，不触发页面返回', () => {
  assert.deepEqual(backHarness('popup'), { result: 'dismiss-popup', deviceClicks: 0, settingClicks: 0 });
});
test('领取流程优先处理系统返回，不退出远程页面', () => {
  assert.deepEqual(backHarness('claim'), { result: 'true', deviceClicks: 0, settingClicks: 0 });
});
function fastTouchListener(target, hasDialog = () => false, schedule = fn => fn()) {
  const start=webSource.indexOf("document.addEventListener('touchend', function(e) {",webSource.indexOf('_zcodeFastTouchInstalled'));
  const endMarker='}, { passive: true, capture: true });';
  const end=webSource.indexOf(endMarker,start)+endMarker.length;
  let listener;
  vm.runInNewContext(webSource.slice(start,end),{
    document:{getElementById:id=>id==='zcode-claim-dialog'&&hasDialog()?{}:null,addEventListener:(_,fn)=>listener=fn},
    touchStartX:0,touchStartY:0,touchStartTime:90,touchTarget:target,lastNativeClickAt:0,
    Date:{now:()=>100},setTimeout:schedule
  });
  return listener;
}
test('领取和验证码显示期间 FastTouch 不会补发合成点击', () => {
  let dialogOpen=true,scheduled,clicks=0;
  const target={closest:s=>s.startsWith('button,')?target:null,matches:()=>false,click:()=>clicks++};
  const listener=fastTouchListener(target,()=>dialogOpen,fn=>scheduled=fn);
  const touch={changedTouches:[{clientX:0,clientY:0}]};
  listener(touch);assert.equal(scheduled,undefined);
  dialogOpen=false;listener(touch);assert.equal(typeof scheduled,'function');
  dialogOpen=true;scheduled();assert.equal(clicks,0);
  dialogOpen=false;listener(touch);scheduled();assert.equal(clicks,1);
});
test('最近修改和变更卡片的文件名短滑不补发点击，普通菜单仍可点击', () => {
  for (const scope of ['.composer-status-popover', '[data-slot="collapsible-content"]']) {
    let file = true, clicks = 0;
    const target = {
      closest: s => s.includes(scope) || s.startsWith('button,') ? target : null,
      querySelector: s => file && s.includes('.truncate.text-foreground') ? {} : null,
      matches: () => false,
      click: () => clicks++
    };
    const listener = fastTouchListener(target);
    listener({changedTouches: [{clientX: 23, clientY: 1}]});
    assert.equal(clicks, 0, scope);
    file = false;
    listener({changedTouches: [{clientX: 1, clientY: 1}]});
    assert.equal(clicks, 1, scope);
  }
});
test('返回优先收起精简统计卡，隐藏的卡片不拦截返回', () => {
  assert.equal(backHarness('compact').result, 'dismiss-popup');
  assert.equal(backHarness('hidden-compact').result, 'finish');
});
test('远程菜单直接返回连接列表并保留后台远程页', () => {
  const listener = activity.match(/menuBinding\.menuItemConnectionList\.setOnClickListener\s*\{([^}]+)\}/)?.[1];
  assert.ok(listener);
  assert.match(listener, /popup\.dismiss\(\)[\s\S]*exitToDeviceList\(\)/);
  assert.doesNotMatch(listener, /finish\(|dispatchPageBack|clear/);
  const menu = fs.readFileSync(path.join(__dirname, '../main/res/layout/popup_remote_menu.xml'), 'utf8');
  assert.match(menu, /menuItemConnectionList/);
  assert.equal((menu.match(/android:layout_height="44dp"/g) || []).length, 8);
  assert.match(menu, /android:src="@drawable\/ic_login"/);
  assert.doesNotMatch(menu, /android:layout_height="52dp"/);
  assert.match(menu, /android:paddingTop="4dp"/);
  assert.match(menu, /android:paddingBottom="4dp"/);
  for (const locale of ['values', 'values-en']) {
    const strings = fs.readFileSync(path.join(__dirname, `../main/res/${locale}/strings.xml`), 'utf8');
    assert.equal((strings.match(/name="menu_connection_list"/g) || []).length, 1);
  }
});

test('设置侧栏覆盖紧凑横排及双行网格，导航保留独立纵向滚动', () => {
  const rules = [...cssSource.replace(/\/\*[\s\S]*?\*\//g, '').matchAll(/([^{}]+)\{([^{}]*)\}/g)];
  const rule = selector => {
    const found = rules.find(([, selectors]) => selectors.trim() === selector);
    assert.ok(found, `缺少规则：${selector}`);
    return found[2];
  };
  const root = rule('[data-testid="settings-page"]');
  assert.match(root, /grid-template-columns:\s*44px minmax\(0, 1fr\) !important/);
  assert.match(root, /grid-template-rows:\s*minmax\(0, 1fr\) !important/);
  const column = rule('[data-testid="settings-page"] > aside[class*="min-w-0"] > div.flex.h-full.flex-col');
  assert.match(column, /flex-direction:\s*column !important/);
  assert.match(column, /align-items:\s*stretch !important/);
  const nav = rule('[data-testid="settings-page"] > aside[class*="min-w-0"] nav');
  assert.match(nav, /min-height:\s*0 !important/);
  assert.match(nav, /min-width:\s*44px !important/);
  assert.match(nav, /overflow-y:\s*auto !important/);
  assert.match(nav, /overflow-x:\s*hidden !important/);
  assert.match(nav, /scrollbar-width:\s*none !important/);
  const scrollbar = rule('[data-testid="settings-page"] > aside[class*="min-w-0"] nav::-webkit-scrollbar');
  assert.match(scrollbar, /display:\s*none !important/);
  const entry = rule('[data-testid="settings-page"] > aside nav button[aria-label][class*="rounded-xl"]');
  assert.match(entry, /min-width:\s*40px !important/);
  assert.match(entry, /min-height:\s*36px !important/);
  assert.ok(!cssSource.includes('aside[class*="min-w-0"] nav[class*="overflow-y-auto"]'));
});

test('自定义供应商仅放行已确认的原生点击', () => {
  const listeners = [];
  let confirmCount = 0;
  let accepted = false;
  const document = { addEventListener() {} };
  const window = {
    addEventListener(type, handler, capture) {
      if (type === 'click') listeners.push({ handler, capture });
    },
    confirm() { confirmCount++; return accepted; }
  };
  vm.runInNewContext(settingsSource, { document, window });
  vm.runInNewContext(settingsSource, { document, window });
  assert.equal(listeners.length, 1);
  assert.equal(listeners[0].capture, true);

  function click(isTrusted, custom = true) {
    let prevented = false;
    let stopped = false;
    listeners[0].handler({
      isTrusted,
      target: { closest: () => custom ? { disabled: false } : null },
      preventDefault() { prevented = true; },
      stopImmediatePropagation() { stopped = true; }
    });
    return [prevented, stopped];
  }

  assert.deepEqual(click(true, false), [false, false]);
  assert.deepEqual(click(false), [true, true]);
  assert.equal(confirmCount, 0);
  assert.deepEqual(click(true), [true, true]);
  accepted = true;
  assert.deepEqual(click(true), [false, false]);
  assert.equal(confirmCount, 2);
});

test('完整适配脚本重注不增加行为监听，样式和模式仍可更新', () => {
  const nodes = new Map(); let observers = 0, listeners = 0;
  function node() { return { style: {}, appendChild(n) { nodes.set(n.id, n); }, querySelector: () => null,
    querySelectorAll: () => [], remove() { nodes.delete(this.id); } }; }
  const document = { head: node(), body: node(), documentElement: node(),
    getElementById: id => nodes.get(id), createElement: node,
    querySelector: () => null, querySelectorAll: () => [], addEventListener() { listeners++; } };
  const context = { document, window: { addEventListener() { listeners++; }, getComputedStyle: () => style },
    HTMLElement: class { focus() {} }, MutationObserver: class { observe() { observers++; } },
    requestAnimationFrame: () => 1, setTimeout: () => 1, clearTimeout() {}, console };
  const inject = (adaptive, css) => vm.runInNewContext(behaviorSource
    .replaceAll('$dashboardAdaptive', String(adaptive)).replaceAll('$dashboardCss', 'dashboard').replaceAll('$css', css), context);
  inject(true, 'first');
  assert.equal(context.window.__zcodePageBehaviorsInstalled, true);
  const first = { observers, listeners }; assert.ok(observers > 0 && listeners > 0);
  for (let i = 0; i < 10; i++) inject(false, 'updated');
  assert.deepEqual({ observers, listeners }, first);
  assert.equal(nodes.get('zcode-mobile-fast-touch-style').innerHTML, 'updated');
  assert.equal(nodes.has('zcode-dashboard-adaptive-style'), false);
  assert.equal(context.window.__zcodeDashboardAdaptive, false);
});
