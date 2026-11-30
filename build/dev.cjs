/**
 * 开发模式：先起 Vite dev server，再让 Electron 连它加载界面。
 * 改渲染层代码即时热更新；主进程改动仍需重新 npm run build:main。
 * 只用到已有的 vite / electron 依赖，不额外装包。
 */
const { spawn } = require('node:child_process');
const path = require('node:path');

const ROOT = path.resolve(__dirname, '..');
const PORT = Number(process.env.GBA_DEV_PORT || 5173);
const URL = `http://localhost:${PORT}`;

const env = { ...process.env };
delete env.ELECTRON_RUN_AS_NODE;
delete env.NODE_OPTIONS;
env.GBA_DEV_SERVER = URL;

const viteBin = path.join(ROOT, 'node_modules', 'vite', 'bin', 'vite.js');
const electronBin = path.join(ROOT, 'node_modules', 'electron', 'dist', 'electron.exe');

const vite = spawn(process.execPath, [viteBin, '--port', String(PORT), '--strictPort'], {
  cwd: ROOT, env, stdio: ['ignore', 'pipe', 'inherit'],
});

let started = false;
const startElectron = () => {
  if (started) return;
  started = true;
  const child = spawn(electronBin, ['.'], { cwd: ROOT, env, stdio: 'inherit' });
  child.on('exit', (code) => { vite.kill(); process.exit(code ?? 0); });
};

vite.stdout.on('data', (buf) => {
  const text = buf.toString();
  process.stdout.write(text);
  if (!started && text.includes('ready in')) startElectron();
});
vite.on('exit', (code) => {
  if (!started) { console.error('Vite 启动失败，退出码 ' + code); process.exit(code ?? 1); }
});
setTimeout(startElectron, 5000); // 兜底：没识别到 ready 日志也把窗口开起来
