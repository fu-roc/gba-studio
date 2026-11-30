import { app } from 'electron';
import path from 'node:path';
import fs from 'node:fs';
import fsPromises from 'node:fs/promises';
import os from 'node:os';

export const SLOT_COUNT = 8;

export function isAsciiPath(p: string): boolean {
  return /^[\x20-\x7E]+$/.test(p);
}

/** ROM 路径作为库/存档的键：统一成绝对路径和当前平台的标准分隔符 */
export function normalizeRomPath(p: string): string {
  return path.resolve(p);
}

export function isValidSlot(slot: unknown): slot is number {
  return typeof slot === 'number' && Number.isInteger(slot) && slot >= 1 && slot <= SLOT_COUNT;
}

function pathHash(p: string): string {
  let hash = 0;
  for (let i = 0; i < p.length; i++) hash = ((hash << 5) - hash + p.charCodeAt(i)) | 0;
  return (hash >>> 0).toString(16);
}

function pickStagingRoot(): string {
  const candidates = [
    os.tmpdir(),
    process.env['ProgramData'] ? path.join(process.env['ProgramData'], 'GBA Studio') : '',
    process.env['SystemRoot'] ? path.join(process.env['SystemRoot'], 'Temp') : '',
  ].filter(Boolean);
  return candidates.find(isAsciiPath) ?? candidates[0];
}

/** 同卷直接重命名；跨卷先复制到目标目录再重命名，保证目标位置始终是完整文件 */
async function moveFile(src: string, dst: string): Promise<void> {
  for (let attempt = 0; ; attempt++) {
    try {
      await fsPromises.rename(src, dst);
      return;
    } catch (err) {
      const code = (err as NodeJS.ErrnoException).code;
      if (code === 'EXDEV') {
        const tmp = `${dst}.${Date.now()}.tmp`;
        await fsPromises.copyFile(src, tmp);
        try {
          await fsPromises.rename(tmp, dst);
        } catch (copyErr) {
          await fsPromises.rm(tmp, { force: true }).catch(() => {});
          throw copyErr;
        }
        return;
      }
      // 目标刚被别的进程（杀毒、索引）占用是暂时的，稍后重试
      if ((code === 'EPERM' || code === 'EBUSY') && attempt < 3) {
        await new Promise((resolve) => setTimeout(resolve, 40));
        continue;
      }
      throw err;
    }
  }
}

/**
 * 双模式数据位置：
 * - 便携模式：程序目录下存在 portable 标记文件时，数据写入程序目录 data/
 * - 安装模式：使用系统用户数据目录 %APPDATA%/GBA Studio
 *
 * 数据目录本身可以含任意字符（用户名、便携版所在目录都可能是中文）。
 * 模拟核心写文件经由 writeViaStaging 中转，见那里的说明。
 */
export class PathService {
  private _dataDir: string;
  private _portable: boolean;
  private _stagingRoot: string;

  constructor(options: { stagingRoot?: string } = {}) {
    // 注意：app.isPackaged 在开发模式下为 false，此时 exe 目录即 electron 所在目录
    const exeDir = path.dirname(app.getPath('exe'));
    // electron-builder 的 portable target 会把程序解压到 %TEMP% 下的随机目录再运行，
    // 此时 exeDir 是临时目录，真正的「程序所在目录」由 PORTABLE_EXECUTABLE_DIR 给出。
    // 直接用 exeDir 会把数据写进临时目录，退出即丢。
    const portableRoot = process.env['PORTABLE_EXECUTABLE_DIR'] || exeDir;
    const portableMarker = path.join(portableRoot, 'portable');
    let portable = false;
    try { portable = fs.existsSync(portableMarker); } catch { portable = false; }

    if (portable) {
      this._dataDir = path.join(portableRoot, 'data');
    } else {
      this._dataDir = app.getPath('userData');
    }
    this._portable = portable;
    this._stagingRoot = options.stagingRoot ?? pickStagingRoot();
  }

  get dataDir(): string { return this._dataDir; }
  get portable(): boolean { return this._portable; }

  /** 确保数据目录存在（含子目录） */
  ensureDirs(): void {
    for (const dir of [this._dataDir, this.savesDir, this.logsDir]) {
      try { fs.mkdirSync(dir, { recursive: true }); } catch { /* 目录创建失败不致命 */ }
    }
  }

  get savesDir(): string { return path.join(this._dataDir, 'saves'); }
  get logsDir(): string { return path.join(this._dataDir, 'logs'); }
  get settingsFile(): string { return path.join(this._dataDir, 'settings.json'); }
  get launchFile(): string { return path.join(this._dataDir, 'launch.json'); }
  get cheatsFile(): string { return path.join(this._dataDir, 'cheats.json'); }
  get logFile(): string { return path.join(this.logsDir, 'gba-studio.log'); }

  /** 每个游戏一组即时存档槽，避免读到别的游戏的存档 */
  stateDir(gameKey: string): string { return path.join(this.savesDir, 'states', gameKey); }
  stateFile(gameKey: string, slot: number): string { return path.join(this.stateDir(gameKey), `slot${slot}.ss0`); }

  /** 游戏标识：ASCII、稳定，用作电池存档文件名和即时存档目录名 */
  gameKey(romPath: string): string {
    const base = path.basename(romPath, path.extname(romPath))
      .replace(/[^A-Za-z0-9_-]/g, '_')
      .slice(0, 32) || 'rom';
    return `${base}-${pathHash(romPath)}`;
  }

  /** 电池存档路径：放在数据目录内，不跟着 ROM 走；文件名由游戏标识生成，纯 ASCII */
  batterySavePath(romPath: string, gameCode: string): string {
    const base = (gameCode || path.basename(romPath, path.extname(romPath)))
      .replace(/[^A-Za-z0-9_-]/g, '_')
      .slice(0, 32) || 'rom';
    return path.join(this.savesDir, `${base}-${pathHash(romPath)}.sav`);
  }

  /**
   * node-mgba 的 Windows shim 写文件时，要在目标目录里重命名自己生成的临时文件，
   * 而目录路径含非 ASCII 字符时这一步会失败（读取不受影响）。
   * 所以先让 shim 写到纯 ASCII 的中转目录，再用 Node 移动到最终位置。
   */
  get stagingDir(): string { return path.join(this._stagingRoot, `gba-studio-${process.pid}`); }

  /** 返回 false 表示模拟核心没能写出文件；目标位置无法写入时抛错，由调用方处理 */
  async writeViaStaging(finalPath: string, write: (stagedPath: string) => Promise<boolean>): Promise<boolean> {
    const staged = path.join(this.stagingDir, `${Date.now()}-${Math.random().toString(36).slice(2, 8)}.tmp`);
    try {
      await fsPromises.mkdir(this.stagingDir, { recursive: true });
      if (!(await write(staged).catch(() => false))) return false;
      const written = await fsPromises.stat(staged).then((s) => s.isFile() && s.size > 0, () => false);
      if (!written) return false;
      await fsPromises.mkdir(path.dirname(finalPath), { recursive: true });
      await moveFile(staged, finalPath);
      return true;
    } finally {
      await fsPromises.rm(staged, { force: true }).catch(() => {});
      await fsPromises.rm(`${staged}.tmp`, { force: true }).catch(() => {});
    }
  }

  cleanupStaging(): void {
    try { fs.rmSync(this.stagingDir, { recursive: true, force: true }); } catch { /* 忽略 */ }
  }
}
