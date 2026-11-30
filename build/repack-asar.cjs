/**
 * 手动重打包 app.asar（当 electron-builder 的 rcedit 因网络问题卡住时的降级方案）。
 * 复用 win-unpacked 里已有的 asar 内容，只替换 dist/ 和 package.json。
 */
const asar = require('@electron/asar');
const fs = require('node:fs');
const path = require('node:path');

const ROOT = path.resolve(__dirname, '..');
// 产物目录可通过参数覆盖（默认 release，与 package.json 的 build.directories.output 一致）
const OUT_DIR = path.resolve(ROOT, process.argv[2] || 'release');
const UNPACKED = path.join(OUT_DIR, 'win-unpacked', 'resources');
const asarPath = path.join(UNPACKED, 'app.asar');
const tmpApp = path.join(OUT_DIR, '_app_repack');
if (!fs.existsSync(asarPath)) {
  console.error(`找不到 ${asarPath}，请先运行 electron-builder 生成 win-unpacked`);
  process.exit(1);
}

function copyDir(src, dst) {
  fs.mkdirSync(dst, { recursive: true });
  for (const e of fs.readdirSync(src, { withFileTypes: true })) {
    const s = path.join(src, e.name);
    const d = path.join(dst, e.name);
    if (e.isDirectory()) copyDir(s, d);
    else fs.copyFileSync(s, d);
  }
}

(async () => {
  // 清空临时目录
  if (fs.existsSync(tmpApp)) fs.rmSync(tmpApp, { recursive: true, force: true });
  fs.mkdirSync(tmpApp, { recursive: true });

  // 从现有 asar 提取全部内容（保留 node_modules 结构）
  asar.extractAll(asarPath, tmpApp);
  // 把 asar.unpacked 里的原生文件也复制回 tmpApp（extractAll 不含它们）
  const oldUnpacked = asarPath + '.unpacked';
  if (fs.existsSync(oldUnpacked)) copyDir(oldUnpacked, tmpApp);

  // 用最新 dist 覆盖
  copyDir(path.join(ROOT, 'dist'), path.join(tmpApp, 'dist'));
  fs.copyFileSync(path.join(ROOT, 'package.json'), path.join(tmpApp, 'package.json'));

  // 清空旧的 asar.unpacked，让 createPackage 重新按 unpack 规则生成
  const unpackedDir = asarPath + '.unpacked';
  if (fs.existsSync(unpackedDir)) fs.rmSync(unpackedDir, { recursive: true, force: true });

  // unpack 用 matchBase 模式：匹配所有原生二进制文件名
  // 这样它们只存在于 asar.unpacked，asar 内仅保留占位，Electron 才能正确加载
  const newAsar = asarPath + '.new';
  if (fs.existsSync(newAsar)) fs.unlinkSync(newAsar);
  await asar.createPackageWithOptions(tmpApp, newAsar, {
    unpack: '*.{node,dll}',
  });
  // 用副本覆盖原文件，避免 rename 目标被占用
  fs.copyFileSync(newAsar, asarPath);
  fs.unlinkSync(newAsar);
  console.log('app.asar 重打包完成');
  fs.rmSync(tmpApp, { recursive: true, force: true });
})().catch((e) => { console.error('重打包失败:', e); process.exit(1); });
