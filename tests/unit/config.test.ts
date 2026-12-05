import { describe, it, expect, beforeEach, afterEach } from 'vitest';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import { ConfigService, sanitizeSettings, sanitizeLibrary, sanitizeThemeMode, renameWithRetry } from '../../src/main/ConfigService';
import { DEFAULT_SETTINGS } from '../../src/shared/types';

describe('ConfigService', () => {
  let tmpDir: string;
  let config: ConfigService;

  const fakePaths = {
    settingsFile: '',
    launchFile: '',
    cheatsFile: '',
  } as any;

  beforeEach(async () => {
    tmpDir = await fs.mkdtemp(path.join(os.tmpdir(), 'gba-studio-test-'));
    fakePaths.settingsFile = path.join(tmpDir, 'settings.json');
    fakePaths.launchFile = path.join(tmpDir, 'launch.json');
    fakePaths.cheatsFile = path.join(tmpDir, 'cheats.json');
    config = new ConfigService(fakePaths);
  });

  afterEach(async () => { await fs.rm(tmpDir, { recursive: true, force: true }); });

  it('无配置时返回默认设置', async () => {
    const settings = await config.loadSettings();
    expect(settings.language).toBe(DEFAULT_SETTINGS.language);
    expect(settings.speed).toBe(1);
    expect(settings.keyMap.KeyZ).toBe('A');
  });

  it('设置持久化后可重新读取', async () => {
    await config.saveSettings({ ...DEFAULT_SETTINGS, language: 'en-US', speed: 4, zoom: 3 });
    const loaded = await config.loadSettings();
    expect(loaded.language).toBe('en-US');
    expect(loaded.speed).toBe(4);
    expect(loaded.zoom).toBe(3);
  });

  it('新增字段与默认值合并（向后兼容）', async () => {
    await fs.writeFile(fakePaths.settingsFile, JSON.stringify({ language: 'en-US' }));
    const loaded = await config.loadSettings();
    expect(loaded.language).toBe('en-US');
    expect(loaded.volume).toBe(DEFAULT_SETTINGS.volume);
    expect(loaded.keyMap.KeyX).toBe('B');
  });

  it('损坏的配置文件回退到默认', async () => {
    await fs.writeFile(fakePaths.settingsFile, 'not json');
    expect(await config.loadSettings()).toEqual(DEFAULT_SETTINGS);
    await fs.writeFile(fakePaths.settingsFile, '[1, 2, 3]');
    expect(await config.loadSettings()).toEqual(DEFAULT_SETTINGS);
  });

  it('手改出界的设置值被收敛到合法范围', () => {
    const loaded = sanitizeSettings({ language: 'fr', volume: -1, speed: 2.6, zoom: 9, filter: 'nope', muted: 'yes', keyMap: null });
    expect(loaded.language).toBe('zh-CN');
    expect(loaded.volume).toBe(0);
    expect(loaded.speed).toBe(3);
    expect(loaded.zoom).toBe(4);
    expect(loaded.filter).toBe('pixelated');
    expect(loaded.muted).toBe(DEFAULT_SETTINGS.muted);
    expect(loaded.keyMap).toEqual(DEFAULT_SETTINGS.keyMap);
    // 键位是整体替换：只留配置里写明的键，默认键位不会偷偷混进来
    expect(sanitizeSettings({ keyMap: { KeyQ: 'L', KeyW: 7 } }).keyMap).toEqual({ KeyQ: 'L' });
    // 一个有效键都没有时回退到默认键位，否则游戏没法操作
    expect(sanitizeSettings({ keyMap: {} }).keyMap).toEqual(DEFAULT_SETTINGS.keyMap);
    expect(sanitizeSettings(undefined)).toEqual(DEFAULT_SETTINGS);
  });

  it('倍速档位取整、去重、升序，非法值全部剔除', () => {
    expect(sanitizeSettings({ speedPresets: [4, 2, 4, 0, 99, 2.4] }).speedPresets).toEqual([2, 4]);
    // 全非法 / 不是数组 → 回退默认档位
    expect(sanitizeSettings({ speedPresets: [] }).speedPresets).toEqual(DEFAULT_SETTINGS.speedPresets);
    expect(sanitizeSettings({ speedPresets: 'fast' }).speedPresets).toEqual(DEFAULT_SETTINGS.speedPresets);
    expect(sanitizeSettings(undefined).speedPresets).toEqual(DEFAULT_SETTINGS.speedPresets);
  });

  it('恢复被固定快捷键占用的旧绑定，同时保留其他自定义键', () => {
    const loaded = sanitizeSettings({ keyMap: { Space: 'A', KeyQ: 'B', F11: 'START' } });
    expect(loaded.keyMap).toEqual({ KeyZ: 'A', KeyQ: 'B', Enter: 'START' });
  });

  it('长按倍速取整并收敛到 1–16，非法值回退默认', () => {
    expect(DEFAULT_SETTINGS.boostSpeed).toBe(8);
    expect(sanitizeSettings({ boostSpeed: 4.4 }).boostSpeed).toBe(4);
    expect(sanitizeSettings({ boostSpeed: 99 }).boostSpeed).toBe(16);
    expect(sanitizeSettings({ boostSpeed: 0 }).boostSpeed).toBe(1);
    expect(sanitizeSettings({ boostSpeed: 'fast' }).boostSpeed).toBe(DEFAULT_SETTINGS.boostSpeed);
    expect(sanitizeSettings(undefined).boostSpeed).toBe(DEFAULT_SETTINGS.boostSpeed);
  });

  it('主题模式只认三个值，其余回落到跟随系统', () => {
    expect(sanitizeThemeMode('light')).toBe('light');
    expect(sanitizeThemeMode('dark')).toBe('dark');
    expect(sanitizeThemeMode('system')).toBe('system');
    expect(sanitizeThemeMode('sepia')).toBe('system');
    expect(sanitizeThemeMode(undefined)).toBe('system');
    // 默认必须是跟随系统：用户没选过主题时，界面应当跟 Windows 的深浅色一致
    expect(DEFAULT_SETTINGS.theme).toBe('system');
    expect(sanitizeSettings({ theme: 'dark' }).theme).toBe('dark');
    expect(sanitizeSettings({ theme: 1 }).theme).toBe('system');
  });

  it('markPlayed 记录最近游玩并去重', async () => {
    await config.markPlayed('C:\\roms\\a.gba', 'Game A');
    await config.markPlayed('C:\\roms\\a.gba', 'Game A');
    await config.markPlayed('C:\\roms\\b.gba', 'Game B');
    const state = await config.loadLaunchState();
    expect(state.library.length).toBe(2);
    expect(state.lastRomPath).toBe('C:\\roms\\b.gba');
    expect(state.onboardingDone).toBe(true);
  });

  it('同一路径的不同写法算同一个 ROM，收藏能对应上', async () => {
    await config.markPlayed('C:/roms/a.gba', 'a.gba');
    const state = await config.loadLaunchState();
    expect(state.library.length).toBe(1);
    expect(state.lastRomPath).toBe(path.resolve('C:\\roms\\a.gba'));
    await config.setFavorite('C:\\roms\\..\\roms\\a.gba', true);
    const after = await config.loadLaunchState();
    expect(after.library.length).toBe(1);
    expect(after.library[0].favorite).toBe(true);
  });

  it('读取时合并旧数据里重复的库条目', () => {
    const merged = sanitizeLibrary([
      { path: 'C:/roms/a.gba', name: 'POKEMON EMER', lastPlayed: 10, seenAt: 10, favorite: true },
      { path: 'C:\\roms\\a.gba', name: 'a.gba', lastPlayed: 20, seenAt: 5, favorite: false },
      { path: 'C:\\roms\\b.gba', name: 'b.gba', lastPlayed: 30, seenAt: 30, favorite: false },
      { path: 42 }, null, { name: '没有路径' },
    ]);
    expect(merged.length).toBe(2);
    expect(merged[0]).toEqual({ path: path.resolve('C:\\roms\\a.gba'), name: 'a.gba', lastPlayed: 20, seenAt: 5, favorite: true });
    expect(sanitizeLibrary('nope')).toEqual([]);
  });

  it('setFavorite 可收藏尚未在库中的 ROM', async () => {
    await config.setFavorite('C:\\roms\\c.gba', true);
    const state = await config.loadLaunchState();
    const entry = state.library.find((r) => r.path === 'C:\\roms\\c.gba');
    expect(entry?.favorite).toBe(true);
  });

  it('金手指规则持久化，并保留所属游戏', async () => {
    await config.saveCheats([{ id: 1, label: '测试', address: 0x02002518, width: 32, value: 999, enabled: true, gameCode: 'BPEE' }]);
    const cheats = await config.loadCheats();
    expect(cheats.length).toBe(1);
    expect(cheats[0].label).toBe('测试');
    expect(cheats[0].value).toBe(999);
    expect(cheats[0].gameCode).toBe('BPEE');
  });

  it('损坏的金手指条目被忽略', async () => {
    await fs.writeFile(fakePaths.cheatsFile, JSON.stringify([
      null, { id: 'x' }, { id: 2, label: 'ok', address: 0x02000000, width: 8, value: 1, enabled: false },
      { id: 3, label: 'bad width', address: 0x02000000, width: 12, value: 1, enabled: false },
      { id: 4, label: 'no value', address: 0x02000000, width: 8, enabled: false },
    ]));
    const cheats = await config.loadCheats();
    expect(cheats.map((c) => c.id)).toEqual([2]);
    await fs.writeFile(fakePaths.cheatsFile, '{not json');
    expect(await config.loadCheats()).toEqual([]);
  });
});

describe('renameWithRetry', () => {
  const err = (code: string): Error => Object.assign(new Error(code), { code });

  it('目标被瞬时占用时重试到成功', async () => {
    let calls = 0;
    const rename = async (): Promise<void> => {
      calls += 1;
      if (calls < 3) throw err('EPERM');
    };
    await renameWithRetry('a.tmp', 'a.json', rename, [0, 0, 0]);
    expect(calls).toBe(3);
  });

  it('重试用完仍失败则抛出，由调用方记录', async () => {
    const rename = async (): Promise<void> => { throw err('EBUSY'); };
    await expect(renameWithRetry('a.tmp', 'a.json', rename, [0, 0])).rejects.toThrow('EBUSY');
  });

  it('非瞬时错误不重试', async () => {
    let calls = 0;
    const rename = async (): Promise<void> => { calls += 1; throw err('ENOSPC'); };
    await expect(renameWithRetry('a.tmp', 'a.json', rename, [0, 0, 0])).rejects.toThrow('ENOSPC');
    expect(calls).toBe(1);
  });
});
