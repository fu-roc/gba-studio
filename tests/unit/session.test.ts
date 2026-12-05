import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';

// EmulatorSession 依赖 electron（经 paths.ts），单测里换成假的
vi.mock('electron', () => ({
  app: { getPath: () => path.join(os.tmpdir(), 'gba-studio-session-userdata'), isPackaged: false },
}));

import { EmulatorSession } from '../../src/main/EmulatorSession';
import { ConfigService } from '../../src/main/ConfigService';

const delay = (ms: number) => new Promise((r) => setTimeout(r, ms));

describe('EmulatorSession 并发', () => {
  let tmpDir: string;
  let config: ConfigService;
  let session: EmulatorSession;

  const fakePaths = {
    settingsFile: '', launchFile: '', cheatsFile: '',
    writeViaStaging: async (finalPath: string, write: (p: string) => Promise<boolean>): Promise<boolean> => {
      const staged = finalPath + '.staged';
      const ok = await write(staged);
      if (!ok) return false;
      await fs.rename(staged, finalPath);
      return true;
    },
  } as any;

  beforeEach(async () => {
    tmpDir = await fs.mkdtemp(path.join(os.tmpdir(), 'gba-studio-session-'));
    fakePaths.settingsFile = path.join(tmpDir, 'settings.json');
    fakePaths.launchFile = path.join(tmpDir, 'launch.json');
    fakePaths.cheatsFile = path.join(tmpDir, 'cheats.json');
    config = new ConfigService(fakePaths);
    session = new EmulatorSession(fakePaths, config, { info: vi.fn(), warn: vi.fn(), error: vi.fn() } as any, () => {}, () => {});
    // 绕过需要真实模拟核心的加载流程，只测队列本身
    (session as any).emu = { close: async () => {} };
    (session as any).romPath = path.join(tmpDir, 'a.gba');
    (session as any).gameCode = 'BPEE';
    (session as any).cheatReady = true;
  });

  afterEach(async () => { await fs.rm(tmpDir, { recursive: true, force: true }); });

  it('并发添加金手指不丢规则（读-改-写串行）', async () => {
    const added = await Promise.all(Array.from({ length: 10 }, (_, i) =>
      session.addCheat({ label: 'r' + i, address: 0x02000000 + i, width: 8, value: i, enabled: true } as any)));
    expect(added.length).toBe(10);
    const persisted = await config.loadCheats();
    expect(persisted.length).toBe(10);
    expect(new Set(added.map((c) => c.id)).size).toBe(10);
  });

  it('电池存档并发写盘按提交顺序落地，旧数据不会覆盖新数据', async () => {
    const order: string[] = [];
    const emu = {
      console: { cartridge: { hasBattery: true } },
      client: {
        // 第一次写故意更慢：没有队列时它会后落地，把新存档覆盖掉
        saveBatteryFile: async (file: string) => {
          const n = order.length;
          order.push('start' + n);
          await delay(n === 0 ? 40 : 1);
          await fs.writeFile(file, 'save-' + n);
          return true;
        },
      },
    } as any;
    const savPath = path.join(tmpDir, 'a.sav');
    const flush = (session as any).flushBattery.bind(session);
    const [first, second] = await Promise.all([
      flush(emu, savPath, false),
      flush(emu, savPath, false),
    ]);
    expect(first).toBe(true);
    expect(second).toBe(true);
    expect(await fs.readFile(savPath, 'utf-8')).toBe('save-1');
  });

  it('updateCheat 拒绝非法数值，接受合法改动', async () => {
    const rule = await session.addCheat({ label: 'x', address: 0x02000000, width: 8, value: 1, enabled: true } as any);
    expect(await session.updateCheat(rule.id, { value: Number.NaN } as any)).toBeNull();
    const updated = await session.updateCheat(rule.id, { value: -1, label: 'y'.repeat(80) } as any);
    expect(updated?.value).toBe(0xFFFFFFFF);
    expect(updated?.label.length).toBe(40);
  });

  it('正在保存金手指时切换游戏，写入仍归原 ROM', async () => {
    const first = (session as any).romPath;
    const second = path.join(tmpDir, 'b.gba');
    const saveCheats = config.saveCheats.bind(config);
    let started!: () => void;
    let finish!: () => void;
    const saving = new Promise<void>((resolve) => { started = resolve; });
    const allowWrite = new Promise<void>((resolve) => { finish = resolve; });
    vi.spyOn(config, 'saveCheats').mockImplementationOnce(async (rules) => {
      started();
      await allowWrite;
      await saveCheats(rules);
    });
    const add = session.addCheat({ label: 'A', address: 0x02000000, width: 8, value: 1, enabled: true });
    await saving;
    await session.close(false, true, false);
    (session as any).emu = {};
    (session as any).romPath = second;
    (session as any).gameCode = 'BPEE';
    const loading = (session as any).loadCheats();
    finish();
    await Promise.all([add, loading]);
    expect(session.listCheats()).toEqual([]);
    expect(await config.loadCheats()).toMatchObject([{ label: 'A', romPath: first }]);
  });

  it('在途 tick 使用提交时的帧数记账', async () => {
    let started!: () => void;
    let finish!: () => void;
    const ticking = new Promise<void>((resolve) => { started = resolve; });
    const allowTick = new Promise<void>((resolve) => { finish = resolve; });
    const tick = vi.fn(async () => {
      started();
      await allowTick;
      return { buffer: Buffer.alloc(4), width: 1, height: 1, strideBytes: 4, frameIndex: 1 };
    });
    (session as any).emu = { controls: { tick } };
    (session as any).token = 1;
    (session as any).running = true;
    const running = (session as any).frameLoop(1);
    await ticking;
    session.setSpeed(8);
    const paused = session.pause();
    finish();
    await running;
    expect(tick).toHaveBeenCalledWith(1);
    expect(await paused).toBe(1);
  });
});
