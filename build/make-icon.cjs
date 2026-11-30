/* 从 SVG 生成多尺寸 PNG 与 Windows ICO */
const sharp = require('sharp');
const fs = require('node:fs');
const path = require('node:path');

const buildDir = __dirname;
const svgPath = path.join(buildDir, 'icon.svg');
const svg = fs.readFileSync(svgPath);

(async () => {
  // PNG 尺寸（应用图标 + tray）
  for (const size of [16, 32, 48, 64, 128, 256, 512]) {
    await sharp(svg).resize(size, size).png().toFile(path.join(buildDir, `icon-${size}.png`));
  }
  // 主图标
  await sharp(svg).resize(256, 256).png().toFile(path.join(buildDir, 'icon.png'));

  // Windows ICO：把多个尺寸的 PNG 打包成 ICO 容器
  const sizes = [16, 32, 48, 64, 128, 256];
  const images = [];
  for (const size of sizes) {
    const buf = await sharp(svg).resize(size, size).png().toBuffer();
    images.push({ size, buf });
  }
  const ico = buildIco(images);
  fs.writeFileSync(path.join(buildDir, 'icon.ico'), ico);
  console.log('图标生成完成: icon.png, icon.ico, icon-{16..512}.png');
})();

function buildIco(images) {
  const count = images.length;
  const header = Buffer.alloc(6);
  header.writeUInt16LE(0, 0);      // reserved
  header.writeUInt16LE(1, 2);      // type: icon
  header.writeUInt16LE(count, 4);  // count
  const dirSize = 16 * count;
  let offset = 6 + dirSize;
  const entries = [];
  const data = [];
  for (const img of images) {
    const e = Buffer.alloc(16);
    e.writeUInt8(img.size >= 256 ? 0 : img.size, 0);
    e.writeUInt8(img.size >= 256 ? 0 : img.size, 1);
    e.writeUInt8(0, 2);
    e.writeUInt8(0, 3);
    e.writeUInt16LE(1, 4);         // color planes
    e.writeUInt16LE(32, 6);        // bits per pixel
    e.writeUInt32LE(img.buf.length, 8);
    e.writeUInt32LE(offset, 12);
    entries.push(e);
    data.push(img.buf);
    offset += img.buf.length;
  }
  return Buffer.concat([header, ...entries, ...data]);
}
