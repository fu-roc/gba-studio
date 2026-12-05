const assert = require('node:assert/strict');
const { once } = require('node:events');
const { spawn } = require('node:child_process');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const { setTimeout: wait } = require('node:timers/promises');
const WebSocket = require('ws');
const { buildGbStripesRom } = require('../fixtures/gb-stripes.cjs');

const root = path.resolve(__dirname, '../..');
const exe = process.argv[2] ? path.resolve(process.argv[2]) : path.join(root, 'release/win-unpacked/GBA Studio.exe');
const port = 9248;

async function waitFor(check, label) {
  for (let i = 0; i < 60; i++) {
    const value = await check();
    if (value) return value;
    await wait(250);
  }
  throw new Error(`等待超时：${label}`);
}

async function main() {
  await fs.access(exe);
  const temp = await fs.mkdtemp(path.join(os.tmpdir(), 'gba-studio-packaged-'));
  const profile = path.join(temp, '用户数据');
  const rom = path.join(temp, 'stripes.gb');
  await fs.writeFile(rom, buildGbStripesRom());
  const env = { ...process.env };
  delete env.ELECTRON_RUN_AS_NODE;
  delete env.NODE_OPTIONS;
  const child = spawn(exe, [`--remote-debugging-port=${port}`, `--user-data-dir=${profile}`], { cwd: path.dirname(exe), env, stdio: 'ignore' });
  const exited = once(child, 'exit');
  let socket;
  try {
    const page = await waitFor(async () => {
      try {
        const url = `http://127.0.0.1:${port}/json`;
        const response = await fetch(url, { signal: AbortSignal.timeout(1000) });
        const targets = await response.json();
        return targets.find((target) => target.type === 'page' && target.url.includes('index.html'));
      } catch { return null; }
    }, '打包版 CDP');
    socket = new WebSocket(page.webSocketDebuggerUrl);
    await once(socket, 'open', { signal: AbortSignal.timeout(5000) });
    let nextId = 0;
    const pending = new Map();
    socket.on('message', (raw) => {
      const message = JSON.parse(raw);
      pending.get(message.id)?.(message);
    });
    const evaluate = (expression, userGesture = false) => new Promise((resolve, reject) => {
      const id = ++nextId;
      const timer = setTimeout(() => {
        pending.delete(id);
        reject(new Error(`页面脚本超时：${expression}`));
      }, 5000);
      pending.set(id, (message) => {
        clearTimeout(timer);
        pending.delete(id);
        const { result, error } = message;
        if (error || result?.exceptionDetails) reject(new Error(error?.message ?? result.exceptionDetails.text));
        else resolve(result?.result?.value);
      });
      socket.send(JSON.stringify({ id, method: 'Runtime.evaluate', params: {
        expression, awaitPromise: true, returnByValue: true, userGesture,
      } }));
    });
    await waitFor(() => evaluate('!!window.api && !!document.querySelector(".titlebar")'), '打包版界面');
    assert.equal(path.resolve((await evaluate('window.api.getDataDir()')).path), profile);
    const opened = await evaluate(`window.api.openPath(${JSON.stringify(rom)})`, true);
    assert.equal(opened?.ok, true, opened?.error);
    assert.equal(opened.platform, 'GB/GBC');
    const frames = await waitFor(async () => {
      const count = await evaluate('window.api.frameCount()');
      return count > 5 ? count : 0;
    }, '打包版出帧');
    await evaluate('window.api.winClose()').catch(() => {});
    const [exitCode] = await exited;
    assert.equal(exitCode, 0);
    console.log(`PASS  打包版加载并渲染自制 GB ROM（${frames} 帧），随后正常退出`);
  } finally {
    socket?.close();
    if (child.exitCode === null) child.kill();
    await exited.catch(() => {});
    if (path.dirname(path.resolve(temp)) === path.resolve(os.tmpdir())) {
      await fs.rm(temp, { recursive: true, force: true });
    }
  }
}

main().catch((err) => {
  console.error('打包版验证失败', err);
  process.exitCode = 1;
});
