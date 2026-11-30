import fs from 'node:fs';
import fsPromises from 'node:fs/promises';
import type { PathService } from './paths.js';

type LogLevel = 'info' | 'warn' | 'error';

/** 单个日志文件上限：超过就轮转，避免长期使用后无限增长 */
const MAX_LOG_BYTES = 2 * 1024 * 1024;
/** 轮转保留的旧文件个数（gba-studio.log.1 ... .3） */
const MAX_LOG_FILES = 3;
/** 攒够这么多字节再落盘，减少主进程的磁盘等待；帧循环同时在跑，不能同步写 */
const FLUSH_BYTES = 32 * 1024;
/** 距上次写盘超过这么久就强制落盘，日志不会长时间停在内存里 */
const FLUSH_DELAY_MS = 1000;

/** 本地日志落盘，零联网。写入用户数据目录 logs/ */
export class LogService {
  private pending: string[] = [];
  private pendingBytes = 0;
  private flushTimer: ReturnType<typeof setTimeout> | null = null;
  private flushing: Promise<void> = Promise.resolve();
  /** 上一次写盘后的文件大小，用来判断是否需要轮转 */
  private size = 0;
  private sized = false;

  constructor(private paths: PathService) {}

  init(): void {
    try {
      fs.mkdirSync(this.paths.logsDir, { recursive: true });
      this.size = fs.statSync(this.paths.logFile).size;
      this.sized = true;
    } catch { /* 日志初始化失败不致命 */ }
    this.write('info', '=== GBA Studio started ===');
    this.write('info', `Data dir: ${this.paths.dataDir} (portable=${this.paths.portable})`);
  }

  private write(level: LogLevel, message: string): void {
    const ts = new Date().toISOString();
    const line = `[${ts}] [${level.toUpperCase()}] ${message}\n`;
    this.pending.push(line);
    this.pendingBytes += Buffer.byteLength(line);
    if (this.pendingBytes >= FLUSH_BYTES) { void this.flush(); return; }
    if (!this.flushTimer) {
      this.flushTimer = setTimeout(() => { this.flushTimer = null; void this.flush(); }, FLUSH_DELAY_MS);
      this.flushTimer.unref?.();
    }
  }

  /** 异步串行写盘：同一时刻只有一次 append 在途，退出前可以 await */
  flush(): Promise<void> {
    if (this.flushTimer) { clearTimeout(this.flushTimer); this.flushTimer = null; }
    if (!this.pending.length) return this.flushing;
    const chunk = this.pending.join('');
    const bytes = this.pendingBytes;
    this.pending = [];
    this.pendingBytes = 0;
    this.flushing = this.flushing.then(async () => {
      try {
        await this.rotateIfNeeded(bytes);
        await fsPromises.appendFile(this.paths.logFile, chunk, 'utf-8');
        this.size += bytes;
      } catch { /* 日志写失败不致命 */ }
    });
    return this.flushing;
  }

  private async rotateIfNeeded(incoming: number): Promise<void> {
    if (!this.sized) {
      try { this.size = (await fsPromises.stat(this.paths.logFile)).size; } catch { this.size = 0; }
      this.sized = true;
    }
    if (this.size + incoming <= MAX_LOG_BYTES) return;
    const file = this.paths.logFile;
    try {
      await fsPromises.rm(`${file}.${MAX_LOG_FILES}`, { force: true });
      for (let i = MAX_LOG_FILES - 1; i >= 1; i--) {
        await fsPromises.rename(`${file}.${i}`, `${file}.${i + 1}`).catch(() => { /* 该代不存在 */ });
      }
      await fsPromises.rename(file, `${file}.1`).catch(() => { /* 首次轮转 */ });
    } catch { /* 轮转失败就继续追加 */ }
    this.size = 0;
  }

  info(message: string): void { this.write('info', message); }
  warn(message: string): void { this.write('warn', message); }
  error(message: string, err?: unknown): void {
    const detail = err instanceof Error ? `${err.message}\n${err.stack ?? ''}` : String(err ?? '');
    this.write('error', `${message}${detail ? ' :: ' + detail : ''}`);
  }

  /** 读取最近 N 行日志（排障用）。只读文件尾部，不会因为日志很大而整份读进内存 */
  async tail(lines = 100): Promise<string[]> {
    try {
      await this.flush();
      const stat = await fsPromises.stat(this.paths.logFile);
      // 按每行约 160 字节估算窗口；行可能很长（堆栈），读到的行数不够就翻倍重试
      let window = Math.min(stat.size, Math.max(8 * 1024, lines * 160));
      const handle = await fsPromises.open(this.paths.logFile, 'r');
      try {
        for (;;) {
          const start = Math.max(0, stat.size - window);
          const buf = Buffer.alloc(window);
          await handle.read(buf, 0, window, start);
          const all = buf.toString('utf-8').split('\n').filter(Boolean);
          // 窗口起点可能落在一行中间，丢掉第一段残行
          if (start > 0) all.shift();
          if (all.length >= lines || start === 0) return all.slice(-lines);
          window = Math.min(stat.size, window * 2);
        }
      } finally {
        await handle.close();
      }
    } catch {
      return [];
    }
  }
}
