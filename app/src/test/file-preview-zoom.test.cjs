// 直接运行注入脚本，模拟 WebView 的触摸顺序和 Shadow DOM 预览节点。
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const source = fs.readFileSync(path.join(__dirname,
  '../main/java/ai/zcode/remote/ui/remote/web/FilePreviewZoomScript.kt'), 'utf8')
  .split('"""')[1].replace('${JSONObject.quote(hint)}', '"再次缩放"');

function harness(prefs = {}, native = true) {
  let now = 0;
  const clock = () => 1700000000000 + now;
  const script = source
    .replace('${settings.hasLearnedFileZoom()}', String(!!prefs.learned))
    .replace('${settings.lastFileZoomHintAt()}', String(prefs.lastHint || 0));
  const timers = new Map();
  const messages = [];
  const bridge = {postMessage(event) {
    messages.push(event);
    if (event === 'hint') prefs.lastHint = clock();
    if (event === 'learned') prefs.learned = true;
  }};
  const listeners = new Map();
  const tip = { style: {}, setAttribute() {}, remove() { this.textContent = undefined; } };
  const document = {
    body: { appendChild() {} },
    createElement: () => tip,
    addEventListener(type, fn) {
      assert.ok(!listeners.has(type), '重复安装 ' + type);
      listeners.set(type, fn);
    },
    removeEventListener(type, fn) {
      assert.equal(listeners.get(type), fn);
      listeners.delete(type);
    }
  };
  const context = vm.createContext({
    window: native ? {ZCodeFileZoom: bridge} : {}, document, performance: { now: () => now },
    Date: {now: clock},
    localStorage: {getItem: k => prefs[k], setItem: (k, v) => { prefs[k] = v; }},
    getComputedStyle: host => ({fontSize: host.shadowRoot ? '12px' : '14px', lineHeight: '20px'}),
    clearTimeout(fn) { timers.delete(fn); },
    setTimeout(fn, delay) { timers.set(fn, now + delay); return fn; }
  });
  vm.runInContext(script, context);
  vm.runInContext(script, context);
  function preview(markdown = false) {
    const view = {scrollTop: 100, getBoundingClientRect: () => ({left: 0, top: 0, width: 360})};
    const code = {scrollLeft: 0};
    const host = {
      isConnected: true, parentElement: view,
      shadowRoot: markdown ? null : { querySelector: s => s.startsWith('pre') ? {} : code },
      style: {setProperty(k, v) { this[k] = v; }},
      closest(s) {
        if (!markdown && s === 'aside diffs-container') return host;
        if (markdown && s.includes('data-markdown-preview')) return {querySelector: () => host};
        return null;
      }
    };
    return host;
  }
  function fire(type, points, isTrusted = true) {
    let prevented = false;
    listeners.get('touch' + type)?.({type: 'touch' + type, isTrusted, cancelable: true,
      touches: points.map(([target, clientX]) => ({target, clientX, clientY: 100})),
      preventDefault() { prevented = true; }});
    return prevented;
  }
  function pinch(host, end = 150) {
    fire('start', [[host, 0], [host, 100]]);
    fire('move', [[host, 0], [host, end]]);
    fire('end', [[host, 0]]);
    fire('end', []);
    assert.ok(!listeners.has('touchmove'));
  }
  function advance(ms) {
    const end = now + ms;
    while (timers.size) {
      const [fn, time] = [...timers].sort((a, b) => a[1] - b[1])[0];
      if (time > end) break;
      timers.delete(fn);
      now = time;
      fn();
    }
    now = end;
  }
  return {tip, preview, fire, pinch, advance, messages};
}

test('首轮只提示，第二轮实时改变字号和行距，之后可直接捏合', () => {
  const {preview, pinch, tip, fire} = harness();
  const host = preview();
  pinch(host);
  assert.equal(tip.textContent, '再次缩放');
  assert.equal(host.style['--diffs-font-size'], undefined);
  fire('start', [[host, 0], [host, 100]]);
  fire('move', [[host, 0], [host, 150]]);
  assert.equal(host.style['--diffs-font-size'], '18px');
  assert.equal(host.style['--diffs-line-height'], '30px');
  assert.equal(host.parentElement.scrollTop, 200);
  fire('end', []);
  pinch(host, 30);
  assert.equal(host.style['--diffs-font-size'], '9px');
  pinch(host, 400);
  assert.equal(host.style['--diffs-font-size'], '30px');
});

test('未学会时，超时或更换预览后需重新确认，Markdown 只缩放正文', () => {
  const {preview, pinch, advance} = harness();
  const file = preview(), md = preview(true);
  pinch(file);
  advance(3001);
  pinch(file);
  assert.equal(file.style['--diffs-font-size'], undefined);
  pinch(md);
  assert.equal(md.style.zoom, undefined);
  pinch(md);
  assert.equal(md.style.zoom, 1.5);
  assert.equal(md.parentElement.scrollTop, 200);
});

test('引导两秒淡出，十分钟内换文件不重复提示，冷却到期可以再次引导', () => {
  const {preview, pinch, tip, advance, messages} = harness();
  pinch(preview());
  advance(1850);
  assert.equal(tip.style.opacity, '0');
  advance(150);
  assert.equal(tip.textContent, undefined);
  advance(597999);
  pinch(preview());
  assert.equal(tip.textContent, undefined);
  advance(1);
  pinch(preview());
  assert.equal(tip.textContent, '再次缩放');
  assert.deepEqual(messages, ['hint', 'hint']);
});

for (const native of [true, false]) {
  test((native ? '原生存储' : '旧版网页存储') + '：重建后保留冷却，冷却中可学会，之后所有预览直接缩放', () => {
    const prefs = {};
    const first = harness(prefs, native);
    first.pinch(first.preview());
    const second = harness(prefs, native);
    const file = second.preview();
    second.pinch(file);
    assert.equal(second.tip.textContent, undefined);
    assert.equal(file.style['--diffs-font-size'], undefined);
    second.pinch(file);
    assert.equal(second.tip.textContent, '18px');
    const md = second.preview(true);
    second.pinch(md);
    assert.equal(md.style.zoom, 1.5);
    assert.deepEqual(second.messages, native ? ['learned'] : []);
    const third = harness(prefs, native);
    const fresh = third.preview();
    third.pinch(fresh, 75);
    assert.equal(fresh.style['--diffs-font-size'], '9px');
    assert.deepEqual(third.messages, []);
  });
}

test('调整中保留字号浮层，松手 800 毫秒后消失', () => {
  const {preview, fire, tip, advance} = harness({learned: true});
  const host = preview();
  fire('start', [[host, 0], [host, 100]]);
  fire('move', [[host, 0], [host, 150]]);
  advance(3000);
  assert.equal(tip.textContent, '18px');
  fire('end', []);
  advance(799);
  assert.equal(tip.textContent, '18px');
  advance(1);
  assert.equal(tip.textContent, undefined);
});

test('非预览、单指、跨区、合成事件、平移和抖动都不计为有效缩放', () => {
  const {preview, fire, tip, pinch} = harness();
  const host = preview(), outside = {closest: () => null};
  assert.ok(!fire('start', [[outside, 0], [outside, 80]]));
  assert.ok(!fire('start', [[host, 0]]));
  assert.ok(!fire('start', [[host, 0], [outside, 100]]));
  assert.ok(!fire('start', [[host, 0], [host, 100]], false));
  fire('start', [[host, 0], [host, 100]]);
  fire('move', [[host, 50], [host, 155]]);
  fire('end', []);
  assert.equal(tip.textContent, undefined);
  pinch(host);
  assert.equal(host.style['--diffs-font-size'], undefined);
});

test('同一次缩放的多次移动、补指和取消不解锁字号', () => {
  const {preview, fire, pinch} = harness();
  const host = preview();
  const pair = [[host, 0], [host, 100]];
  fire('start', pair);
  fire('move', [[host, 0], [host, 180]]);
  fire('move', [[host, 0], [host, 60]]);
  fire('end', [[host, 0]]);
  fire('start', pair);
  fire('move', [[host, 0], [host, 150]]);
  fire('end', []);
  fire('start', pair);
  fire('move', [[host, 0], [host, 160]]);
  fire('cancel', []);
  pinch(host);
  assert.equal(host.style['--diffs-font-size'], undefined);
});
