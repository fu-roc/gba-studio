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

module.exports = { buildGbStripesRom };
