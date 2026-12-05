import { createRequire } from 'node:module';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ConfigService } from '../../src/main/ConfigService';
import { EmulatorSession } from '../../src/main/EmulatorSession';
import { LogService } from '../../src/main/LogService';
import { PathService } from '../../src/main/paths';
import { portableGbaState } from '../../src/main/PortableState';

const { buildGbStripesRom } = createRequire(import.meta.url)('../fixtures/gb-stripes.cjs') as {
  buildGbStripesRom(): Buffer;
};
describe('真实核心的存档与 ROM 隔离', () => {
  const settings = { speed: 1, muted: true };
  let tmpDir: string;
  let romA: string;
  let romB: string;
  let config: ConfigService;
  let session: EmulatorSession;
  let createSession: () => EmulatorSession;

  beforeEach(async () => {
    tmpDir = await fs.mkdtemp(path.join(os.tmpdir(), 'gba-studio-native-'));
    romA = path.join(tmpDir, 'a.gb');
    romB = path.join(tmpDir, 'b.gb');
    const rom = buildGbStripesRom();
    await Promise.all([fs.writeFile(romA, rom), fs.writeFile(romB, rom)]);
    const paths = new PathService(path.join(tmpDir, '用户数据'));
    paths.ensureDirs();
    config = new ConfigService(paths);
    const logger = new LogService(paths);
    createSession = () => new EmulatorSession(paths, config, logger, () => {}, () => {});
    session = createSession();
  });

  afterEach(async () => {
    await session.close();
    await fs.rm(tmpDir, { recursive: true, force: true });
  });

  it('仅在本地进度未变化时安装同步电池存档，并保留原档', async () => {
    const romPath = path.join(tmpDir, 'sync.gba');
    const rom = Buffer.alloc(32768);
    rom.writeUInt32LE(0xea00002e, 0);
    rom[0xb2] = 0x96;
    [0xe59f0010, 0xe5d01000, 0xe2811001, 0xe5c01000, 0xeafffffe, 0, 0x0e000000]
      .forEach((instruction, index) => rom.writeUInt32LE(instruction, 0xc0 + index * 4));
    rom.write('SRAM_V113', 0x100, 'ascii');
    await fs.writeFile(romPath, rom);
    await fs.writeFile(path.join(tmpDir, 'sync.sav'), Buffer.alloc(32768, 0xff));

    const { savPath } = await session.open(romPath, settings);
    await session.pause();
    await session.stepFrame();
    const before = (await session.snapshotBatteryForSync()).bytes;
    expect(before?.length).toBe(32768);
    if (!before) throw new Error('Fixture did not produce an SRAM save');
    const incoming = Buffer.from(before);
    incoming[0] ^= 0x80;
    const stale = Buffer.from(before);
    stale[0] ^= 0x01;
    session.resume();
    expect(await session.installSyncedBattery(romPath, incoming, stale)).toBe(false);
    expect(session.isRunning).toBe(true);
    await session.pause();
    expect(await fs.readFile(savPath)).toEqual(before);
    expect(await session.installSyncedBattery(romPath, incoming, before)).toBe(true);
    expect(await fs.readFile(savPath)).toEqual(incoming);
    const backup = (await fs.readdir(path.dirname(savPath))).find(name => name.endsWith('.bak'))!;
    expect(await fs.readFile(path.join(path.dirname(savPath), backup))).toEqual(before);
  }, 20000);

  it('在同一 ROM 的指定槽安装原生即时档并恢复内存', async () => {
    const romPath = path.join(tmpDir, 'state-sync.gba');
    const rom = Buffer.alloc(32768);
    rom.writeUInt32LE(0xea00002e, 0);
    rom[0xb2] = 0x96;
    rom.writeUInt32LE(0xeafffffe, 0xc0);
    await fs.writeFile(romPath, rom);
    await session.open(romPath, settings);
    await session.pause();
    await session.stepFrame();
    const markerAddress = 0x02000000;
    await session.writeMemory(markerAddress, 0x3c);
    expect(await session.saveState(2)).toBe(true);
    const original = (await session.stateForSync(2)).bytes;
    if (!original) throw new Error('Fixture slot is empty');
    const raw = portableGbaState(original);
    if (!raw) throw new Error('Fixture snapshot is incompatible');
    expect(raw.readUInt32LE(0)).toBe(0x0100000b);
    await session.writeMemory(markerAddress, 0x5a);
    expect(await session.saveState(8)).toBe(true);
    const previous = (await session.stateForSync(8)).bytes;
    expect(await session.installSyncedState(romPath, 8, raw, null)).toBe(false);
    expect(await session.installSyncedState(romPath, 8, raw, previous)).toBe(true);
    expect((await session.stateForSync(2)).bytes).toEqual(original);
    expect(await session.loadState(8)).toBe(true);
    expect(await session.readMemory(markerAddress)).toBe(0x3c);
  }, 20000);

  it('首次导入创建空槽，坏文件或取消覆盖时保留已有存档', async () => {
    await session.open(romA, settings);
    await session.pause();
    await session.stepFrame();
    expect(await session.saveState(1)).toBe(true);
    const first = session.getStateFile(1)!;
    await session.stepFrame();
    expect(await session.saveState(2)).toBe(true);
    const second = session.getStateFile(2)!;

    await session.open(romB, settings);
    const frame = await session.pause();
    const destination = session.getStateFile(1)!;
    const confirm = vi.fn<() => Promise<boolean>>().mockResolvedValue(false);
    expect(await session.importState(1, async () => first, confirm)).toBe(true);
    expect(confirm).not.toHaveBeenCalled();
    expect(await fs.readFile(destination)).toEqual(await fs.readFile(first));

    const invalid = path.join(tmpDir, 'invalid.ss0');
    await fs.writeFile(invalid, 'invalid');
    expect(await session.importState(1, async () => invalid, confirm)).toBe(false);
    expect(confirm).not.toHaveBeenCalled();
    expect(await session.importState(1, async () => second, confirm)).toBeNull();
    expect(confirm).toHaveBeenCalledOnce();
    expect(await fs.readFile(destination)).toEqual(await fs.readFile(first));

    confirm.mockResolvedValue(true);
    expect(await session.importState(1, async () => second, confirm)).toBe(true);
    expect(await fs.readFile(destination)).toEqual(await fs.readFile(second));
    expect(session.currentFrameCount).toBe(frame);
    expect(await session.loadState(1)).toBe(true);
  }, 20000);

  it('同代码 ROM 隔离旧规则，重启后恢复对应规则', async () => {
    const first = await session.open(romA, settings);
    await config.saveCheats([{
      id: 1, gameCode: first.gameCode, label: 'Legacy', address: 0xC000, width: 8, value: 7, enabled: true,
    }]);
    await session.open(romA, settings);
    expect(session.listCheats()).toMatchObject([{ label: 'Legacy', romPath: romA, enabled: false }]);
    const second = await session.open(romB, settings);
    expect(second.gameCode).toBe(first.gameCode);
    expect(session.listCheats()).toEqual([]);
    await session.addCheat({ label: 'B', address: 0xC000, width: 8, value: 9, enabled: false });

    await session.close();
    session = createSession();
    const launch = await config.loadLaunchState();
    expect(launch.lastRomPath).toBe(romB);
    await session.open(launch.lastRomPath!, settings);
    expect(session.listCheats()).toMatchObject([{ label: 'B', romPath: romB }]);
  }, 20000);

  it('快速存档按 ROM 隔离，并保留手动存档槽', async () => {
    const address = 0xc234;
    await session.open(romA, settings);
    await session.pause();
    expect(await session.hasQuickState()).toBe(false);
    expect(await session.writeMemory(address, 7)).toBe(true);
    expect(await session.saveState(1)).toBe(true);
    expect(await session.writeMemory(address, 11)).toBe(true);
    expect(await session.saveQuickState(romA)).toBe(true);
    expect(await session.hasQuickState()).toBe(true);
    expect(await session.writeMemory(address, 13)).toBe(true);
    expect(await session.saveQuickState(romA)).toBe(true);

    await session.open(romB, settings);
    expect(await session.hasQuickState()).toBe(false);
    expect(await session.loadQuickState(romA)).toBe(false);
    expect(await session.saveQuickState(romA)).toBe(false);

    await session.close();
    session = createSession();
    await session.open(romA, settings);
    await session.pause();
    expect(await session.hasQuickState()).toBe(true);
    expect(await session.loadQuickState(romA)).toBe(true);
    expect(await session.readMemory(address)).toBe(13);
    expect(await session.loadState(1)).toBe(true);
    expect(await session.readMemory(address)).toBe(7);
  }, 20000);
});
