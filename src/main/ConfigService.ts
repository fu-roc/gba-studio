import fs from 'node:fs/promises';
import path from 'node:path';
import type { AppSettings, LaunchState, LibraryRom, CheatRule, ThemeMode } from '../shared/types.js';
import { DEFAULT_SETTINGS } from '../shared/types.js';
import { isReservedGameKey } from '../shared/shortcuts.js';
import { normalizeRomPath } from './paths.js';
import type { PathService } from './paths.js';

/** 主题模式：只有这三个值合法，其余（含旧配置里没有这个字段）一律回退到跟随系统 */
export const sanitizeThemeMode = (value: unknown): ThemeMode => (
  value === 'light' || value === 'dark' ? value : 'system'
);

/** 倍速档位：1–16 的整数、去重、升序；全是非法值或为空时回退到默认档位 */
export function sanitizeSpeedPresets(raw: unknown): number[] {
  const list = Array.isArray(raw) ? raw : [];
  const out = [...new Set(list
    .map((v) => Math.round(Number(v)))
    .filter((v) => Number.isFinite(v) && v >= 1 && v <= 16))]
    .sort((a, b) => a - b);
  return out.length ? out : [...DEFAULT_SETTINGS.speedPresets];
}

const clamp = (value: unknown, fallback: number, min: number, max: number): number => {
  const n = Number(value);
  return Number.isFinite(n) ? Math.min(max, Math.max(min, n)) : fallback;
};

/** 设置文件可能被手改或损坏：逐字段校验，非法值回退到默认值 */
export function sanitizeSettings(raw: unknown): AppSettings {
  const src = (raw && typeof raw === 'object' ? raw : {}) as Record<string, unknown>;
  const bool = (value: unknown, fallback: boolean): boolean => (typeof value === 'boolean' ? value : fallback);
  // 键位是整体替换而不是和默认值合并：用户改过的键位就只留改过的那些，
  // 合并会把旧键位留在映射里，按旧键仍然生效。被固定快捷键占用的旧绑定尽量恢复默认键。
  const keyMap: Record<string, string> = {};
  const displaced = new Set<string>();
  if (src.keyMap && typeof src.keyMap === 'object') {
    for (const [code, button] of Object.entries(src.keyMap as Record<string, unknown>)) {
      if (typeof button !== 'string' || !button) continue;
      if (isReservedGameKey(code)) displaced.add(button);
      else keyMap[code] = button;
    }
  }
  if (!Object.keys(keyMap).length) Object.assign(keyMap, DEFAULT_SETTINGS.keyMap);
  for (const [code, button] of Object.entries(DEFAULT_SETTINGS.keyMap)) {
    if (displaced.has(button) && !keyMap[code] && !Object.values(keyMap).includes(button)) {
      keyMap[code] = button;
    }
  }
  return {
    language: src.language === 'en-US' ? 'en-US' : 'zh-CN',
    volume: clamp(src.volume, DEFAULT_SETTINGS.volume, 0, 1),
    fastForwardVolume: clamp(src.fastForwardVolume, DEFAULT_SETTINGS.fastForwardVolume, 0, 1),
    muteHighSpeed: bool(src.muteHighSpeed, DEFAULT_SETTINGS.muteHighSpeed),
    muted: bool(src.muted, DEFAULT_SETTINGS.muted),
    speed: Math.round(clamp(src.speed, DEFAULT_SETTINGS.speed, 1, 16)),
    boostSpeed: Math.round(clamp(src.boostSpeed, DEFAULT_SETTINGS.boostSpeed, 1, 16)),
    speedPresets: sanitizeSpeedPresets(src.speedPresets),
    zoom: Math.round(clamp(src.zoom, DEFAULT_SETTINGS.zoom, 1, 4)),
    filter: src.filter === 'smooth' ? 'smooth' : 'pixelated',
    theme: sanitizeThemeMode(src.theme),
    advancedMode: bool(src.advancedMode, DEFAULT_SETTINGS.advancedMode),
    autoResume: bool(src.autoResume, DEFAULT_SETTINGS.autoResume),
    checkUpdates: bool(src.checkUpdates, DEFAULT_SETTINGS.checkUpdates),
    gamepadEnabled: bool(src.gamepadEnabled, DEFAULT_SETTINGS.gamepadEnabled),
    keyMap,
  };
}

/** 游戏库条目：路径规范化，同一 ROM 的多条记录合并成一条 */
export function sanitizeLibrary(raw: unknown): LibraryRom[] {
  const out: LibraryRom[] = [];
  if (!Array.isArray(raw)) return out;
  for (const item of raw) {
    if (!item || typeof item !== 'object' || typeof item.path !== 'string' || !item.path) continue;
    const romPath = normalizeRomPath(item.path);
    const fileName = path.basename(romPath);
    const existing = out.find((r) => r.path === romPath);
    if (existing) {
      existing.favorite = existing.favorite || item.favorite === true;
      existing.lastPlayed = Math.max(existing.lastPlayed, Number(item.lastPlayed) || 0);
      const seenAt = Number(item.seenAt) || 0;
      existing.seenAt = existing.seenAt && seenAt ? Math.min(existing.seenAt, seenAt) : existing.seenAt || seenAt;
      // 早期版本把游戏标题当成了名称
      if (existing.name !== fileName && typeof item.name === 'string' && item.name === fileName) existing.name = fileName;
      continue;
    }
    out.push({
      path: romPath,
      name: typeof item.name === 'string' && item.name ? item.name : fileName,
      favorite: item.favorite === true,
      lastPlayed: Number(item.lastPlayed) || 0,
      seenAt: Number(item.seenAt) || 0,
    });
  }
  return out;
}

function isCheatRule(rule: unknown): rule is CheatRule {
  if (!rule || typeof rule !== 'object') return false;
  const r = rule as Record<string, unknown>;
  return typeof r.id === 'number' && Number.isFinite(r.id)
    && typeof r.address === 'number' && Number.isFinite(r.address)
    && typeof r.value === 'number' && Number.isFinite(r.value)
    && (r.width === 8 || r.width === 16 || r.width === 32)
    && typeof r.label === 'string';
}

/**
 * 每个目标文件一条串行队列。同一个文件可能被多处并发写（音量滑块 + 设置页、
 * 多条金手指规则同时保存），并发时两次 write 会互相截断，rename 的顺序也不确定。
 */
const writeChains = new Map<string, Promise<void>>();

/**
 * Windows 上 rename 覆盖同名文件偶尔会拿到 EPERM/EBUSY：杀毒软件、索引服务、
 * 资源管理器预览都会短暂持有目标文件句柄。这类冲突是瞬时的，退避重试即可，
 * 否则这次写入直接丢失（「上次游玩」就是这么丢的）。
 */
const RENAME_RETRY_DELAYS_MS = [20, 60, 150, 300];

export async function renameWithRetry(
  from: string,
  to: string,
  rename: (from: string, to: string) => Promise<void> = fs.rename,
  delays: number[] = RENAME_RETRY_DELAYS_MS,
): Promise<void> {
  for (let attempt = 0; ; attempt += 1) {
    try {
      await rename(from, to);
      return;
    } catch (err) {
      const code = (err as { code?: string }).code;
      const delay = delays[attempt];
      const transient = code === 'EPERM' || code === 'EBUSY' || code === 'EACCES';
      if (!transient || delay === undefined) throw err;
      await new Promise((resolve) => setTimeout(resolve, delay));
    }
  }
}

/**
 * 原子写 JSON：先写同目录临时文件再 rename 覆盖。
 * 直接 writeFile 时若进程被杀或掉电，会留下半截 JSON，读回来就整份配置丢失。
 */
function writeJsonAtomic(file: string, data: unknown): Promise<void> {
  const previous = writeChains.get(file) ?? Promise.resolve();
  const next = previous.catch(() => { /* 前一次失败不影响这一次 */ }).then(async () => {
    // 临时文件名带随机后缀：串行队列之外（例如手工调试）同时写也不会撞车
    const tmp = `${file}.${process.pid}.${Math.random().toString(36).slice(2, 8)}.tmp`;
    try {
      await fs.writeFile(tmp, JSON.stringify(data, null, 2), 'utf-8');
      await renameWithRetry(tmp, file);
    } catch (err) {
      await fs.rm(tmp, { force: true }).catch(() => { /* 清理失败忽略 */ });
      throw err;
    }
  });
  writeChains.set(file, next);
  // 队列尾只保留最后一个 promise，避免长期运行后 Map 里堆积已完成的任务
  void next.catch(() => {}).then(() => {
    if (writeChains.get(file) === next) writeChains.delete(file);
  });
  return next;
}

/** 设置、启动状态、金手指规则的持久化 */
export class ConfigService {
  /** 可选的错误出口：写盘失败在界面上不会立刻显形，至少要在日志里留下痕迹 */
  private reporter: { error(message: string, err?: unknown): void } | null = null;

  /** 启动顺序决定一切：日志服务在 ConfigService 之后才建好，这里补挂 */
  setReporter(reporter: { error(message: string, err?: unknown): void }): void {
    this.reporter = reporter;
  }

  private report(message: string, err: unknown): void {
    this.reporter?.error(message, err);
  }

  /**
   * 启动状态的「读-改-写」串行队列。只串行化写盘是不够的：
   * 两个 markPlayed 同时读到同一份旧库，各自加一条再先后写回，先写的那条就丢了。
   */
  private stateChain: Promise<unknown> = Promise.resolve();

  constructor(private paths: PathService) {}

  async loadSettings(): Promise<AppSettings> {
    try {
      return sanitizeSettings(JSON.parse(await fs.readFile(this.paths.settingsFile, 'utf-8')));
    } catch {
      return sanitizeSettings(null);
    }
  }

  async saveSettings(settings: AppSettings): Promise<AppSettings> {
    try {
      await writeJsonAtomic(this.paths.settingsFile, settings);
    } catch (err) {
      // 不致命，但必须留痕：设置没落盘时界面会以为已经保存
      this.report('save settings failed', err);
    }
    return settings;
  }

  async loadLaunchState(): Promise<LaunchState> {
    try {
      const parsed = JSON.parse(await fs.readFile(this.paths.launchFile, 'utf-8')) as Partial<LaunchState> | null;
      const lastRomPath = parsed?.lastRomPath;
      return {
        onboardingDone: parsed?.onboardingDone === true,
        lastRomPath: typeof lastRomPath === 'string' && lastRomPath ? normalizeRomPath(lastRomPath) : null,
        library: sanitizeLibrary(parsed?.library),
      };
    } catch {
      return { onboardingDone: false, lastRomPath: null, library: [] };
    }
  }

  async saveLaunchState(state: LaunchState): Promise<void> {
    try {
      await writeJsonAtomic(this.paths.launchFile, state);
    } catch (err) {
      // 静默吞掉会让「上次游玩」悄悄丢失，重启后恢复的不是刚玩的那个游戏
      this.report('save launch state failed', err);
    }
  }

  /** 串行执行一次启动状态的读-改-写，返回值来自 mutator */
  private mutateLaunchState<T>(mutator: (state: LaunchState) => T | Promise<T>): Promise<T> {
    const run = this.stateChain
      .catch(() => { /* 前一次失败不影响这一次 */ })
      .then(async () => {
        const state = await this.loadLaunchState();
        const result = await mutator(state);
        await this.saveLaunchState(state);
        return result;
      });
    this.stateChain = run.catch(() => { /* 失败已交给调用方处理 */ });
    return run;
  }

  /** 记录游玩：更新最近游玩时间和历史 */
  markPlayed(romPath: string, name: string): Promise<LaunchState> {
    const key = normalizeRomPath(romPath);
    const now = Date.now();
    return this.mutateLaunchState((state) => {
      const existing = state.library.find((r) => r.path === key);
      if (existing) {
        existing.lastPlayed = now;
        existing.name = name;
        existing.seenAt = existing.seenAt || now;
      } else {
        const entry: LibraryRom = { path: key, name, favorite: false, lastPlayed: now, seenAt: now };
        state.library.push(entry);
      }
      state.lastRomPath = key;
      state.onboardingDone = true;
      return state;
    });
  }

  /** 引导页跳过/完成后置位：同样走串行队列，避免覆盖同时写入的最近游玩记录 */
  markOnboardingDone(): Promise<LaunchState> {
    return this.mutateLaunchState((state) => {
      state.onboardingDone = true;
      return state;
    });
  }

  async setFavorite(romPath: string, favorite: boolean): Promise<boolean> {
    const key = normalizeRomPath(romPath);
    await this.mutateLaunchState((state) => {
      const entry = state.library.find((r) => r.path === key);
      if (!entry) {
        state.library.push({ path: key, name: path.basename(key), favorite, lastPlayed: 0, seenAt: Date.now() });
      } else {
        entry.favorite = favorite;
      }
    });
    return true;
  }

  /** 全部金手指规则，按 ROM 筛选由 EmulatorSession 负责。 */
  async loadCheats(): Promise<CheatRule[]> {
    try {
      const parsed: unknown = JSON.parse(await fs.readFile(this.paths.cheatsFile, 'utf-8'));
      return Array.isArray(parsed) ? parsed.filter(isCheatRule) : [];
    } catch {
      return [];
    }
  }

  async saveCheats(cheats: CheatRule[]): Promise<void> {
    try {
      await writeJsonAtomic(this.paths.cheatsFile, cheats);
    } catch (err) {
      this.report('save cheats failed', err);
      throw err;
    }
  }
}
