import { describe, it, expect, beforeEach, afterEach } from 'vitest';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import { ConfigService } from '../../src/main/ConfigService';
import { DEFAULT_SETTINGS } from '../../src/shared/types';

describe('ConfigService 并发写', () => {
  let tmpDir: string;
  let config: ConfigService;

  const fakePaths = { settingsFile: '', launchFile: '', cheatsFile: '' } as any;

  beforeEach(async () => {
    tmpDir = await fs.mkdtemp(path.join(os.tmpdir(), 'gba-studio-race-'));
    fakePaths.settingsFile = path.join(tmpDir, 'settings.json');
    fakePaths.launchFile = path.join(tmpDir, 'launch.json');
    fakePaths.cheatsFile = path.join(tmpDir, 'cheats.json');
    config = new ConfigService(fakePaths);
  });

  afterEach(async () => { await fs.rm(tmpDir, { recursive: true, force: true }); });

  it('同一文件并发写入时最终内容完整，且不残留临时文件', async () => {
    const writes = Array.from({ length: 25 }, (_, i) =>
      config.saveSettings({ ...DEFAULT_SETTINGS, volume: i / 24, zoom: (i % 4) + 1 }));
    await Promise.all(writes);
    const loaded = await config.loadSettings();
    expect(loaded.volume).toBeGreaterThanOrEqual(0);
    expect(loaded.volume).toBeLessThanOrEqual(1);
    const files = await fs.readdir(tmpDir);
    expect(files.filter((f) => f.endsWith('.tmp'))).toEqual([]);
    // 落盘内容必须是合法 JSON（半截写入会解析失败并回退到默认值）
    const raw = await fs.readFile(fakePaths.settingsFile, 'utf-8');
    expect(() => JSON.parse(raw)).not.toThrow();
  });

  it('并发 markPlayed / setFavorite 不丢库条目', async () => {
    await Promise.all([
      config.markPlayed('C:\\roms\\a.gba', 'A'),
      config.markPlayed('C:\\roms\\b.gba', 'B'),
      config.markPlayed('C:\\roms\\c.gba', 'C'),
      config.setFavorite('C:\\roms\\d.gba', true),
    ]);
    const state = await config.loadLaunchState();
    // 读-改-写如果没有串行化，后写的那次会覆盖掉先写的条目
    expect(state.library.length).toBe(4);
    expect(state.library.find((r) => r.path.endsWith('d.gba'))?.favorite).toBe(true);
  });
});
