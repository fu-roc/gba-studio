import { describe, it, expect, beforeEach, afterEach } from 'vitest';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import { LogService } from '../../src/main/LogService';
import { ConfigService } from '../../src/main/ConfigService';

const fakePaths = (dir: string) => ({
  logsDir: path.join(dir, 'logs'),
  logFile: path.join(dir, 'logs', 'gba-studio.log'),
  dataDir: dir,
  portable: false,
  settingsFile: path.join(dir, 'settings.json'),
  launchFile: path.join(dir, 'launch.json'),
  cheatsFile: path.join(dir, 'cheats.json'),
} as any);

describe('LogService', () => {
  let tmpDir: string;
  beforeEach(async () => { tmpDir = await fs.mkdtemp(path.join(os.tmpdir(), 'gba-log-')); });
  afterEach(async () => { await fs.rm(tmpDir, { recursive: true, force: true }); });

  it('异步落盘，flush 后可读回', async () => {
    const log = new LogService(fakePaths(tmpDir));
    log.init();
    log.info('hello');
    log.error('boom', new Error('detail'));
    await log.flush();
    const lines = await log.tail(10);
    // tail 返回最后 N 行；错误堆栈会占掉不少行，所以用较大的 N 检查内容
    const all = await log.tail(50);
    expect(all.some((l) => l.includes('hello'))).toBe(true);
    expect(all.some((l) => l.includes('boom') && l.includes('detail'))).toBe(true);
    expect(lines.length).toBe(10);
  });

  it('tail 只读文件尾部，不会因为文件很大而整份读入', async () => {
    const log = new LogService(fakePaths(tmpDir));
    log.init();
    for (let i = 0; i < 3000; i++) log.info(`line-${i}`);
    await log.flush();
    const lines = await log.tail(5);
    expect(lines.length).toBe(5);
    expect(lines[4]).toContain('line-2999');
  });

  it('超过上限后轮转，旧文件保留为 .1', async () => {
    const log = new LogService(fakePaths(tmpDir));
    log.init();
    const big = 'x'.repeat(4096);
    for (let i = 0; i < 600; i++) log.info(big); // 约 2.4MB，触发轮转
    await log.flush();
    await expect(fs.access(path.join(tmpDir, 'logs', 'gba-studio.log.1'))).resolves.toBeUndefined();
  });
});

describe('ConfigService 原子写', () => {
  let tmpDir: string;
  beforeEach(async () => { tmpDir = await fs.mkdtemp(path.join(os.tmpdir(), 'gba-cfg-')); });
  afterEach(async () => { await fs.rm(tmpDir, { recursive: true, force: true }); });

  it('写完后不残留临时文件', async () => {
    const config = new ConfigService(fakePaths(tmpDir));
    await config.saveLaunchState({ onboardingDone: true, lastRomPath: null, library: [] });
    const files = await fs.readdir(tmpDir);
    expect(files.filter((f) => f.endsWith('.tmp'))).toEqual([]);
    expect(files).toContain('launch.json');
  });

  it('已有内容时覆盖写仍然完整', async () => {
    const config = new ConfigService(fakePaths(tmpDir));
    await config.saveLaunchState({ onboardingDone: false, lastRomPath: null, library: [] });
    await config.saveLaunchState({ onboardingDone: true, lastRomPath: 'C:\\roms\\a.gba', library: [] });
    const state = await config.loadLaunchState();
    expect(state.onboardingDone).toBe(true);
    expect(state.lastRomPath).toBe(path.resolve('C:\\roms\\a.gba'));
  });
});
