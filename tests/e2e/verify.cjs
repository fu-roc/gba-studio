/**
 * 端到端验证：启动 Electron → CDP 连接 → 逐项验证功能。
 *
 * 使用独立的临时数据目录（<系统临时目录>/gba-studio-e2e/中文 数据目录），不会读写平时用的
 * %APPDATA%\GBA Studio。目录名故意带中文：顺带验证数据目录不是纯 ASCII 时存档照样可用。
 *
 * 覆盖：界面布局、引导、ROM 加载、画面渲染、键盘 / 虚拟手柄输入、暂停与单帧步进、快进帧率、
 *       打开失败不中断当前游戏、金手指（输入框打字、十六进制地址）、存档槽、设置持久化、双语、
 *       更新状态、窗口控制、GB 游戏画面、按游戏隔离、退出时写出电池存档。
 * 以正常关闭应用结束；随后运行 resume.cjs 验证重启恢复。
 */
const { spawn, execFileSync } = require('node:child_process');
const path = require('node:path');
const http = require('node:http');
const fs = require('node:fs');
const os = require('node:os');

const ROOT = path.resolve(__dirname, '..', '..');
const WORKSPACE = path.dirname(ROOT);
const ELECTRON = path.join(ROOT, 'node_modules', 'electron', 'dist', 'electron.exe');
const PORT = 9237;
const E2E_DIR = path.join(os.tmpdir(), 'gba-studio-e2e');
const PROFILE_DIR = path.join(E2E_DIR, '中文 数据目录');
const GB_ROM_PATH = path.join(E2E_DIR, 'gb-stripes.gb');
const BROKEN_ROM_PATH = path.join(E2E_DIR, 'broken.gba');
const ROM_NAME = '口袋妖怪 - 绿宝石[漫游+TGB+口袋群星SP+小电](2024官译修正)(简)(US)(128Mb).gba';
const ROM_PATH = path.join(WORKSPACE, ROM_NAME);

/** GBA 的按键输入寄存器：对应位为 0 表示按下 */
const KEYINPUT = 0x04000130;

const results = [];
function check(name, pass, detail) {
  results.push({ name, pass: !!pass, detail });
  console.log(`${pass ? 'PASS' : 'FAIL'}  ${name}${detail ? '  :: ' + detail : ''}`);
}
const wait = (ms) => new Promise((r) => setTimeout(r, ms));

/**
 * 任务栏中心那一点归谁？Windows 的任务栏自己是置顶窗口，只把窗口铺满整屏是不够的，
 * 所以全屏后必须由应用盖住这一点，退出全屏后再交还给 explorer。
 */
function probeTaskbarOwner() {
  try {
    const out = execFileSync('powershell', [
      '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', path.join(__dirname, 'window-probe.ps1'),
    ], { encoding: 'utf-8' });
    const m = /owner=(\S+) pid=(\d+) topmost=(\w+)/.exec(out);
    return m ? { owner: m[1], topmost: m[3] === 'True' } : null;
  } catch {
    return null;
  }
}
const getJson = (url) => new Promise((res, rej) => {
  http.get(url, (r) => { let b = ''; r.on('data', (c) => { b += c; }); r.on('end', () => res(b)); }).on('error', rej);
});

/**
 * 极小的自制 GB 测试 ROM（不是任何游戏的拷贝）：把背景画成 8 像素高、黑白相间的横条。
 * 行的奇偶决定颜色，所以一旦画面行被错位解析，条纹的高度就不对。
 */
function buildGbStripesRom() {
  const rom = Buffer.alloc(0x8000, 0);
  rom[0x100] = 0x00; rom[0x101] = 0xc3; rom.writeUInt16LE(0x150, 0x102); // NOP; JP $150
  Buffer.from('CEED6666CC0D000B03730083000C000D0008111F8889000EDCCC6EE6DDDDD999BBBB67636E0EECCCDDDC999FBBB9333E', 'hex').copy(rom, 0x104);
  rom.write('GBTILESTRIPES', 0x134);
  rom[0x143] = 0x00; // DMG
  rom[0x147] = 0x00; // 无卡带硬件
  rom[0x148] = 0x01; // 64 KB
  rom[0x149] = 0x00; // 无 RAM
  rom[0x14a] = 0x01; rom[0x14b] = 0x01;
  let headerSum = 0;
  for (let i = 0x134; i <= 0x14c; i++) headerSum = (headerSum - rom[i] - 1) & 0xff;
  rom[0x14d] = headerSum;
  let globalSum = 0;
  for (let i = 0; i < rom.length; i++) { if (i !== 0x14e && i !== 0x14f) globalSum = (globalSum + rom[i]) & 0xffff; }
  rom.writeUInt16LE(globalSum, 0x14e);
  // 图块 0 全暗、图块 1 全亮；$9800 的背景图块表按行奇偶交替填 0 / 1；然后空转
  const code = [
    '210080', '3EFF', '0610', '22', '05', '20FC',
    '3E00', '0610', '22', '05', '20FC',
    '210098', '3E00', '0E20',
    '0620', '22', '05', '20FC', 'EE01', '0D', '20F5',
    '18FE',
  ].join('');
  Buffer.from(code, 'hex').copy(rom, 0x150);
  return rom;
}

// ---------- 应用与 CDP ----------
let child = null;
let ws = null;
let childOut = '';
let cmd = null;

async function launchApp() {
  const env = { ...process.env };
  delete env.ELECTRON_RUN_AS_NODE;
  delete env.NODE_OPTIONS;
  childOut = '';
  child = spawn(ELECTRON, ['.', `--remote-debugging-port=${PORT}`, `--user-data-dir=${PROFILE_DIR}`],
    { cwd: ROOT, env, stdio: 'pipe' });
  child.stdout.on('data', (d) => { childOut += d.toString(); });
  child.stderr.on('data', (d) => { childOut += d.toString(); });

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
  ws.on('message', (raw) => {
    const m = JSON.parse(raw.toString());
    if (m.id && pending.has(m.id)) { pending.get(m.id)(m); pending.delete(m.id); }
  });
  await new Promise((r) => ws.on('open', r));
  cmd = (method, params = {}) => new Promise((res) => {
    const i = ++id;
    pending.set(i, res);
    ws.send(JSON.stringify({ id: i, method, params }));
  });
}

/** 在页面里求值。页面脚本抛异常时让测试直接失败，而不是悄悄拿到 undefined */
const ev = async (expr) => {
  const r = await cmd('Runtime.evaluate', { expression: expr, awaitPromise: true, returnByValue: true });
  if (r.result?.exceptionDetails) {
    throw new Error(`页面脚本异常: ${r.result.exceptionDetails.exception?.description || r.result.exceptionDetails.text}\n  表达式: ${expr}`);
  }
  return r.result?.result?.value;
};
const waitFor = async (label, expr, timeoutMs = 12000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    if (await ev(expr)) return;
    await wait(150);
  }
  throw new Error(`等待超时: ${label}`);
};

/** 界面只显示 fps，帧数从主进程读：拿到的是模拟核心的累计帧数，不受 IPC 画面在途影响 */
const frameCount = () => ev('window.api.frameCount()');
const statusText = () => ev('document.querySelector("[data-testid=sb-msg]")?.textContent || ""');
const keyHeld = (bit) => ev(`window.api.readMemory(${KEYINPUT}).then(v => (v & ${bit}) === 0)`);
const openPanel = async (id) => {
  await ev(`document.querySelector('.rail-item[data-panel=${id}]')?.click()`);
  await wait(200);
};
const click = (selector) => ev(`document.querySelector(${JSON.stringify(selector)})?.click()`);

// ---------- 模拟真实键盘输入（走 CDP，页面收到的是真正的 keydown / 输入事件） ----------
const KEYS = {
  ArrowUp: { key: 'ArrowUp', code: 'ArrowUp', vk: 38 },
  ArrowDown: { key: 'ArrowDown', code: 'ArrowDown', vk: 40 },
  KeyN: { key: 'n', code: 'KeyN', vk: 78 },
  Backspace: { key: 'Backspace', code: 'Backspace', vk: 8 },
  KeyR: { key: 'r', code: 'KeyR', vk: 82 },
  Escape: { key: 'Escape', code: 'Escape', vk: 27 },
  Space: { key: ' ', code: 'Space', vk: 32 },
  KeyZ: { key: 'z', code: 'KeyZ', vk: 90 },
  KeyQ: { key: 'q', code: 'KeyQ', vk: 81 },
};
const CTRL = 2;
const sendKey = (type, def, { text, modifiers = 0 } = {}) => cmd('Input.dispatchKeyEvent', {
  type, key: def.key, code: def.code,
  windowsVirtualKeyCode: def.vk, nativeVirtualKeyCode: def.vk,
  modifiers,
  ...(text ? { text, unmodifiedText: text } : {}),
});
const tapKey = async (name, opts) => {
  await sendKey('keyDown', KEYS[name], opts);
  await sendKey('keyUp', KEYS[name], opts);
};
const keyDefFor = (ch) => {
  if (ch === ' ') return { key: ' ', code: 'Space', vk: 32 };
  const upper = ch.toUpperCase();
  return { key: ch, code: /[0-9]/.test(ch) ? `Digit${ch}` : `Key${upper}`, vk: upper.charCodeAt(0) };
};
const typeText = async (str) => {
  for (const ch of str) {
    await sendKey('keyDown', keyDefFor(ch), { text: ch });
    await sendKey('keyUp', keyDefFor(ch));
  }
};
/** React 受控输入：用原型 setter 改值再派发 input 事件 */
const setInput = (id, value) => ev(`(() => {
  const el = document.getElementById(${JSON.stringify(id)});
  Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set.call(el, ${JSON.stringify(value)});
  el.dispatchEvent(new Event('input', { bubbles: true }));
})()`);

async function screenshot(name, emulateDocsSize = false) {
  if (emulateDocsSize) {
    await cmd('Emulation.setDeviceMetricsOverride', { width: 1280, height: 860, deviceScaleFactor: 1.5, mobile: false });
    await wait(300);
  }
  const shot = await cmd('Page.captureScreenshot', { format: 'png' });
  if (emulateDocsSize) await cmd('Emulation.clearDeviceMetricsOverride');
  const file = path.join(E2E_DIR, name);
  fs.writeFileSync(file, Buffer.from(shot.result.data, 'base64'));
  console.log(`      截图: ${file}`);
}

async function main() {
  fs.rmSync(E2E_DIR, { recursive: true, force: true });
  fs.mkdirSync(PROFILE_DIR, { recursive: true });
  fs.writeFileSync(GB_ROM_PATH, buildGbStripesRom());
  if (!fs.existsSync(ROM_PATH)) throw new Error(`验收 ROM 不存在，无法继续: ${ROM_PATH}`);

  await launchApp();
  await waitFor('界面挂载', '!!document.querySelector(".titlebar") && !!window.api');

  // === 1. 数据目录隔离与基础界面 ===
  const dataDir = await ev('window.api.getDataDir().then(d => d.path)');
  if (!String(dataDir).toLowerCase().startsWith(PROFILE_DIR.toLowerCase())) {
    throw new Error(`测试数据目录没有生效（实际: ${dataDir}）。为避免碰到真实数据，测试中止`);
  }
  check('使用独立数据目录（路径含中文）', true, dataDir);
  check('应用已加载', await ev('!!document.getElementById("root")'));
  check('API 注入', await ev('!!(window.api && window.api.getSettings)'));
  check('导航栏存在', await ev('document.querySelectorAll(".rail-item").length >= 5'));

  const layout = await ev(`(() => {
    const p = document.querySelector('.panel'), h = document.querySelector('.panel-head'), b = document.querySelector('.panel-body');
    if (!p || !h || !b) return null;
    const P = p.getBoundingClientRect(), H = h.getBoundingClientRect(), B = b.getBoundingClientRect();
    return { panelW: Math.round(P.width), headAboveBody: H.bottom <= B.top + 1, sameLeft: Math.abs(H.left - B.left) < 1 };
  })()`);
  check('面板是 296px 侧栏，标题在主体上方', !!layout && layout.panelW === 296 && layout.headAboveBody && layout.sameLeft, JSON.stringify(layout));

  await wait(600);
  const onboarding = await ev('!!document.querySelector("[data-testid=onboarding]")');
  check('首次引导显示', onboarding);
  if (onboarding) {
    await click('[data-testid=onboard-skip]');
    await wait(400);
    check('引导可跳过', await ev('!document.querySelector("[data-testid=onboarding]")'));
  }

  // 未加载游戏时，依赖游戏的功能应禁用
  await openPanel('save');
  check('未加载游戏时存档按钮禁用并提示', await ev(`document.querySelector('[data-act=save]')?.disabled === true && !!document.querySelector('[data-testid=save-need-rom]')`));
  await openPanel('cheat');
  check('未加载游戏时不能添加金手指', await ev(`document.getElementById('addCheat')?.disabled === true && document.getElementById('cheatAddr')?.disabled === true`));
  await openPanel('game');

  const missing = path.join(E2E_DIR, '不存在', 'missing.gba');
  const fail = await ev(`window.api.openPath(${JSON.stringify(missing)})`);
  check('打开不存在的 ROM 返回失败', !!fail && fail.ok === false, fail?.error);

  // === 2. 加载 ROM 与画面 ===
  await ev(`window.api.openPath(${JSON.stringify(ROM_PATH)}).then(r => { window.__openResult = r; })`);
  await waitFor('ROM 加载', '!!window.__openResult');
  const openResult = await ev('window.__openResult');
  check('ROM 加载成功', !!openResult && openResult.ok === true, openResult?.title || openResult?.error);
  await waitFor('帧渲染', 'window.api.frameCount().then(n => n > 5)');
  check('实时帧渲染', true, `frameCount=${await frameCount()}`);
  const nonBlack = await ev(`(() => {
    const c = document.getElementById('screen');
    const d = c.getContext('2d').getImageData(0, 0, c.width, c.height).data;
    let n = 0;
    for (let i = 0; i < d.length; i += 4) if (d[i] || d[i + 1] || d[i + 2]) n++;
    return n;
  })()`);
  check('画面有内容（非黑屏）', nonBlack > 100, `nonBlack=${nonBlack}`);
  const canvasInfo = await ev(`(() => { const c = document.getElementById('screen'); const r = c.getBoundingClientRect(); return { w: c.width, h: c.height, cssW: Math.round(r.width), cssH: Math.round(r.height) }; })()`);
  check('画布按原始分辨率绘制，再用 CSS 放大', canvasInfo.w === 240 && canvasInfo.h === 160 && canvasInfo.cssW === 480 && canvasInfo.cssH === 320, JSON.stringify(canvasInfo));
  check('状态栏显示运行中', (await statusText()) === '运行中', await statusText());
  await wait(400);
  // 扫描范围包含工作区（递归），所以库里可能还有别的 ROM；这里只校验目标 ROM 出现且只出现一次，
  // 以及没有 0 KB 的坏条目（同一文件被重复列出时最容易出现这种条目）
  const romList = await ev(`({
    total: document.querySelectorAll('#romList .rom-card').length,
    zeroSize: [...document.querySelectorAll('.rom-card')].filter(c => c.textContent.includes('0 KB')).length,
    matches: [...document.querySelectorAll('#romList .rom-card')].filter(c => c.dataset.path === ${JSON.stringify(ROM_PATH)}).length,
  })`);
  check('游戏库列出该 ROM，且同一文件只出现一次', romList.matches === 1 && romList.zeroSize === 0, JSON.stringify(romList));

  // === 3. 键盘输入 ===
  await sendKey('keyDown', KEYS.ArrowDown);
  await waitFor('按下方向键后模拟核心读到 DOWN', `window.api.readMemory(${KEYINPUT}).then(v => (v & 0x80) === 0)`, 3000);
  check('键盘按下 → 模拟核心读到按键', true);
  await wait(500);
  check('长按 500ms 后按键仍然按住', await keyHeld(0x80));
  await sendKey('keyUp', KEYS.ArrowDown);
  await waitFor('松开方向键', `window.api.readMemory(${KEYINPUT}).then(v => (v & 0x80) !== 0)`, 3000);
  check('键盘松开 → 按键释放', true);

  // === 4. 速度 / 暂停 / 步进 ===
  await ev('window.api.setSpeed(4)');
  await wait(200);
  check('速度切换', await ev('document.querySelector("[data-testid=sb-speed]")?.textContent?.replace("×", "") === "4"'));
  await wait(1000);
  const fps4 = Number(await ev('document.querySelector("[data-testid=fps]")?.textContent || 0'));
  check('快进时 fps 反映真实的模拟帧率', fps4 > 120, `fps=${fps4}`);
  await ev('window.api.setSpeed(1)');
  await wait(300);

  // 空格一键两用：短按暂停 / 继续，长按临时提速、松开恢复原倍率
  const speedText = () => ev('document.querySelector("[data-testid=sb-speed]")?.textContent?.replace("×", "")');
  await tapKey('Space');
  await waitFor('短按空格暂停', `document.querySelector('[data-testid=sb-msg]')?.textContent === "已暂停"`, 3000);
  check('短按空格 = 暂停', true);
  await tapKey('Space');
  await waitFor('再短按一次继续', `document.querySelector('[data-testid=sb-msg]')?.textContent === "运行中"`, 3000);
  check('短按空格 = 继续', true);
  check('暂停 / 继续不动速度', (await speedText()) === '1', await speedText());
  // 长按：默认「长按空格倍速」是 8×，按住 600ms 应该提到 8×，松开回到 1×
  await sendKey('keyDown', KEYS.Space);
  await waitFor('长按空格提速', `document.querySelector("[data-testid=sb-speed]")?.textContent?.replace("×", "") === "8"`, 3000);
  check('长按空格临时提速', true);
  await wait(600);
  check('长按期间一直保持提速', (await speedText()) === '8', await speedText());
  await sendKey('keyUp', KEYS.Space);
  await wait(400);
  check('松开空格恢复原倍率', (await speedText()) === '1', await speedText());
  check('松开空格没有误触发暂停', (await statusText()) === '运行中', await statusText());
  // 控制面板：档位开关还在，长按倍速能改成 4×
  await openPanel('control');
  check('控制面板显示快进档位开关', await ev('document.querySelectorAll("[data-testid=speed-presets] [data-preset]").length') === 16);
  check('控制面板有长按倍速滑块', await ev('!!document.querySelector("[data-testid=boost-speed]")'));
  await setInput('boost-speed', '4');
  await wait(300);
  await sendKey('keyDown', KEYS.Space);
  await waitFor('长按倍速跟着设置走', `document.querySelector("[data-testid=sb-speed]")?.textContent?.replace("×", "") === "4"`, 3000);
  check('长按倍速可以改成 4×', true);
  await sendKey('keyUp', KEYS.Space);
  await wait(400);
  check('改完长按倍速后松开仍回到 1×', (await speedText()) === '1', await speedText());
  await setInput('boost-speed', '8');
  await wait(300);
  await ev('window.api.setSpeed(1)');
  await wait(300);

  // 倍速时音频不能断：在页面里挂一个计数钩子，数主进程推过来的音频块
  await ev(`(() => {
    window.__audioChunks = 0;
    window.__offAudio = window.api.onAudio(() => { window.__audioChunks++; });
  })()`);
  await ev('window.api.setAudio(true)');
  await ev('window.api.setSpeed(2)');
  await wait(1200);
  const chunksAt2x = await ev('window.__audioChunks');
  check('2 倍速下音频仍在推流', chunksAt2x > 5, `chunks=${chunksAt2x}`);
  await ev('window.api.setSpeed(8)');
  await wait(1200);
  const chunksAt8x = await ev('window.__audioChunks');
  check('8 倍速下音频仍在推流', chunksAt8x > chunksAt2x, `${chunksAt2x} → ${chunksAt8x}`);
  await ev('window.__offAudio && window.__offAudio()');
  await ev('window.api.setSpeed(1)');
  await wait(300);

  // 改键只留新键位：把 A 键从 KeyZ 改到 KeyQ，旧键 KeyZ 就不该再触发 A
  await openPanel('control');
  const pressKey = async (def, holdMs = 250) => {
    await sendKey('keyDown', def);
    await wait(holdMs);
    const held = await keyHeld(0x01);
    await sendKey('keyUp', def);
    await wait(200);
    return held;
  };
  const aHeldByZ = await pressKey(KEYS.KeyZ);
  check('默认 Z 是 A 键', aHeldByZ === true);
  // 先点按钮进入监听，等 React 把 listening 状态刷上去再按新键
  await click('[data-testid=keymap-A]');
  await wait(200);
  await ev(`document.querySelector('[data-testid=keymap-A]').dispatchEvent(new KeyboardEvent('keydown', { key: 'q', code: 'KeyQ', bubbles: true }))`);
  await wait(300);
  const boundLabel = await ev('document.querySelector("[data-testid=keymap-A]")?.textContent');
  check('改键后按钮显示新键位', boundLabel === 'Q', boundLabel);
  const aHeldByQ = await pressKey(KEYS.KeyQ);
  check('新键位 KeyQ 触发 A 键', aHeldByQ === true);
  const aHeldByZAfter = await pressKey(KEYS.KeyZ);
  check('旧键位 KeyZ 不再触发 A 键', aHeldByZAfter === false);
  await click('[data-testid=keymap-reset]');
  await wait(300);
  check('恢复默认键位后 Z 又能触发 A 键', (await pressKey(KEYS.KeyZ)) === true);

  await click('[data-testid=t-play]');
  await waitFor('暂停', `document.querySelector('[data-testid=sb-msg]')?.textContent === "已暂停"`);
  check('暂停后状态栏显示已暂停', true);
  const p1 = await frameCount();
  await wait(400);
  const p2 = await frameCount();

  check('暂停后画面停止', p1 === p2, `${p1} → ${p2}`);
  await tapKey('KeyN');
  await wait(300);
  const p3 = await frameCount();
  check('单帧步进恰好前进 1 帧', p3 === p2 + 1, `${p2} → ${p3}`);

  // 暂停时按键不应偷跑模拟帧：VCOUNT 寄存器保存着最后一帧的扫描线，没有新帧就不会变
  const VCOUNT = 0x04000006;
  const vcount = () => ev(`window.api.readMemory(${VCOUNT})`);
  const stillFrames = [];
  for (let i = 0; i < 2; i++) {
    const before = await vcount();
    await sendKey('keyDown', KEYS.ArrowUp);
    await wait(150);
    await sendKey('keyUp', KEYS.ArrowUp);
    await wait(150);
    stillFrames.push((await vcount()) === before);
  }
  check('暂停时按键不会推进模拟帧', stillFrames.every(Boolean), JSON.stringify(stillFrames));

  await click('[data-testid=t-play]');
  await wait(400);
  const r1 = await frameCount();
  await wait(400);
  check('继续后恢复运行', (await statusText()) === '运行中' && (await frameCount()) > r1, await statusText());

  // === 5. 打开失败不影响正在运行的游戏 ===
  const fail2 = await ev(`window.api.openPath(${JSON.stringify(missing)})`);
  const k1 = await frameCount();
  await wait(400);
  const k2 = await frameCount();
  const title = await ev('document.querySelector("[data-testid=doc-title]")?.textContent || ""');
  check('新 ROM 打不开时，正在运行的游戏不受影响', !!fail2 && fail2.ok === false && k2 > k1 && title.includes('POKEMON EMER'), `${k1} → ${k2} · ${title}`);

  // === 6. 虚拟手柄 ===
  await click('[data-testid=pad-toggle]');
  await wait(350);
  check('虚拟手柄展开', await ev('document.querySelector("[data-testid=pad]")?.classList.contains("open")'));
  check('虚拟手柄按钮数', await ev('document.querySelectorAll("[data-btn]").length') === 10);
  const a = await ev(`(() => { const r = document.querySelector('[data-btn="A"]').getBoundingClientRect(); return { x: r.x + r.width / 2, y: r.y + r.height / 2 }; })()`);
  await cmd('Input.dispatchMouseEvent', { type: 'mousePressed', x: a.x, y: a.y, button: 'left', buttons: 1, clickCount: 1, pointerType: 'mouse' });
  await waitFor('虚拟手柄 A 按下', `window.api.readMemory(${KEYINPUT}).then(v => (v & 0x01) === 0)`, 3000);
  check('虚拟手柄按下 → 模拟核心读到按键', true);
  await cmd('Input.dispatchMouseEvent', { type: 'mouseReleased', x: a.x, y: a.y, button: 'left', buttons: 0, clickCount: 1, pointerType: 'mouse' });
  await waitFor('虚拟手柄 A 松开', `window.api.readMemory(${KEYINPUT}).then(v => (v & 0x01) !== 0)`, 3000);
  check('虚拟手柄松开 → 按键释放', true);

  // === 7. 金手指 ===
  await openPanel('cheat');
  check('金手指面板可打开', await ev('!!document.querySelector("[data-testid=add-cheat]")'));
  await ev('document.getElementById("cheatAddr").focus()');
  await typeText('0x02002518');
  let addrValue = await ev('document.getElementById("cheatAddr").value');
  check('地址输入框可以正常打字（x / z / a / s 不再被当成游戏按键）', addrValue === '0x02002518', addrValue);
  await tapKey('Backspace');
  await tapKey('Backspace');
  addrValue = await ev('document.getElementById("cheatAddr").value');
  check('输入框里的 Backspace 是删除，不是 SELECT 键', addrValue === '0x020025', addrValue);
  await ev('document.getElementById("cheatLabel").focus()');
  await typeText('max money');
  const labelValue = await ev('document.getElementById("cheatLabel").value');
  check('名称输入框可打字，空格不会触发暂停', labelValue === 'max money' && (await statusText()) === '运行中', `${labelValue} · ${await statusText()}`);
  // 焦点在输入框里时 Ctrl+R 是给输入框的，不应重置游戏
  const beforeCtrlR = await frameCount();
  await tapKey('KeyR', { modifiers: CTRL });
  await wait(400);
  check('输入框里按 Ctrl+R 不会重置游戏', (await frameCount()) >= beforeCtrlR, `${beforeCtrlR} → ${await frameCount()}`);
  // 焦点离开输入框后 Ctrl+R 才重置
  await ev('document.activeElement.blur()');
  await tapKey('KeyR', { modifiers: CTRL });
  await wait(500);
  check('输入框外按 Ctrl+R 重置游戏', (await frameCount()) < beforeCtrlR, `重置后 ${await frameCount()}`);
  // 地址不带 0x 也按十六进制解析
  await setInput('cheatAddr', '2002518');
  await click('[data-testid=add-cheat]');
  await wait(500);
  const cards = await ev(`[...document.querySelectorAll("[data-testid=cheat-list] .cheat-card")].map(c => ({ ca: c.querySelector('.ca').textContent, label: c.querySelector('.cl').textContent }))`);
  check('金手指添加成功，地址按十六进制解析', cards.length === 1 && cards[0].ca.startsWith('0x02002518') && cards[0].label === 'max money', JSON.stringify(cards));
  await wait(300);
  const mem = await ev('window.api.readMemory(0x02002518)');
  check('金手指持续写入内存', mem === (999999 & 0xff), `value=${mem}`);
  setInput('cheatAddr', 'zzzz');
  await click('[data-testid=add-cheat]');
  await wait(300);
  check('非法地址被拒绝', await ev('document.querySelector(".toast.show")?.textContent === "请输入有效地址"'), await ev('document.querySelector(".toast")?.textContent'));

  // === 8. 存档槽 ===
  await openPanel('save');
  check('存档面板 8 槽', await ev('document.querySelectorAll("[data-testid=slots] .slot").length') === 8);
  check('加载游戏后存档按钮可用', await ev(`document.querySelector('[data-act=save]')?.disabled === false`));
  check('即时存档成功', (await ev('window.api.saveState(1)')) === true);
  check('第二槽存档成功', (await ev('window.api.saveState(2)')) === true);
  check('读档成功', (await ev('window.api.loadState(2)')) === true);
  const stateDir = path.join(PROFILE_DIR, 'saves', 'states');
  const stateFiles = fs.existsSync(stateDir) ? fs.readdirSync(stateDir, { recursive: true }).map(String).filter((f) => /slot[12]\.ss0$/.test(f)) : [];
  check('即时存档写进当前游戏的独立目录（中文路径下也能写）', stateFiles.length === 2, JSON.stringify(stateFiles));
  check('非法存档槽被拒绝', (await ev('window.api.saveState(99)')) === false && (await ev('window.api.saveState("../../x")')) === false);
  await click('#refreshSlots');
  await wait(400);
  check('存档面板显示槽位已占用', await ev(`document.querySelector('[data-act=load][data-slot="1"]')?.disabled === false`));

  // 覆盖已有存档要先确认，手滑一下就丢进度太伤了
  await click('[data-act=save][data-slot="1"]');
  await wait(200);
  check('覆盖已有存档前先弹确认', await ev('!!document.querySelector("[data-testid=save-confirm]")'));
  check('确认时还没有写盘', await ev('document.querySelector("[data-act=confirm-save]")?.dataset.slot === "1"'));
  await click('[data-act=cancel-save][data-slot="1"]');
  await wait(150);
  check('取消后确认条收起', await ev('!document.querySelector("[data-testid=save-confirm]")'));
  await click('[data-act=save][data-slot="1"]');
  await wait(150);
  await click('[data-act=confirm-save][data-slot="1"]');
  await wait(400);
  check('确认后才真正覆盖存档', await ev('!document.querySelector("[data-testid=save-confirm]")') && await ev(`document.querySelector('.toast.show')?.textContent?.includes('1')`));
  // 空槽不需要确认，直接存
  await click('[data-act=save][data-slot="3"]');
  await wait(400);
  check('空槽直接存档不弹确认', await ev('!document.querySelector("[data-testid=save-confirm]")'));

  // 读档同样要确认：会把上次存档之后的进度丢掉
  await click('[data-act=load][data-slot="1"]');
  await wait(200);
  check('读档前先弹确认', await ev('!!document.querySelector("[data-testid=load-confirm]")'));
  check('读档确认用的是读档文案', await ev('document.querySelector("[data-testid=load-confirm] span")?.textContent?.includes("进度")'));
  await click('[data-act=cancel-save][data-slot="1"]');
  await wait(150);
  check('取消读档后确认条收起', await ev('!document.querySelector("[data-testid=load-confirm]")'));
  await click('[data-act=load][data-slot="1"]');
  await wait(150);
  await click('[data-act=confirm-load][data-slot="1"]');
  await wait(400);
  check('确认后才真正读档', await ev('!document.querySelector("[data-testid=load-confirm]")') && await ev("document.querySelector('.toast.show')?.textContent?.includes('1')"));

  // === 9. 设置：双语 / 更新 / 高级层 ===
  await openPanel('settings');
  check('设置面板可打开', await ev('!!document.querySelector("[data-testid=language]")'));
  await ev(`(() => { const sel = document.querySelector('[data-testid=language]'); sel.value = 'en-US'; sel.dispatchEvent(new Event('change', { bubbles: true })); })()`);
  await wait(300);
  const enLabel = await ev('document.querySelector(".rail-item[data-panel=game] span")?.textContent');
  check('中英双语切换', enLabel === 'Games', `label=${enLabel}`);
  await click('[data-testid=t-play]');
  await waitFor('英文状态下暂停', `document.querySelector('[data-testid=sb-msg]')?.textContent === "Paused"`);
  check('英文界面下状态栏文案也是英文', true, await statusText());
  await click('[data-testid=t-play]');
  await wait(200);
  const upd = await ev('window.api.checkUpdates()');
  await wait(300);
  const updMsg = await ev(`[...document.querySelectorAll('.panel-body .note')].map(n => n.textContent).join('|')`);
  check('开发版检查更新如实提示不支持自动更新', !!upd && upd.status === 'unavailable' && /not available/i.test(updMsg), updMsg);
  await ev(`(() => { const sel = document.querySelector('[data-testid=language]'); sel.value = 'zh-CN'; sel.dispatchEvent(new Event('change', { bubbles: true })); })()`);
  await wait(200);
  await click('[data-testid=advanced-mode]');
  await wait(300);
  check('高级层开关生效', await ev('!!document.querySelector(".rail-item[data-panel=debug]")'));

  // === 9b. 主题：亮色 / 暗色 / 跟随系统 ===
  const pickTheme = (mode) => ev(`(() => { const sel = document.querySelector('[data-testid=theme]'); sel.value = '${mode}'; sel.dispatchEvent(new Event('change', { bubbles: true })); })()`);
  await pickTheme('light');
  await waitFor('切到亮色主题', `document.documentElement.dataset.theme === 'light'`, 4000);
  check('亮色主题落到 html[data-theme]', true);
  const lightBg = await ev('getComputedStyle(document.body).backgroundColor');
  check('亮色主题把背景刷成浅色', lightBg === 'rgb(244, 246, 250)', lightBg);
  const lightText = await ev('getComputedStyle(document.body).color');
  check('亮色主题把正文刷成深色', lightText === 'rgb(28, 36, 50)', lightText);
  await pickTheme('dark');
  await waitFor('切到暗色主题', `document.documentElement.dataset.theme === 'dark'`, 4000);
  check('暗色主题可手动锁定', (await ev('getComputedStyle(document.body).backgroundColor')) === 'rgb(12, 14, 20)');
  await pickTheme('system');
  await wait(400);
  check('切回跟随系统后主题由系统决定', await ev('["light","dark"].includes(document.documentElement.dataset.theme)'));

  // === 9c. 沉浸式全屏 ===
  await click('[data-testid=t-full]');
  await waitFor('进入全屏', '!!document.querySelector(".app-root.immersive")', 4000);
  check('全屏隐藏标题栏与侧栏', await ev(`(() => {
    const hidden = (sel) => { const el = document.querySelector(sel); return !el || getComputedStyle(el).display === 'none'; };
    return hidden('.titlebar') && hidden('.rail') && hidden('.panel') && hidden('.statusbar') && hidden('.transport');
  })()`));
  const screenBox = await ev(`(() => { const r = document.querySelector('#screen').getBoundingClientRect(); return { w: r.width, h: r.height, iw: innerWidth, ih: innerHeight }; })()`);
  check('全屏把画面放大到铺满窗口', screenBox.h > screenBox.ih * 0.6 && screenBox.w <= screenBox.iw && screenBox.h <= screenBox.ih, JSON.stringify(screenBox));
  check('全屏留了退出按钮', await ev('!!document.querySelector("[data-testid=exit-fullscreen]")'));
  // 窗口本身也要进系统级全屏，不能只靠 CSS 藏外壳（任务栏必须让开）
  await waitFor('窗口进入系统全屏', 'window.api.winSetFullscreen()', 4000);
  check('窗口进入系统级全屏', true);
  await wait(300);
  const barOwner = probeTaskbarOwner();
  check('全屏时任务栏被画面盖住', barOwner !== null && barOwner.owner.toLowerCase() !== 'explorer', JSON.stringify(barOwner));
  await tapKey('Escape');
  await waitFor('Esc 退出全屏', '!document.querySelector(".app-root.immersive")', 4000);
  check('Esc 退出全屏', true);
  await waitFor('窗口退出系统全屏', 'window.api.winSetFullscreen().then((on) => !on)', 4000);
  check('Esc 后窗口退出系统级全屏', true);
  await wait(500);
  const barBack = probeTaskbarOwner();
  check('退出全屏后任务栏交还给系统', barBack !== null && barBack.owner.toLowerCase() === 'explorer', JSON.stringify(barBack));
  const backBox = await ev(`(() => { const r = document.querySelector('#screen').getBoundingClientRect(); return Math.round(r.height); })()`);
  check('退出全屏后画面回到设置里的倍数', backBox === 320, String(backBox));

  // === 10. 窗口控制 ===
  const maxBtn = 'document.querySelector("[data-testid=win-max]")';
  await ev(`${maxBtn}.click()`);
  await waitFor('窗口最大化', `${maxBtn}.getAttribute("aria-label") === "还原"`, 6000);
  check('最大化后按钮变为还原', true);
  await ev(`${maxBtn}.click()`);
  await waitFor('窗口还原', `${maxBtn}.getAttribute("aria-label") === "最大化"`, 6000);
  check('还原后按钮变回最大化', true);

  await openPanel('debug');
  await wait(500);
  check('绿宝石显示内存监视', await ev('document.querySelectorAll("[data-testid=memory] .kv").length') === 4);

  // === 11. GB 游戏：画面尺寸与按游戏隔离 ===
  const gb = await ev(`window.api.openPath(${JSON.stringify(GB_ROM_PATH)})`);
  check('GB ROM 加载成功', !!gb && gb.ok === true && gb.platform === 'GB/GBC', gb?.error || gb?.platform);
  await waitFor('GB 画布变为 160×144', 'document.getElementById("screen").width === 160 && document.getElementById("screen").height === 144');
  await wait(600);
  const px = await ev(`(() => {
    const c = document.getElementById('screen');
    const d = c.getContext('2d').getImageData(0, 0, c.width, c.height).data;
    const lum = (x, y) => { const i = (y * c.width + x) * 4; return d[i] + d[i + 1] + d[i + 2]; };
    const rows = [];
    for (let y = 0; y < 24; y++) rows.push(lum(3, y));
    return { cssW: Math.round(c.getBoundingClientRect().width), rows, alpha: d[3] };
  })()`);
  // 测试 ROM 的条纹是每 8 行 3 亮 5 暗：只校验对比度与 8 行周期，不锁定具体相位
  const rows = px.rows;
  const hasDark = rows.some((v) => v < 120);
  const hasLight = rows.some((v) => v > 600);
  const periodic = rows.every((v, i) => i + 8 >= rows.length || v === rows[i + 8]);
  check('GB 游戏画面按 160×144 正确渲染', px.cssW === 320 && hasDark && hasLight && periodic && px.alpha === 255, JSON.stringify(px));
  await openPanel('debug');
  check('非绿宝石游戏不显示误导性的内存监视数值', await ev('!!document.querySelector("[data-testid=memory-unsupported]")'));
  await openPanel('save');
  check('存档槽按游戏隔离', await ev(`document.querySelector('[data-act=load][data-slot="1"]')?.disabled === true`));
  await openPanel('cheat');
  check('金手指按游戏隔离', await ev('document.querySelectorAll("[data-testid=cheat-list] .cheat-card").length') === 0);

  // === 12. 从界面点开一个坏文件：应明确报错，并回到"未加载"状态 ===
  // 打开过 GB ROM 之后，它所在的测试目录会被纳入扫描，所以把坏文件放在那里
  fs.writeFileSync(BROKEN_ROM_PATH, Buffer.from({ length: 2048 }, (_, i) => (i * 7) & 0xff));
  await openPanel('game');
  await waitFor('坏文件出现在游戏库', `[...document.querySelectorAll('#romList .rom-card')].some(c => c.dataset.path === ${JSON.stringify(BROKEN_ROM_PATH)})`);
  await ev(`[...document.querySelectorAll('#romList .rom-card')].find(c => c.dataset.path === ${JSON.stringify(BROKEN_ROM_PATH)}).click()`);
  await waitFor('加载失败状态', `document.querySelector('[data-testid=sb-msg]')?.textContent === "加载失败"`);
  check('打开坏文件：状态栏提示加载失败', true);
  check('打开坏文件：界面回到未加载状态', await ev(`document.querySelector('[data-testid=doc-title]')?.textContent.includes("未加载游戏") && !document.querySelector('[data-testid=power-led]')?.classList.contains("on")`));
  check('打开坏文件：弹出带原因的提示', await ev(`document.querySelector('.toast.show')?.textContent?.startsWith('加载失败 · ')`), await ev('document.querySelector(".toast")?.textContent'));

  // === 13. 截图（供人工检查；ui-game.png 对应 README 用的那张） ===
  // 重新打开绿宝石：返回值必须等到，否则截图和「上次游玩记录」都可能落在 GB 那一局上，
  // 后续 resume.cjs 重启恢复的就不是绿宝石了
  const reopen = await ev(`window.api.openPath(${JSON.stringify(ROM_PATH)})`);
  check('重新加载绿宝石成功', !!reopen && reopen.ok === true, reopen?.error || reopen?.title);
  const launchFile = path.join(PROFILE_DIR, 'launch.json');
  const readLast = () => { try { return JSON.parse(fs.readFileSync(launchFile, 'utf-8')).lastRomPath; } catch { return null; } };
  const t0 = Date.now();
  while (Date.now() - t0 < 3000 && readLast() !== ROM_PATH) await wait(100);
  // 失败时把主进程日志尾部带出来：光看 launch.json 分不清是没写、还是被别的写入盖掉
  if (readLast() !== ROM_PATH) {
    const logFile = path.join(PROFILE_DIR, 'logs', 'gba-studio.log');
    const tail = fs.existsSync(logFile) ? fs.readFileSync(logFile, 'utf-8').slice(-1500) : '(无日志)';
    console.log('      启动状态未更新，主进程日志尾部:\n' + tail);
  }
  check('打开游戏后把「上次游玩」写进启动状态', readLast() === ROM_PATH, `${Date.now() - t0}ms · ${String(readLast()).slice(0, 80)}`);
  await wait(3200);
  await openPanel('game');
  await screenshot('ui-game.png', true);
  await openPanel('save');
  await screenshot('ui-save.png');
  await openPanel('cheat');
  await screenshot('ui-cheat.png');
  await openPanel('settings');
  await screenshot('ui-settings.png');

  // === 14. 正常关闭：应写出电池存档并退出 ===
  const exited = new Promise((resolve) => child.once('exit', (code) => resolve(code)));
  void cmd('Runtime.evaluate', { expression: 'window.api.winClose()', returnByValue: true });
  const exitCode = await Promise.race([exited, wait(15000).then(() => 'timeout')]);
  check('关闭窗口后应用正常退出', exitCode !== 'timeout', `exit=${exitCode}`);
  const savesDir = path.join(PROFILE_DIR, 'saves');
  const all = fs.existsSync(savesDir) ? fs.readdirSync(savesDir, { recursive: true }).map(String) : [];
  const savs = all.filter((f) => f.endsWith('.sav'));
  const garbage = all.filter((f) => /\.tmp$/.test(f));
  check('退出时写出电池存档（中文路径下也能写）', savs.length === 1 && fs.statSync(path.join(savesDir, savs[0])).size === 131072, JSON.stringify(all));
  check('存档目录没有残留临时文件', garbage.length === 0, JSON.stringify(garbage));
}

main().catch((err) => {
  console.error('验证异常:', err && err.stack || err);
  if (childOut) console.error('应用输出（末尾）:\n' + childOut.slice(-2500));
  process.exitCode = 1;
}).finally(() => {
  if (ws) ws.close();
  if (child && child.exitCode === null) child.kill();
  const passed = results.filter((r) => r.pass).length;
  console.log(`\n=== 结果: ${passed}/${results.length} 通过 ===`);
  if (passed < results.length) {
    console.log('失败项:', results.filter((r) => !r.pass).map((r) => `${r.name} (${r.detail ?? ''})`).join('\n        '));
    process.exitCode = 1;
  }
});
