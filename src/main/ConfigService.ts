import fs from 'node:fs/promises';
import path from 'node:path';
import type { AppSettings, LaunchState, LibraryRom, CheatRule, ThemeMode } from '../shared/types.js';
import { DEFAULT_SETTINGS } from '../shared/types.js';
import { normalizeRomPath } from './paths.js';
import type { PathService } from './paths.js';

/** 主题模式：只有这三个值合法，其余（含旧配置里没有这个字段）一律回退到跟随系统 */
export const sanitizeThemeMode = (value: unknown): ThemeMode => (
  value === 'light' || value === 'dark' ? value : 'system'
);

const clamp = (value: unknown, fallback: number, min: number, max: number): number => {
  const n = Number(value);
  return Number.isFinite(n) ? Math.min(max, Math.max(min, n)) : fallback;
};

/** 设置文件可能被手改或损坏：逐字段校验，非法值回退到默认值 */
export function sanitizeSettings(raw: unknown): AppSettings {
  const src = (raw && typeof raw === 'object' ? raw : {}) as Record<string, unknown>;
  const bool = (value: unknown, fallback: boolean): boolean => (typeof value === 'boolean' ? value : fallback);
  const keyMap: Record<string, string> = { ...DEFAULT_SETTINGS.keyMap };
  if (src.keyMap && typeof src.keyMap === 'object') {
    for (const [code, button] of Object.entries(src.keyMap as Record<string, unknown>)) {
      if (typeof button === 'string') keyMap[code] = button;
    }
  }
  return {
    language: src.language === 'en-US' ? 'en-US' : 'zh-CN',
    volume: clamp(src.volume, DEFAULT_SETTINGS.volume, 0, 1),
    muted: bool(src.muted, DEFAULT_SETTINGS.muted),
    speed: Math.round(clamp(src.speed, DEFAULT_SETTINGS.speed, 1, 16)),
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
      await fs.rename(tmp, file);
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
    } catch { /* 配置写入失败不致命 */ }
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
    } catch { /* 状态写入失败不致命 */ }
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

  /** 全部金手指规则，含所有游戏；按游戏筛选由 EmulatorSession 负责 */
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
    } catch { /* 金手指写入失败不致命 */ }
  }
}
