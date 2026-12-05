import path from 'node:path';
import { constants as fsConstants } from 'node:fs';
import fs from 'node:fs/promises';
import type { MgbaInstance, VideoPacket, AudioChunk, MediaSink } from 'node-mgba' with { "resolution-mode": "import" };
import type {
  RomInfo, FramePacket, AudioPacket, MemoryReads, MemoryPacket,
  CheatInput, CheatPatch, CheatRule, CheatWidth, SlotInfo,
} from '../shared/types.js';
import { isValidSlot, normalizeRomPath, SLOT_COUNT } from './paths.js';
import { FrameClock } from './frameClock.js';
import { cheatWrite } from './cheatCodec.js';
import { portableGbaState } from './PortableState.js';
import type { PathService } from './paths.js';
import type { ConfigService } from './ConfigService.js';
import type { LogService } from './LogService.js';

/**
 * 电池存档定时写盘间隔。中途崩溃或被强杀时最多丢这么久的游戏内存档，
 * 暂停、失焦、关窗时还会额外补一次（见 flushBatteryNow）。
 */
const BATTERY_FLUSH_MS = 10_000;
/** 金手指重写间隔：太频繁会挤占帧循环的 IPC 带宽 */
const CHEAT_INTERVAL_MS = 100;
/**
 * 有内存监视地址配置的游戏：绿宝石各区域版本（BPE*）以及以其为基础的修改版（实测有 BPPE）。
 * 其它游戏里这些地址没有对应含义，不显示以免误导。
 */
const WATCH_GAMES = /^BP[PE][A-Z]$/;

/** 绿宝石的内存监视地址（高级层功能） */
const WATCH_ADDRESSES: Record<keyof MemoryReads, number> = {
  playerX: 0x020370B8,
  playerY: 0x020370BA,
  mapId: 0x020322E4,
  battleStatus: 0x02023FBE,
};

const SESSION_REPLACED = '会话已被新的打开请求取代';

type Sender = (channel: string, payload: unknown) => void;
type PlaybackListener = (msg: string) => void;

const exists = (p: string): Promise<boolean> => fs.access(p).then(() => true, () => false);
const clampSpeed = (value: number): number => Math.max(1, Math.min(16, Math.round(Number(value) || 1)));
const emptyReads = (): MemoryReads => ({ playerX: null, playerY: null, mapId: null, battleStatus: null });

/**
 * 模拟器会话：封装所有仿真状态，每次 openRom 生成唯一 token，
 * 避免并发打开互相干扰。所有异步操作携带 token 校验。
 */
export class EmulatorSession {
  private emu: MgbaInstance | null = null;
  private loopTimer: ReturnType<typeof setTimeout> | null = null;
  private cheatTimer: ReturnType<typeof setInterval> | null = null;
  private memoryTimer: ReturnType<typeof setInterval> | null = null;
  private batteryTimer: ReturnType<typeof setInterval> | null = null;
  private heldButtons = new Set<string>();
  private buttonBits: Record<string, number> = {};
  private cheats = new Map<number, CheatRule>();
  private nextCheatId = 1;
  private running = false;
  private speed = 1;
  /** 长按空格的临时倍速；0 表示当前没在加速。存下来是为了松开空格时精确恢复原速度 */
  private tempSpeed = 0;
  private audioEnabled = true;
  private frameCounter = 0;
  /** 当前会话编号：每次 open / close 递增，旧的异步操作据此判定自己已失效 */
  private token = 0;
  /** 正在等待 tick 返回的帧循环属于哪个会话，0 表示没有在途的 tick */
  private loopToken = 0;
  /**
   * 在途 tick 的队列尾：暂停 / 单帧步进前先等它落地，否则它会多推一帧出来。
   * 帧循环和单帧步进都串在这条链上，保证「同一时刻只有一个 tick 在模拟核心里跑」，
   * 一次步进就只会推进一帧。
   */
  private tickChain: Promise<unknown> = Promise.resolve();
  /** 帧时钟：累加式排帧，避免 setTimeout 抖动累积成帧率漂移 */
  private clock = new FrameClock();
  /** 金手指写入是否还在进行：上一轮没写完就不再叠加新一轮 */
  private cheatBusy = false;
  private romPath: string | null = null;
  private gameKey = '';
  private gameCode = '';
  private savPath: string | null = null;
  /** 打开 / 关闭串行化：并发 open 会互相推进 token，导致界面状态错乱 */
  private openChain: Promise<unknown> = Promise.resolve();
  /** 电池存档写盘串行化：定时器 / 暂停 / 失焦 / 退出可能同时触发，并发写会让旧数据后落地 */
  private batteryChain: Promise<boolean> = Promise.resolve(true);
  /** 金手指持久化串行化：读-改-写并发会丢掉别的游戏的规则 */
  private cheatChain: Promise<unknown> = Promise.resolve();
  private cheatReady = false;
  private stateWriteChain: Promise<unknown> = Promise.resolve();

  constructor(
    private paths: PathService,
    private config: ConfigService,
    private log: LogService,
    private send: Sender,
    private onPlaybackError: PlaybackListener,
  ) {}

  get isRunning(): boolean { return this.running; }
  get currentRomPath(): string | null { return this.romPath; }
  get currentFrameCount(): number { return this.frameCounter; }

  async stateForSync(slot: number): Promise<{ romPath: string; bytes: Buffer | null }> {
    const romPath = this.romPath;
    const target = this.getStateFile(slot);
    if (!romPath || !target || this.emu?.console.platform.toUpperCase() !== 'GBA') {
      throw new Error('Open a GBA game and select a valid slot');
    }
    await this.stateWriteChain;
    const bytes = await this.readSyncState(target);
    return { romPath, bytes };
  }

  private readSyncState(target: string): Promise<Buffer | null> {
    return fs.readFile(target).catch((error: NodeJS.ErrnoException) => {
      if (error.code === 'ENOENT') return null;
      throw error;
    });
  }

  installSyncedState(romPath: string, slot: number, bytes: Buffer, expected: Buffer | null): Promise<boolean> {
    return this.withStateWrite(async () => {
      if (this.romPath !== romPath) return false;
      const target = this.getStateFile(slot);
      if (!target) return false;
      const current = await this.readSyncState(target);
      if (current ? !expected?.equals(current) : expected !== null) return false;
      if (current && portableGbaState(current)?.equals(bytes)) return true;
      return this.paths.writeViaStaging(target, async staged => {
        await fs.writeFile(staged, bytes);
        const { Mgba } = await import('node-mgba');
        const probe = await Mgba.load(romPath);
        try { if (!await probe.states.loadFromFile(staged)) return false; }
        finally { await probe.close(); }
        if (this.romPath !== romPath) return false;
        if (current) await fs.copyFile(target, `${target}.sync-${Date.now()}.bak`, fsConstants.COPYFILE_EXCL);
        return true;
      });
    });
  }

  async snapshotBatteryForSync(): Promise<{ romPath: string; bytes: Buffer | null }> {
    const { emu, romPath, savPath } = this;
    if (!emu || !romPath || !savPath || emu.console.platform.toUpperCase() !== 'GBA') {
      throw new Error('Open a GBA game to sync');
    }
    if (!await this.flushBattery(emu, savPath, true) || this.emu !== emu) throw new Error('Battery snapshot failed');
    const bytes = await fs.readFile(savPath).catch((error: NodeJS.ErrnoException) => {
      if (error.code === 'ENOENT') return null;
      throw error;
    });
    return { romPath, bytes };
  }

  installSyncedBattery(romPath: string, bytes: Buffer, expected: Buffer | null): Promise<boolean> {
    const run = this.openChain.then(async () => {
      if (this.romPath && this.romPath !== romPath) return false;
      const { emu, running } = this;
      const savPath = this.paths.batterySavePath(romPath, '');
      try {
        if (emu) {
          await this.pause();
          if (!await this.flushBatteryNow()) return false;
        }
        await this.batteryChain;
        const current = await fs.readFile(savPath).catch((error: NodeJS.ErrnoException) => {
          if (error.code === 'ENOENT') return null;
          throw error;
        });
        if (current?.equals(bytes)) return true;
        if (current ? !expected?.equals(current) : expected !== null) return false;
        return await this.paths.writeViaStaging(savPath, async staged => {
          await fs.writeFile(staged, bytes);
          const { Mgba } = await import('node-mgba');
          const probe = await Mgba.load(romPath);
          try {
            if (!await probe.client.loadBatteryFile(staged)) return false;
          } finally { await probe.close(); }
          if (current) await fs.copyFile(savPath, `${savPath}.sync-${Date.now()}.bak`, fsConstants.COPYFILE_EXCL);
          // A focus or timer event can enqueue a flush while an earlier write is pending.
          let pending: Promise<boolean>;
          do {
            pending = this.batteryChain;
            await pending;
          } while (pending !== this.batteryChain);
          if (this.emu !== emu || this.running) return false;
          await this.close(true, true, false);
          return true;
        });
      } finally {
        if (emu && running && this.emu === emu) this.resume();
      }
    });
    this.openChain = run.catch(() => {});
    return run;
  }

  /**
   * 打开 ROM。调用被串行化：并发 open 会让两次 close 与 open 交错推进 token，
   * 出现「旧游戏关了却没发 emu-closed」这类状态错乱。排队之后仍然是最后一个生效。
   */
  open(romPath: string, settings: { speed: number; muted: boolean }): Promise<RomInfo> {
    const run = this.openChain
      .catch(() => { /* 前一次打开失败不影响这一次 */ })
      .then(() => this.openNow(romPath, settings));
    this.openChain = run.catch(() => { /* 失败已交给调用方处理 */ });
    return run;
  }

  /** 真正的加载流程，只由 open 的串行队列调用 */
  private async openNow(romPath: string, settings: { speed: number; muted: boolean }): Promise<RomInfo> {
    const target = normalizeRomPath(romPath);
    // 先确认新 ROM 可读，再去关当前的游戏
    await fs.access(target);
    await this.close(false, true);
    const myToken = ++this.token;
    const savPath = this.paths.batterySavePath(target, '');
    try {
      await this.adoptExternalBattery(target, savPath);
      const { Mgba, BUTTON_BITMASKS } = await import('node-mgba');
      this.buttonBits = BUTTON_BITMASKS as Record<string, number>;
      const loaded = await Mgba.load(target, { mediaSinks: [this.makeAudioSink(myToken)] });
      if (myToken !== this.token) {
        await loaded.close();
        throw new Error(SESSION_REPLACED);
      }
      this.emu = loaded;
      this.romPath = target;
      this.gameKey = this.paths.gameKey(target);
      this.gameCode = loaded.console.gameCode;
      this.savPath = savPath;
      await this.loadBattery(loaded, savPath);
      await this.loadCheats();
      if (myToken !== this.token) throw new Error(SESSION_REPLACED);
      await this.config.markPlayed(target, path.basename(target));
      if (myToken !== this.token) throw new Error(SESSION_REPLACED);

      this.speed = clampSpeed(settings.speed);
      this.tempSpeed = 0;
      this.audioEnabled = !settings.muted;
      this.frameCounter = 0;
      const info: RomInfo = {
        title: loaded.console.title,
        platform: loaded.console.platform,
        model: loaded.console.model,
        gameCode: this.gameCode,
        romSize: loaded.console.romSize,
        width: loaded.console.width,
        height: loaded.console.height,
        romPath: target,
        savPath,
      };
      this.running = true;
      this.startFrameLoop(myToken);
      if (WATCH_GAMES.test(this.gameCode)) this.startMemoryPolling(myToken);
      else this.send('memory', { gameCode: this.gameCode, reads: emptyReads(), supported: false, frameCounter: 0 } satisfies MemoryPacket);
      this.startCheatLoop(myToken);
      this.batteryTimer = setInterval(() => {
        const emu = this.emu;
        if (emu && myToken === this.token) void this.flushBattery(emu, this.savPath, true);
      }, BATTERY_FLUSH_MS);
      this.send('rom-opened', info);
      this.send('speed', { speed: this.speed });
      this.send('audio-state', { enabled: this.audioEnabled });
      this.log.info(`ROM opened: ${info.title} [${info.gameCode}] ${info.romSize} bytes`);
      return info;
    } catch (err) {
      // 当前会话已经关掉了：必须通知界面，否则界面还显示旧游戏在运行
      if (myToken === this.token) await this.close(true, true, false);
      throw err;
    }
  }

  /** 关闭当前会话并写出电池存档。mayEmit 控制是否发 emu-closed；invalidate 控制是否使 token 失效 */
  async close(mayEmit = true, invalidate = true, flush = true): Promise<void> {
    const myToken = this.token;
    const expectedToken = invalidate ? myToken + 1 : myToken;
    if (invalidate) this.token++;
    this.running = false;
    this.clearTimers();
    const emu = this.emu;
    const savPath = this.savPath;
    this.emu = null;
    this.romPath = null;
    this.gameKey = '';
    this.gameCode = '';
    this.savPath = null;
    this.heldButtons.clear();
    this.frameCounter = 0;
    this.cheats.clear();
    this.cheatReady = false;

    if (emu) {
      this.send('audio-reset', null);
      if (flush) await this.flushBattery(emu, savPath, false);
      try { await emu.close(); } catch (err) { this.log.warn(`emu.close failed: ${String(err)}`); }
    }
    // 等待期间若已有新的打开请求接管，就不再发关闭事件，避免界面状态来回跳
    if (mayEmit && this.token === expectedToken) this.send('emu-closed', null);
  }

  /**
   * 其它模拟器把电池存档放在 ROM 旁边；本应用统一存在数据目录。
   * 数据目录里还没有这个游戏的存档时，把 ROM 旁边的 .sav 复制过来（只复制，不覆盖）。
   */
  private async adoptExternalBattery(romPath: string, savPath: string): Promise<void> {
    const external = romPath.replace(/\.[^./\\]+$/, '.sav');
    if (external === romPath || await exists(savPath) || !(await exists(external))) return;
    try {
      await fs.mkdir(path.dirname(savPath), { recursive: true });
      await fs.copyFile(external, savPath, fsConstants.COPYFILE_EXCL);
      this.log.info(`Imported battery save from ${external}`);
      this.send('notice', { key: 'save.batteryImported' });
    } catch (err) {
      this.log.warn(`Battery import failed: ${String(err)}`);
    }
  }

  /** 电池存档和游戏对不上（大小不符、损坏）时，模拟核心会让整个 ROM 加载失败；改成挪开备份后照常开始 */
  private async loadBattery(emu: MgbaInstance, savPath: string): Promise<void> {
    if (!(await exists(savPath))) return;
    const loaded = await emu.client.loadBatteryFile(savPath).catch(() => false);
    if (loaded) return;
    const aside = `${savPath}.corrupt-${Date.now()}`;
    // 挪不开就不能继续：否则之后的写盘会把原始存档覆盖掉
    await fs.rename(savPath, aside);
    this.log.warn(`Battery save could not be loaded, moved to ${aside}`);
    this.send('notice', { key: 'save.batteryCorrupt' });
  }

  /**
   * 把模拟核心里的电池存档写到磁盘。notify 为 true 时失败会通知界面。
   * 所有调用排进同一条队列：定时器、暂停、失焦、退出可能在同一时刻触发，
   * 两次并发写会让较旧的一份后落地，等于回档。
   */
  private flushBattery(emu: MgbaInstance, savPath: string | null, notify: boolean): Promise<boolean> {
    const run = async (): Promise<boolean> => {
      if (!savPath || !emu.console.cartridge.hasBattery) return true;
      let ok = false;
      try {
        ok = await this.paths.writeViaStaging(savPath, (staged) => emu.client.saveBatteryFile(staged));
      } catch (err) {
        this.log.warn(`Battery flush failed: ${String(err)}`);
      }
      if (!ok) {
        this.log.warn(`Battery flush failed: ${savPath}`);
        if (notify) this.send('notice', { key: 'save.writeFail' });
      }
      return ok;
    };
    const next = this.batteryChain.catch(() => false).then(run);
    this.batteryChain = next.catch(() => false);
    return next;
  }

  private clearTimers(): void {
    if (this.loopTimer) { clearTimeout(this.loopTimer); this.loopTimer = null; }
    if (this.cheatTimer) { clearInterval(this.cheatTimer); this.cheatTimer = null; }
    if (this.memoryTimer) { clearInterval(this.memoryTimer); this.memoryTimer = null; }
    if (this.batteryTimer) { clearInterval(this.batteryTimer); this.batteryTimer = null; }
  }

  private makeAudioSink(token: number): MediaSink {
    return {
      name: 'gba-studio-audio',
      onAudioChunk: (chunk: AudioChunk): void => {
        // 倍速时照样把音频送出去：模拟核心一帧多跑几遍，音频块也跟着变多，
        // 早先这里按 speed > 1 直接丢弃，导致一调倍速就静音。
        if (token !== this.token || !this.running || !this.audioEnabled) return;
        const packet: AudioPacket = {
          buffer: toUint8(chunk.buffer),
          sampleRate: chunk.sampleRate || 131072,
          sampleFrames: chunk.sampleFrames,
          frameIndex: chunk.frameIndex,
          pts: chunk.pts,
        };
        this.send('audio', packet);
      },
    };
  }

  /**
   * 把一次 tick 排到串行链上并返回它的结果。
   * 帧循环与单帧步进共用这条链：模拟核心同一时刻只会收到一个 tick，
   * 暂停后按一次 N 键就严格只推进一帧，不会和残留的帧循环帧叠在一起。
   */
  private queueTick(run: () => Promise<VideoPacket>): Promise<VideoPacket> {
    const next = this.tickChain.catch(() => { /* 前一次 tick 失败不影响这一次 */ }).then(run);
    this.tickChain = next.catch(() => { /* 结果由调用方处理 */ });
    return next;
  }

  private toFramePacket(packet: VideoPacket): FramePacket {
    return {
      buffer: toUint8(packet.buffer),
      width: packet.width,
      height: packet.height,
      strideBytes: packet.strideBytes,
      frameIndex: packet.frameIndex,
      frameCounter: this.frameCounter,
    };
  }

  private async frameLoop(token: number): Promise<void> {
    if (!this.running || !this.emu || token !== this.token) return;
    // 上一轮 tick 还没返回：它返回后会自己续排，这里不能再起一条循环
    if (this.loopToken === token) return;
    this.loopToken = token;
    try {
      // 上一帧的 tick 还没返回（暂停 / 步进正在插队）时先排队，不和它并行跑
      await this.tickChain.catch(() => { /* 上一帧失败不影响这一帧 */ });
      if (!this.running || token !== this.token) return;
      const frames = this.speed;
      const packet = await this.queueTick(() => this.emu!.controls.tick(frames));
      if (token !== this.token) return;
      // 这一帧的 tick 已经跑完了，暂停也要把它连同帧数一起落地，
      // 否则帧数会比模拟核心慢一拍，紧接着的单帧步进就会被算成两帧
      this.frameCounter += frames;
      this.send('frame', this.toFramePacket(packet));
    } catch (err) {
      this.log.error('Frame loop error', err);
      if (token === this.token) {
        this.running = false;
        this.send('audio-reset', null);
        this.onPlaybackError(String(err instanceof Error ? err.message : err));
      }
      return;
    } finally {
      if (this.loopToken === token) this.loopToken = 0;
    }
    const delay = this.clock.advance(performance.now());
    if (this.running && token === this.token) {
      this.loopTimer = setTimeout(() => { this.loopTimer = null; void this.frameLoop(token); }, delay);
    }
  }

  private startFrameLoop(token: number): void {
    if (this.loopToken === token) return;
    if (this.loopTimer) clearTimeout(this.loopTimer);
    this.loopTimer = null;
    // 暂停后恢复、快进变速时重新对齐时钟，不补跑暂停期间欠下的帧
    this.clock.reset(performance.now());
    void this.frameLoop(token);
  }

  private async pollMemory(token: number): Promise<void> {
    const emu = this.emu;
    if (!this.running || !emu || token !== this.token) return;
    const reads = emptyReads();
    for (const [label, addr] of Object.entries(WATCH_ADDRESSES) as [keyof MemoryReads, number][]) {
      try { reads[label] = await emu.memory.read8(addr); } catch { reads[label] = null; }
    }
    if (token !== this.token) return;
    const packet: MemoryPacket = { gameCode: this.gameCode, reads, supported: true, frameCounter: this.frameCounter };
    this.send('memory', packet);
  }

  private startMemoryPolling(token: number): void {
    if (this.memoryTimer) clearInterval(this.memoryTimer);
    this.memoryTimer = setInterval(() => { void this.pollMemory(token); }, 250);
  }

  /** 一条规则的写入：模拟核心只暴露 write8，16/32 位按小端拆字节 */
  private async applyCheat(cheat: CheatRule): Promise<void> {
    const emu = this.emu;
    if (!emu) return;
    const write = cheatWrite(cheat);
    if (!write) return;
    for (let i = 0; i < write.bytes.length; i++) {
      await emu.memory.write8(write.address + i, write.bytes[i]);
    }
  }

  /**
   * 金手指循环。规则之间串行执行（模拟核心的写入接口本身就是串行的），
   * 但整轮加锁：上一轮没写完时跳过本轮，避免规则多时任务在后台越堆越多。
   */
  private startCheatLoop(token: number): void {
    if (this.cheatTimer) clearInterval(this.cheatTimer);
    this.cheatTimer = setInterval(() => {
      if (!this.emu || !this.running || token !== this.token || this.cheatBusy) return;
      const pending = [...this.cheats.values()].filter((c) => c.enabled);
      if (!pending.length) return;
      this.cheatBusy = true;
      void (async () => {
        try {
          for (const cheat of pending) {
            if (token !== this.token) return;
            await this.applyCheat(cheat).catch(() => { /* 单条失败忽略 */ });
          }
        } finally {
          this.cheatBusy = false;
        }
      })();
    }, CHEAT_INTERVAL_MS);
  }

  // ---------- 控制 ----------
  /**
   * 按键状态直接设进模拟核心（setKeyMask），不推进模拟帧。
   * controls.hold / release 会顺带执行一帧输入序列，暂停时按键就会偷跑帧。
   */
  private async applyHeldButtons(): Promise<void> {
    const emu = this.emu;
    if (!emu) return;
    let mask = 0;
    for (const button of this.heldButtons) mask |= this.buttonBits[button] ?? 0;
    try { await emu.client.setKeyMask(mask); } catch { /* 会话已关闭 */ }
  }

  async hold(buttons: string[]): Promise<void> {
    if (!this.emu) return;
    for (const b of buttons) this.heldButtons.add(b);
    await this.applyHeldButtons();
  }

  async release(buttons: string[]): Promise<void> {
    if (!this.emu) return;
    for (const b of buttons) this.heldButtons.delete(b);
    await this.applyHeldButtons();
  }

  async press(button: string, frames = 8): Promise<void> {
    if (!this.emu) return;
    try { await this.emu.controls.press(button, frames); } catch { /* 忽略 */ }
  }

  async togglePause(): Promise<boolean> {
    if (!this.emu) return false;
    if (!this.running) return this.resume();
    await this.pause();
    return false;
  }

  /** 继续：重新起帧循环 */
  resume(): boolean {
    if (!this.emu) return false;
    this.running = true;
    this.startFrameLoop(this.token);
    return true;
  }

  /**
   * 暂停。返回时在途的那一帧已经彻底落地（tick 返回、帧数与画面都已发出），
   * 否则界面显示「已暂停」后画面还会再动一帧，紧随其后的单帧步进也会被算成两帧。
   * 返回值是暂停那一刻的帧数：渲染层用它对齐界面上的帧数显示。
   */
  async pause(): Promise<number | null> {
    const emu = this.emu;
    if (!emu) return null;
    const { token, savPath } = this;
    if (!this.running && !this.loopToken) return this.frameCounter;
    this.running = false;
    this.send('audio-reset', null);
    if (this.loopTimer) { clearTimeout(this.loopTimer); this.loopTimer = null; }
    // tick 返回之后 frameLoop 还要同步地推进帧数并发出画面，等一个宏任务让它跑完
    await this.tickChain.catch(() => { /* 在途 tick 失败时暂停照常完成 */ });
    await new Promise<void>((resolve) => setImmediate(resolve));
    if (token !== this.token) return null;
    // 暂停通常意味着用户要离开：立刻把电池存档落盘，而不是等下一个定时点
    void this.flushBattery(emu, savPath, false);
    return this.frameCounter;
  }

  /** 外部（失焦 / 隐藏 / 退出前）主动落盘电池存档 */
  async flushBatteryNow(): Promise<boolean> {
    const emu = this.emu;
    if (!emu) return false;
    return this.flushBattery(emu, this.savPath, true);
  }

  setSpeed(value: number): number {
    this.speed = clampSpeed(value);
    // 用户自己定下的速度就是新的基准：正在长按空格加速时也一并清掉，
    // 免得松开空格把速度又拽回加速前的老值。
    this.tempSpeed = 0;
    this.send('speed', { speed: this.speed });
    return this.speed;
  }

  /**
   * 临时改速度，不落盘：长按空格提速、松开空格恢复原倍率都走这里。
   * 传 0 表示松开 —— 回到按下空格那一刻的速度；没按过空格就是空操作，
   * 这样松开一个没生效过的加速不会把用户刚调好的速度改掉。
   */
  setSpeedTemp(value: number): number {
    const target = Number(value);
    if (!(target > 0)) {
      if (this.tempSpeed) {
        this.speed = this.tempSpeed;
        this.tempSpeed = 0;
        this.send('speed', { speed: this.speed });
      }
      return this.speed;
    }
    if (!this.tempSpeed) this.tempSpeed = this.speed;
    this.speed = clampSpeed(target);
    this.send('speed', { speed: this.speed });
    return this.speed;
  }

  setAudio(enabled: boolean): boolean {
    this.audioEnabled = !!enabled;
    if (!this.audioEnabled) this.send('audio-reset', null);
    this.send('audio-state', { enabled: this.audioEnabled });
    return this.audioEnabled;
  }

  async stepFrame(): Promise<number | null> {
    const emu = this.emu;
    const myToken = this.token;
    if (!emu || this.running) return null;
    // 暂停瞬间可能还有一个 tick 在途，等它结束再步进，保证「按一次正好一帧」
    await this.tickChain.catch(() => { /* 在途 tick 失败不影响本次步进 */ });
    if (myToken !== this.token || this.running) return null;
    try {
      const packet = await this.queueTick(() => emu.controls.tick(1));
      if (myToken !== this.token) return null;
      this.frameCounter++;
      this.send('frame', this.toFramePacket(packet));
      return this.frameCounter;
    } catch { return null; }
  }

  async reset(): Promise<boolean> {
    const { emu, token } = this;
    if (!emu) return false;
    try {
      await emu.reset();
      if (token !== this.token) return false;
      this.send('audio-reset', null);
      this.frameCounter = 0;
      // 重置会清掉模拟核心里的按键状态，物理上还按着的键要重新生效
      await this.applyHeldButtons();
      return true;
    } catch { return false; }
  }

  async screenshot(): Promise<string | null> {
    if (!this.emu) return null;
    const png = await this.emu.screen.toPng({ scale: 2 });
    return png.toString('base64');
  }

  // ---------- 存档 ----------
  private withStateWrite<T>(task: () => Promise<T>): Promise<T> {
    const run = this.stateWriteChain.then(task);
    this.stateWriteChain = run.catch(() => {});
    return run;
  }

  saveState(slot: number): Promise<boolean> {
    return this.saveStateFile(this.getStateFile(slot));
  }

  saveQuickState(romPath: string): Promise<boolean> {
    return this.saveStateFile(this.getQuickStateFile(romPath));
  }

  async hasQuickState(): Promise<boolean> {
    const file = this.romPath && this.getQuickStateFile(this.romPath);
    if (!file) return false;
    const token = this.token;
    const info = await fs.stat(file).catch(() => null);
    return token === this.token && !!info?.isFile() && info.size > 0;
  }

  private getQuickStateFile(romPath: string): string | null {
    return this.emu && this.romPath === romPath ? this.paths.quickStateFile(this.gameKey) : null;
  }

  private async saveStateFile(target: string | null): Promise<boolean> {
    const { emu, token } = this;
    if (!emu || !target) return false;
    return this.withStateWrite(async () => {
      if (token !== this.token) return false;
      try {
        return await this.paths.writeViaStaging(target, (staged) => emu.client.saveState(staged));
      } catch (err) { this.log.error(`saveState failed: ${target}`, err); return false; }
    });
  }

  async importState(
    slot: number,
    selectFile: () => Promise<string | null>,
    confirmOverwrite: () => Promise<boolean>,
  ): Promise<boolean | null> {
    const { romPath, token } = this;
    const target = this.getStateFile(slot);
    if (!target || !romPath) return false;
    const selected = await selectFile();
    if (!selected) return null;
    return this.withStateWrite(async () => {
      if (token !== this.token) return false;
      let canceled = false;
      try {
        const imported = await this.paths.writeViaStaging(target, async (staged) => {
          const info = await fs.stat(selected);
          if (!info.isFile() || !info.size) return false;
          await fs.copyFile(selected, staged, fsConstants.COPYFILE_EXCL);

          // 让同一 ROM 的独立核心验证即将写入的副本，保留当前游玩进度。
          const { Mgba } = await import('node-mgba');
          const validator = await Mgba.load(romPath);
          let valid: boolean;
          try { valid = await validator.states.loadFromFile(staged); }
          finally { await validator.close(); }
          if (!valid || token !== this.token) return false;

          // 只把目标确实不存在当作空槽。权限等错误经外层日志回报。
          const occupied = await fs.stat(target).then(() => true, (err: NodeJS.ErrnoException) => {
            if (err.code !== 'ENOENT') throw err;
            return false;
          });
          if (token !== this.token) return false;
          canceled = occupied && !(await confirmOverwrite());
          return !canceled && token === this.token;
        });
        return canceled ? null : imported;
      } catch (err) {
        this.log.error(`importState slot ${slot} failed`, err);
        return false;
      }
    });
  }

  loadState(slot: number): Promise<boolean> {
    return this.loadStateFile(this.getStateFile(slot));
  }

  loadQuickState(romPath: string): Promise<boolean> {
    return this.loadStateFile(this.getQuickStateFile(romPath));
  }

  private async loadStateFile(target: string | null): Promise<boolean> {
    const { emu, token } = this;
    if (!emu || !target) return false;
    return this.withStateWrite(async () => {
      if (token !== this.token) return false;
      try {
        const loaded = await emu.states.loadFromFile(target);
        if (!loaded || token !== this.token) return false;
        this.send('audio-reset', null);
        await this.applyHeldButtons();
        return true;
      } catch (err) { this.log.error(`loadState failed: ${target}`, err); return false; }
    });
  }

  async listStates(): Promise<SlotInfo[]> {
    const { gameKey } = this;
    return Promise.all(Array.from({ length: SLOT_COUNT }, async (_, index) => {
      const slot = index + 1;
      if (gameKey) {
        try {
          const stat = await fs.stat(this.paths.stateFile(gameKey, slot));
          if (stat.isFile()) return { slot, size: stat.size, mtime: stat.mtimeMs };
        } catch { /* 空槽 */ }
      }
      return { slot, size: 0, mtime: 0 };
    }));
  }

  /** 当前游戏某个存档槽的文件路径；没有加载游戏或槽位非法时返回 null */
  getStateFile(slot: number): string | null {
    if (!this.emu || !isValidSlot(slot)) return null;
    return this.paths.stateFile(this.gameKey, slot);
  }

  async exportSram(): Promise<string | null> {
    if (!this.emu) return null;
    try {
      const buf = await this.emu.memory.getSram();
      return buf && buf.length ? buf.toString('base64') : null;
    } catch { return null; }
  }

  // ---------- 调试 ----------
  async readMemory(address: number): Promise<number | null> {
    if (!this.emu) return null;
    try { return await this.emu.memory.read8(address); } catch { return null; }
  }

  async writeMemory(address: number, value: number): Promise<boolean> {
    if (!this.emu) return false;
    try { await this.emu.memory.write8(address, value); return true; } catch { return false; }
  }

  // ---------- 金手指（按游戏隔离） ----------
  private loadCheats(): Promise<void> {
    const { token, romPath, gameCode } = this;
    if (!romPath) return Promise.resolve();
    return this.withCheatLock(async () => {
      if (token !== this.token) return;
      const all = await this.config.loadCheats();
      if (token !== this.token) return;
      const mine = all.filter((rule) => rule.romPath === romPath);
      let nextId = mine.reduce((max, rule) => Math.max(max, rule.id), 0) + 1;
      const migrated = all.filter((rule) => !rule.romPath && (rule.gameCode === gameCode || rule.gameCode === undefined));
      if (migrated.length) {
        // 旧记录无法区分同一代码的 ROM。迁移后由玩家核对地址并重新启用。
        const migratedRules = migrated.map((rule) => ({
          ...rule, id: nextId++, romPath, gameCode, enabled: false,
        }));
        try {
          const oldRules = new Set(migrated);
          await this.config.saveCheats([...all.filter((rule) => !oldRules.has(rule)), ...migratedRules]);
          mine.push(...migratedRules);
          if (token === this.token) this.send('notice', { key: 'cheat.migrated' });
        } catch {
          if (token === this.token) this.send('notice', { key: 'cheat.writeFail' });
        }
      }
      if (token !== this.token) return;
      this.cheats = new Map(mine.map((rule) => [rule.id, rule]));
      this.nextCheatId = nextId;
      this.cheatReady = true;
    });
  }

  /**
   * 金手指的增删改全部串行：persistCheats 会重新读取整份文件再合并，
   * 两个并发的写操作会让后完成的那次覆盖先完成的那次。
   */
  private withCheatLock<T>(task: () => Promise<T>): Promise<T> {
    const run = this.cheatChain
      .catch(() => { /* 前一次失败不影响这一次 */ })
      .then(task);
    this.cheatChain = run.catch(() => { /* 失败已交给调用方处理 */ });
    return run;
  }

  private async persistCheats(romPath: string, token: number, rules: Map<number, CheatRule>): Promise<void> {
    const others = (await this.config.loadCheats())
      .filter((rule) => rule.romPath !== romPath);
    await this.config.saveCheats([...others, ...rules.values()]);
    if (token === this.token) this.cheats = rules;
  }

  listCheats(): CheatRule[] { return [...this.cheats.values()]; }

  addCheat(input: CheatInput): Promise<CheatRule> {
    const { token, romPath, gameCode } = this;
    return this.withCheatLock(async () => {
      if (!romPath || !this.cheatReady || token !== this.token) throw new Error(SESSION_REPLACED);
      const id = this.nextCheatId++;
      const width = ([8, 16, 32].includes(Number(input.width)) ? Number(input.width) : 8) as CheatWidth;
      const rule: CheatRule = {
        id,
        label: String(input.label || `规则 ${id}`).slice(0, 40),
        address: Number(input.address) >>> 0,
        width,
        value: Number(input.value) >>> 0,
        enabled: input.enabled !== false,
        gameCode,
        romPath,
      };
      const rules = new Map(this.cheats).set(id, rule);
      await this.persistCheats(romPath, token, rules);
      return rule;
    });
  }

  updateCheat(id: number, patch: CheatPatch): Promise<CheatRule | null> {
    const { token, romPath } = this;
    return this.withCheatLock(async () => {
      if (!romPath || !this.cheatReady || token !== this.token) return null;
      const current = this.cheats.get(Number(id));
      if (!current) return null;
      const next: CheatRule = { ...current, ...patch, id: current.id, gameCode: current.gameCode, romPath };
      // 与添加时同样的约束：地址 / 数值收敛成 32 位无符号，标签沿用长度上限
      const address = Number(next.address);
      const value = Number(next.value);
      if (!Number.isFinite(address) || !Number.isFinite(value) || ![8, 16, 32].includes(next.width)) return null;
      next.address = address >>> 0;
      next.value = value >>> 0;
      next.label = String(next.label ?? '').slice(0, 40) || current.label;
      next.enabled = typeof next.enabled === 'boolean' ? next.enabled : current.enabled;
      const rules = new Map(this.cheats).set(current.id, next);
      await this.persistCheats(romPath, token, rules);
      return next;
    });
  }

  removeCheat(id: number): Promise<boolean> {
    const { token, romPath } = this;
    return this.withCheatLock(async () => {
      if (!romPath || !this.cheatReady || token !== this.token) return false;
      const rules = new Map(this.cheats);
      if (!rules.delete(Number(id))) return false;
      await this.persistCheats(romPath, token, rules);
      return true;
    });
  }
}

function toUint8(src: Buffer | Uint8Array): Uint8Array {
  if (Buffer.isBuffer(src)) return src;
  return new Uint8Array(src.buffer, src.byteOffset ?? 0, src.byteLength);
}
