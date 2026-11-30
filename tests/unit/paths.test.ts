import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';

// 模拟 electron 的 app
const mockUserData = path.join('C:', 'mock', 'userData');
const mockExe = path.join('C:', 'mock', 'app', 'electron.exe');
vi.mock('electron', () => ({
  app: {
    getPath: (name: string) => name === 'exe' ? mockExe : mockUserData,
    isPackaged: false,
  },
}));

import { PathService, isValidSlot, isAsciiPath, normalizeRomPath } from '../../src/main/paths';

describe('PathService', () => {
  let service: PathService;
  let tmpDir: string;

  beforeEach(async () => {
    tmpDir = await fs.mkdtemp(path.join(os.tmpdir(), 'gba-studio-paths-'));
    service = new PathService({ stagingRoot: tmpDir });
  });

  afterEach(async () => { await fs.rm(tmpDir, { recursive: true, force: true }); });

  it('安装模式使用用户数据目录', () => {
    expect(service.portable).toBe(false);
    expect(service.dataDir).toBe(mockUserData);
  });

  it('即时存档按游戏分目录，路径是纯 ASCII', () => {
    const file = service.stateFile('game-a', 3);
    expect(file).toMatch(/slot3\.ss0$/);
    expect(file).toContain('states');
    expect(file).toContain('game-a');
    expect(service.stateFile('game-a', 1)).not.toBe(service.stateFile('game-b', 1));
  });

  it('电池存档路径对中文 ROM 路径生成 ASCII 文件名', () => {
    const chineseRom = 'C:\\游戏\\口袋妖怪 - 绿宝石.gba';
    const sav = service.batterySavePath(chineseRom, '');
    expect(sav).toMatch(/^[A-Za-z]:/); // 绝对路径
    expect(sav).toMatch(/\.sav$/);
    // 文件名部分不含中文
    const base = path.basename(sav);
    expect(base).toMatch(/^[\x20-\x7E]+$/); // 纯 ASCII
  });

  it('不同 ROM 生成不同存档名（避免冲突）', () => {
    const a = service.batterySavePath('C:\\roms\\a.gba', '');
    const b = service.batterySavePath('C:\\roms\\b.gba', '');
    expect(a).not.toBe(b);
    expect(service.gameKey('C:\\roms\\a.gba')).not.toBe(service.gameKey('C:\\roms\\b.gba'));
  });

  it('相同 ROM 生成稳定存档名', () => {
    const a = service.batterySavePath('C:\\roms\\same.gba', '');
    const b = service.batterySavePath('C:\\roms\\same.gba', '');
    expect(a).toBe(b);
    expect(service.gameKey('C:\\roms\\same.gba')).toBe(service.gameKey('C:\\roms\\same.gba'));
  });

  it('提供所有子目录路径', () => {
    expect(service.savesDir).toContain('saves');
    expect(service.logsDir).toContain('logs');
    expect(service.settingsFile).toMatch(/settings\.json$/);
    expect(service.launchFile).toMatch(/launch\.json$/);
    expect(service.cheatsFile).toMatch(/cheats\.json$/);
    expect(service.logFile).toMatch(/gba-studio\.log$/);
  });
});

describe('路径工具', () => {
  it('ROM 路径的不同写法规范成同一个键', () => {
    expect(normalizeRomPath('/roms/./a.gba')).toBe(normalizeRomPath('/roms/a.gba'));
    expect(normalizeRomPath('/roms/x/../a.gba')).toBe(normalizeRomPath('/roms/a.gba'));
    expect(normalizeRomPath('/roms/a.gba')).not.toBe(normalizeRomPath('/roms/b.gba'));
  });

  it('isAsciiPath', () => {
    expect(isAsciiPath('C:\\Users\\tom\\AppData')).toBe(true);
    expect(isAsciiPath('C:\\Users\\小明\\AppData')).toBe(false);
    expect(isAsciiPath('D:\\游戏\\GBA Studio\\data')).toBe(false);
  });

  it('存档槽只接受 1–8 的整数', () => {
    for (const ok of [1, 8, 4]) expect(isValidSlot(ok)).toBe(true);
    for (const bad of [0, 9, -1, 1.5, '3', NaN, null, undefined]) expect(isValidSlot(bad)).toBe(false);
  });
});

describe('writeViaStaging', () => {
  let tmpDir: string;
  let service: PathService;

  beforeEach(async () => {
    tmpDir = await fs.mkdtemp(path.join(os.tmpdir(), 'gba-studio-stage-'));
    service = new PathService({ stagingRoot: path.join(tmpDir, 'staging') });
  });
  afterEach(async () => { await fs.rm(tmpDir, { recursive: true, force: true }); });

  /** 模拟 shim：往给定路径写一个文件并返回成功 */
  const fakeShimWrite = (content: string) => async (staged: string): Promise<boolean> => {
    await fs.writeFile(staged, content);
    return true;
  };

  it('先写中转文件再移动到最终位置，中转文件不残留', async () => {
    const final = path.join(tmpDir, 'data', 'saves', 'slot1.ss0');
    expect(await service.writeViaStaging(final, fakeShimWrite('state'))).toBe(true);
    expect(await fs.readFile(final, 'utf-8')).toBe('state');
    expect(await fs.readdir(service.stagingDir)).toEqual([]);
  });

  it('目标目录含中文、且尚不存在时也能写进去', async () => {
    const final = path.join(tmpDir, '中文 数据目录', '存档', 'slot1.ss0');
    expect(await service.writeViaStaging(final, fakeShimWrite('中文路径'))).toBe(true);
    expect(await fs.readFile(final, 'utf-8')).toBe('中文路径');
  });

  it('覆盖已有文件', async () => {
    const final = path.join(tmpDir, 'slot1.ss0');
    await service.writeViaStaging(final, fakeShimWrite('old'));
    expect(await service.writeViaStaging(final, fakeShimWrite('new'))).toBe(true);
    expect(await fs.readFile(final, 'utf-8')).toBe('new');
  });

  it('写入方报告失败时不改动目标文件', async () => {
    const final = path.join(tmpDir, 'slot1.ss0');
    await fs.writeFile(final, 'keep');
    expect(await service.writeViaStaging(final, async () => false)).toBe(false);
    expect(await fs.readFile(final, 'utf-8')).toBe('keep');
    expect(await service.writeViaStaging(final, async () => { throw new Error('boom'); })).toBe(false);
    expect(await fs.readFile(final, 'utf-8')).toBe('keep');
  });

  it('写入方说成功但没生成文件时视为失败', async () => {
    const final = path.join(tmpDir, 'slot1.ss0');
    expect(await service.writeViaStaging(final, async () => true)).toBe(false);
    await expect(fs.access(final)).rejects.toBeDefined();
  });
});
