/**
 * 重启恢复验证：在 verify.cjs 之后运行，复用同一个独立数据目录（见 verify.cjs）。
 * 应用启动后应自动恢复上次游玩的 ROM 并直接出画面；金手指规则和存档槽按游戏恢复，
 * 新增规则不会覆盖已有规则。
 */
const { spawn } = require('node:child_process');
const path = require('node:path');
const http = require('node:http');
const fs = require('node:fs');
const os = require('node:os');

const ROOT = path.resolve(__dirname, '..', '..');
const ELECTRON = path.join(ROOT, 'node_modules', 'electron', 'dist', 'electron.exe');
const PORT = 9238;
const E2E_DIR = path.join(os.tmpdir(), 'gba-studio-e2e');
const PROFILE_DIR = path.join(E2E_DIR, '中文 数据目录');

const results = [];
function check(name, pass, detail) {
  results.push({ name, pass: !!pass });
  console.log(`${pass ? 'PASS' : 'FAIL'}  ${name}${detail ? '  :: ' + detail : ''}`);
}
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
const getJson = (url) => new Promise((res, rej) => {
  http.get(url, (r) => { let b = ''; r.on('data', (c) => { b += c; }); r.on('end', () => res(b)); }).on('error', rej);
});

async function main() {
  if (!fs.existsSync(PROFILE_DIR)) throw new Error('没有找到测试数据目录，请先运行 verify.cjs');
  const env = { ...process.env };
  delete env.ELECTRON_RUN_AS_NODE;
  delete env.NODE_OPTIONS;
  const child = spawn(ELECTRON, ['.', `--remote-debugging-port=${PORT}`, `--user-data-dir=${PROFILE_DIR}`],
    { cwd: ROOT, env, stdio: 'ignore' });
  let ws = null;
  try {
    let page = null;
    for (let i = 0; i < 60 && !page; i++) {
      await wait(500);
      try {
        const targets = JSON.parse(await getJson(`http://127.0.0.1:${PORT}/json`));
        page = targets.find((t) => t.type === 'page' && t.url.includes('index.html'));
      } catch { /* 还没起来 */ }
    }
    if (!page) throw new Error('CDP 端口未就绪');
    const WebSocket = require(path.join(ROOT, 'node_modules/ws'));
    ws = new WebSocket(page.webSocketDebuggerUrl);
    let id = 0;
    const pending = new Map();
    ws.on('message', (raw) => { const m = JSON.parse(raw); if (m.id && pending.has(m.id)) { pending.get(m.id)(m); pending.delete(m.id); } });
    await new Promise((r) => ws.on('open', r));
    const cmd = (method, params = {}) => new Promise((res) => { const i = ++id; pending.set(i, res); ws.send(JSON.stringify({ id: i, method, params })); });
    const ev = async (expr) => {
      const r = await cmd('Runtime.evaluate', { expression: expr, awaitPromise: true, returnByValue: true });
      if (r.result?.exceptionDetails) throw new Error(`页面脚本异常: ${r.result.exceptionDetails.exception?.description || r.result.exceptionDetails.text}`);
      return r.result?.result?.value;
    };
    const waitFor = async (label, expr, timeoutMs = 20000) => {
      const deadline = Date.now() + timeoutMs;
      while (Date.now() < deadline) {
        if (await ev(expr)) return;
        await wait(200);
      }
      throw new Error(`等待超时: ${label}`);
    };
    const openPanel = async (panel) => {
      await ev(`document.querySelector('.rail-item[data-panel=${panel}]')?.click()`);
      await wait(250);
    };

    // 自动恢复：launch.json 里有 lastRomPath，应跳过引导直接加载并出画面
    await waitFor('自动恢复上次游戏', `!document.querySelector('[data-testid=onboarding]') && Number(document.querySelector('[data-testid=frame-count]')?.textContent || 0) > 5`);
    const docTitle = await ev('document.querySelector("[data-testid=doc-title]")?.textContent || ""');
    const frameCount = await ev('Number(document.querySelector("[data-testid=frame-count]")?.textContent || 0)');
    check('重启自动恢复上次游戏', docTitle.includes('POKEMON EMER'), `标题栏: ${docTitle} · 帧: ${frameCount}`);
    check('恢复后状态栏显示运行中', (await ev('document.querySelector("[data-testid=sb-msg]")?.textContent')) === '运行中');

    // 金手指：规则属于这个游戏，重启后还在；新增规则拿到新的 id，不覆盖旧规则
    await openPanel('cheat');
    const cards = () => ev(`[...document.querySelectorAll("[data-testid=cheat-list] .cheat-card")].map(c => ({ id: c.dataset.id, label: c.querySelector('.cl').textContent }))`);
    const before = await cards();
    check('金手指规则在重启后恢复', before.length === 1 && before[0].label === 'max money', JSON.stringify(before));
    await ev(`(() => {
      for (const [id, value] of [['cheatLabel', 'second rule'], ['cheatAddr', '0x0200251C']]) {
        const el = document.getElementById(id);
        Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set.call(el, value);
        el.dispatchEvent(new Event('input', { bubbles: true }));
      }
      document.getElementById('addCheat').click();
    })()`);
    await wait(500);
    const after = await cards();
    check('新增金手指不会覆盖已有规则', after.length === 2 && new Set(after.map((c) => c.id)).size === 2 && after.some((c) => c.label === 'max money'), JSON.stringify(after));

    // 存档槽：verify.cjs 里给绿宝石存过 1、2 两槽
    await openPanel('save');
    const occupied = await ev(`[1, 2].map(s => document.querySelector('[data-act=load][data-slot="' + s + '"]')?.disabled === false)`);
    check('存档槽在重启后恢复', occupied.every(Boolean), JSON.stringify(occupied));
  } finally {
    if (ws) ws.close();
    child.kill();
  }
}

main().catch((err) => {
  console.error('验证异常:', err && err.message || err);
  process.exitCode = 1;
}).finally(() => {
  const passed = results.filter((r) => r.pass).length;
  console.log(`\n=== 结果: ${passed}/${results.length} 通过 ===`);
  if (passed < results.length) process.exitCode = 1;
});
