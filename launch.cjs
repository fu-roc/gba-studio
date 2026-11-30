// 启动器：清除 ELECTRON_RUN_AS_NODE 后启动 Electron
const { spawn } = require('node:child_process');
const path = require('node:path');

const env = { ...process.env };
delete env.ELECTRON_RUN_AS_NODE;
delete env.NODE_OPTIONS;

const electron = path.join(__dirname, 'node_modules', 'electron', 'dist', 'electron.exe');
const child = spawn(electron, ['.'], { cwd: __dirname, env, stdio: 'inherit' });
child.on('exit', (code) => { process.exit(code ?? 0); });
