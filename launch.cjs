// 启动器：清除 ELECTRON_RUN_AS_NODE 后启动 Electron
const { spawn } = require('node:child_process');

const env = { ...process.env };
delete env.ELECTRON_RUN_AS_NODE;
delete env.NODE_OPTIONS;

const electron = require('electron');
const child = spawn(electron, ['.'], { cwd: __dirname, env, stdio: 'inherit' });
child.on('exit', (code) => { process.exit(code ?? 0); });
