import { app, BrowserWindow, ipcMain, dialog, Menu, nativeTheme } from 'electron';
import type { IpcMainInvokeEvent } from 'electron';
import path from 'node:path';
import fs from 'node:fs/promises';
import { autoUpdater } from 'electron-updater';
import { PathService, isValidSlot, normalizeRomPath } from './paths.js';
import { ConfigService, sanitizeSettings } from './ConfigService.js';
import { LogService } from './LogService.js';
import { EmulatorSession } from './EmulatorSession.js';
import { SaveSync, saveDigest } from './SaveSync.js';
import { portableGbaState } from './PortableState.js';
import { FIXED_SHORTCUTS } from '../shared/shortcuts.js';
import type {
  AppSettings, CheatInput, CheatPatch, LaunchState, OpenResponse, RomEntry, ThemeState, UpdateState,
} from '../shared/types.js';

const APP_VERSION = app.getVersion();
const ROM_EXT = new Set(['.gba', '.gb', '.gbc']);
/** 递归扫描时跳过的目录名：这些目录里几乎不可能有 ROM，但可能有几万个子项 */
const SKIP_DIRS = new Set([
  'node_modules', 'AppData', 'Library', 'System', 'Windows', 'Program Files',
  'Program Files (x86)', 'ProgramData', '$Recycle.Bin', 'System Volume Information',
]);

let win: BrowserWindow | null = null;
let paths: PathService;
let config: ConfigService;
let log: LogService;
let session: EmulatorSession;
let saveSync: SaveSync;
let settings: AppSettings;
let isQuitting = false;
/** 退出流程只跑一次：window-all-closed 与 before-quit 都会触发关闭，重复执行会并发写存档 */
let shuttingDown: Promise<void> | null = null;

/** 合法的模拟器按键名，IPC 只接受这些值 */
const BUTTON_NAMES = new Set(['A', 'B', 'L', 'R', 'START', 'SELECT', 'UP', 'DOWN', 'LEFT', 'RIGHT']);

function send(channel: string, payload: unknown): void {
  if (win && !win.isDestroyed()) win.webContents.send(channel, payload);
}

/** 原生对话框的文案跟着界面语言走 */
function ui(zh: string, en: string): string {
  return settings.language === 'en-US' ? en : zh;
}

/**
 * 主题模式写进 nativeTheme：跟随系统时由系统决定深浅色，手动时锁死。
 * 主进程先改，窗口背景色和系统原生控件（滚动条、右键菜单）才会跟着一起变。
 */
function applyThemeMode(mode: AppSettings['theme']): void {
  nativeTheme.themeSource = mode;
}

/** 界面需要的主题状态：用户选了什么 + 现在实际是深色还是浅色 */
function themeState(): ThemeState {
  return { mode: settings?.theme ?? 'system', dark: nativeTheme.shouldUseDarkColors };
}

/**
 * 切到系统级全屏：Windows 上任务栏一起让开，画面之外不再有任何外壳。
 * 等 enter / leave 事件落地再回报，界面和 e2e 拿到的都是确定结果。
 */
function applyWindowFullScreen(on: boolean): Promise<boolean> {
  const target = win;
  if (!target || target.isDestroyed()) return Promise.resolve(false);
  if (target.isFullScreen() === on) {
    // 全屏状态已经对上了，但置顶可能被别处改过（比如用户在任务栏上点了别的窗口），这里校正一次
    target.setAlwaysOnTop(on, 'screen-saver');
    return Promise.resolve(on);
  }
  return new Promise((resolve) => {
    const finish = (): void => {
      clearTimeout(timer);
      target.removeListener('enter-full-screen', finish);
      target.removeListener('leave-full-screen', finish);
      // 注意：enter/leave-full-screen 是在状态翻转之前派发的，此刻 isFullScreen() 还是旧值，
      // 所以状态只能用调用方传进来的 on，不能用 isFullScreen() 现查（否则置顶方向会反）。
      target.setAlwaysOnTop(on, 'screen-saver');
      resolve(on);
      // 切换收尾时 Electron 还会重设一次窗口样式，把置顶补一次，不然任务栏会重新压上来
      setTimeout(() => {
        if (target.isDestroyed() || target.isFullScreen() !== on) return;
        target.setAlwaysOnTop(on, 'screen-saver');
      }, 150);
    };
    // 兜底：事件万一不来也不能一直挂着
    const timer = setTimeout(finish, 1500);
    target.once('enter-full-screen', finish);
    target.once('leave-full-screen', finish);
    target.setFullScreen(on);
  });
}

/** NSIS 安装包附带的更新清单 */
const updateYmlPath = (): string => path.join(process.resourcesPath, 'app-update.yml');

function createWindow(): void {
  win = new BrowserWindow({
    width: 1280,
    height: 860,
    minWidth: 960,
    minHeight: 640,
    // 窗口底色跟着主题走：深色用原来的 #0c0e14，浅色用 --bg 的浅色值，
    // 否则启动瞬间和缩放窗口时会闪出一块深色
    backgroundColor: nativeTheme.shouldUseDarkColors ? '#161d19' : '#f7f6f0',
    frame: false,
    show: false,
    webPreferences: {
      preload: path.join(__dirname, '..', 'preload', 'index.js'),
      contextIsolation: true,
      nodeIntegration: false,
      // preload 只用 contextBridge + ipcRenderer，渲染进程不需要 Node 能力，开着沙箱更安全
      sandbox: true,
    },
  });
  // Vite 构建产物在 dist/renderer，主进程编译产物在 dist/main/main。
  // 开发与打包环境使用相同的 dist 目录结构。
  // 设置 GBA_DEV_SERVER 时改连 Vite dev server，改界面代码可以热更新，不用每次重新构建。
  const devServer = process.env['GBA_DEV_SERVER'];
  if (devServer && !app.isPackaged) {
    void win.loadURL(devServer);
  } else {
    win.loadFile(path.join(__dirname, '..', '..', 'renderer', 'index.html'));
  }
  win.once('ready-to-show', () => win?.show());
  win.on('closed', () => { win = null; });
  // 只允许本地界面：禁止开新窗口、禁止导航到外部页面
  win.webContents.setWindowOpenHandler(() => ({ action: 'deny' }));
  win.webContents.on('will-navigate', (e) => e.preventDefault());
  win.webContents.session.setPermissionRequestHandler((_wc, _permission, callback) => callback(false));
  // 失焦 / 隐藏时补写电池存档：用户切走应用往往就是要关机或重启
  win.on('blur', () => { void session?.flushBatteryNow(); });
  win.on('hide', () => { void session?.flushBatteryNow(); });
  win.on('maximize', () => send('win-maximized', true));
  win.on('unmaximize', () => send('win-maximized', false));
  // 系统级全屏状态回传：F11、Esc、菜单都能改它，界面要跟着收起或恢复外壳。
  // 全屏期间必须置顶：Windows 的任务栏本身是 topmost 窗口，只调 setFullScreen 的话
  // 窗口虽然铺满整屏，任务栏还是会压在画面最下面 48px 上；用 screen-saver 级别置顶盖住它，
  // 退出全屏时立刻取消，否则会挡住用户的其他窗口。
  win.on('enter-full-screen', () => send('fullscreen-changed', true));
  win.on('leave-full-screen', () => send('fullscreen-changed', false));
  // 系统深浅色切换（或 themeSource 改动）时同步窗口底色并通知界面重绘
  nativeTheme.on('updated', () => {
    if (!win || win.isDestroyed()) return;
    win.setBackgroundColor(nativeTheme.shouldUseDarkColors ? '#161d19' : '#f7f6f0');
    send('theme-changed', themeState());
  });
}

/** 扫描结果缓存：界面每次切到游戏面板都会请求，短时间内没必要重复遍历磁盘 */
const ROM_SCAN_TTL_MS = 5000;
let romScanCache: { at: number; entries: RomEntry[] } | null = null;
let romScanPending: Promise<RomEntry[]> | null = null;
/** 单次扫描最多检查多少个目录项，避免主目录文件极多时卡住 */
const ROM_SCAN_MAX_ENTRIES = 2000;
const ROM_STAT_CONCURRENCY = 8;

function invalidateRomScan(): void {
  romScanCache = null;
  romScanPending = null;
}

/**
 * 递归收集目录里的 ROM。depth 为剩余下潜层数：0 表示只看本层。
 * 用共享 budget 控制总条目数，避免家目录里文件极多时卡住主进程。
 */
async function walkRoms(
  dir: string,
  depth: number,
  budget: { left: number },
  visited: Map<string, number>,
  files: Set<string>,
): Promise<void> {
  if (budget.left <= 0 || (visited.get(dir) ?? -1) >= depth) return;
  visited.set(dir, depth);
  const subdirs: string[] = [];
  try {
    for await (const entry of await fs.opendir(dir)) {
      budget.left--;
      if (entry.isDirectory() && depth > 0 && !entry.name.startsWith('.') && !SKIP_DIRS.has(entry.name)) {
        subdirs.push(path.join(dir, entry.name));
      } else if (entry.isFile() && ROM_EXT.has(path.extname(entry.name).toLowerCase())) {
        files.add(path.join(dir, entry.name));
      }
      if (budget.left <= 0) return;
    }
  } catch { /* 跳过不可访问的目录或读不到的剩余条目 */ }
  for (const sub of subdirs) {
    if (budget.left <= 0) return;
    await walkRoms(sub, depth - 1, budget, visited, files);
  }
}

async function collectRoms(): Promise<RomEntry[]> {
  // 每个目录的递归深度：已玩过的目录可以更深（玩家通常按作品分类），主目录只下潜一层
  const targets = new Map<string, number>();
  const addTarget = (dir: string, depth: number): void => {
    targets.set(dir, Math.max(depth, targets.get(dir) ?? 0));
  };
  const launch = await config.loadLaunchState();
  for (const rom of launch.library) addTarget(path.dirname(rom.path), 4);
  if (!app.isPackaged) {
    // __dirname 是 <项目根>/dist/main/main，上溯三级到项目根，再上一级是工作区
    const projectRoot = path.resolve(__dirname, '..', '..', '..');
    addTarget(projectRoot, 3);
    addTarget(path.dirname(projectRoot), 2);
  }
  addTarget(app.getPath('home'), 1);

  const known = new Map(launch.library.map((r) => [r.path, r]));
  // 已知 ROM 可直接检查，避免目录达到扫描上限时收藏和历史消失。
  const files = new Set(known.keys());
  const visited = new Map<string, number>();
  const budget = { left: ROM_SCAN_MAX_ENTRIES };
  for (const [dir, depth] of targets) {
    if (budget.left <= 0) break;
    await walkRoms(dir, depth, budget, visited, files);
  }

  const pendingFiles = files.values();
  const results: RomEntry[] = [];
  await Promise.all(Array.from({ length: ROM_STAT_CONCURRENCY }, async () => {
    for (const full of pendingFiles) {
      try {
        const info = await fs.stat(full);
        if (!info.isFile()) continue;
        const entry = known.get(full);
        results.push({
          name: path.basename(full), path: full, size: info.size, mtime: info.mtimeMs,
          favorite: entry?.favorite ?? false, lastPlayed: entry?.lastPlayed ?? 0,
        });
      } catch { /* 跳过不可访问文件 */ }
    }
  }));

  results.sort((a, b) => {
    if (a.favorite !== b.favorite) return a.favorite ? -1 : 1;
    return (b.lastPlayed || b.mtime) - (a.lastPlayed || a.mtime);
  });
  return results;
}

function scanRoms(force = false): Promise<RomEntry[]> {
  if (romScanPending) return romScanPending;
  if (!force && romScanCache && Date.now() - romScanCache.at < ROM_SCAN_TTL_MS) return Promise.resolve(romScanCache.entries);
  const scan = collectRoms().then((entries) => {
    if (romScanPending === scan) romScanCache = { at: Date.now(), entries };
    return entries;
  }).finally(() => {
    if (romScanPending === scan) romScanPending = null;
  });
  romScanPending = scan;
  return scan;
}

/** 用统一错误格式包装 IPC 回传 */
function errorText(err: unknown): string {
  return err instanceof Error ? err.message : String(err);
}

/**
 * IPC 参数校验。渲染层一旦被注入（本地文件、插件、调试工具），
 * 未校验的参数就等于把文件读写和内存写入直接交给页面。
 */
function assertTrusted(event: IpcMainInvokeEvent): void {
  if (!win || event.sender !== win.webContents) throw new Error('IPC 来源不可信');
}

/**
 * 所有 invoke / send 入口统一校验来源。逐个 handler 手写 assertTrusted 容易漏，
 * 这里包一层：漏写就等于把文件读写和内存写入直接交给页面。
 */
function ipcHandle(channel: string, handler: (...args: any[]) => any): void {
  ipcMain.handle(channel, async (event: IpcMainInvokeEvent, ...args: unknown[]) => {
    assertTrusted(event);
    // 事件对象必须原样透传：各 handler 的首参仍是 event，丢掉它会让 e.sender 变成 undefined
    return handler(event, ...args);
  });
}
function ipcOn(channel: string, handler: (...args: any[]) => any): void {
  ipcMain.on(channel, (event: Electron.IpcMainEvent, ...args: unknown[]) => {
    // 窗口控制这类消息丢了不影响功能，来源不对直接丢弃
    try { assertTrusted(event as unknown as IpcMainInvokeEvent); } catch { return; }
    handler(...args);
  });
}
function asPath(value: unknown): string {
  if (typeof value !== 'string' || !value || value.length > 4096) throw new Error('参数不是合法路径');
  return normalizeRomPath(value);
}
function asInt(value: unknown, min: number, max: number): number {
  const n = Number(value);
  if (!Number.isInteger(n) || n < min || n > max) throw new Error(`参数超出范围: ${String(value)}`);
  return n;
}
function asButtons(value: unknown): string[] {
  if (!Array.isArray(value) || value.length > 16) throw new Error('参数不是按键数组');
  return value.filter((b): b is string => typeof b === 'string' && BUTTON_NAMES.has(b));
}

function registerIpc(): void {
  // ---------- ROM ----------
  ipcHandle('open-rom', async (): Promise<OpenResponse> => {
    if (!win) return null;
    const result = await dialog.showOpenDialog(win, {
      title: ui('打开游戏', 'Open a game'),
      filters: [
        { name: ui('游戏文件', 'Game files'), extensions: ['gba', 'gb', 'gbc'] },
        { name: ui('所有文件', 'All files'), extensions: ['*'] },
      ],
      properties: ['openFile'],
    });
    if (result.canceled || !result.filePaths.length) return null;
    try {
      const rom = await session.open(result.filePaths[0], settings);
      saveSync.stop();
      return { ok: true, ...rom };
    } catch (err) {
      log.error('open-rom failed', err);
      return { ok: false, error: errorText(err) };
    }
  });

  ipcHandle('open-path', async (e: IpcMainInvokeEvent, romPath: string): Promise<OpenResponse> => {
    try {
      assertTrusted(e);
      const rom = await session.open(asPath(romPath), settings);
      saveSync.stop();
      return { ok: true, ...rom };
    } catch (err) {
      log.error('open-path failed', err);
      return { ok: false, error: errorText(err) };
    }
  });

  ipcHandle('list-roms', async (e: IpcMainInvokeEvent, force = false): Promise<RomEntry[]> => {
    assertTrusted(e);
    try { return await scanRoms(force === true); } catch (err) { log.error('scanRoms failed', err); return []; }
  });

  ipcHandle('set-favorite', async (e: IpcMainInvokeEvent, romPath: string, favorite: boolean): Promise<boolean> => {
    assertTrusted(e);
    const saved = await config.setFavorite(asPath(romPath), favorite === true);
    invalidateRomScan();
    return saved;
  });

  ipcHandle('get-launch-state', async (): Promise<LaunchState> => config.loadLaunchState());
  // 走 ConfigService 的串行队列：自己「读-改-写」会拿旧快照覆盖掉同时进行的 markPlayed，
  // 「上次游玩」就会被引导页那次写入悄悄改回去
  ipcHandle('set-onboarding-done', async (): Promise<boolean> => {
    await config.markOnboardingDone();
    return true;
  });

  // ---------- 仿真控制 ----------
  ipcHandle('hold', async (_e, buttons: unknown) => session.hold(asButtons(buttons)));
  ipcHandle('release', async (_e, buttons: unknown) => session.release(asButtons(buttons)));
  ipcHandle('press', async (_e, button: unknown, frames = 8) => {
    const name = asButtons([button])[0];
    if (name) await session.press(name, asInt(frames, 1, 600));
  });
  ipcHandle('pause', async () => session.togglePause());
  ipcHandle('pause-frame', async () => session.pause());
  /** 读主进程累计帧数：界面已不显示帧数，e2e 用它对账「暂停 / 单帧步进」 */
  ipcHandle('frame-count', async () => session.currentFrameCount);
  ipcHandle('resume', async () => session.resume());
  ipcHandle('set-speed', async (_e, value: number) => {
    const speed = session.setSpeed(value);
    settings.speed = speed;
    await config.saveSettings(settings);
    return speed;
  });
  /** 长按空格的临时倍速：只改模拟核心的速度，不写进设置文件（传 0 表示松开、恢复原速度） */
  ipcHandle('set-speed-temp', async (_e, value: number) => session.setSpeedTemp(value));
  ipcHandle('step-frame', async () => session.stepFrame());
  ipcHandle('set-audio', async (_e, enabled: boolean) => {
    const ok = session.setAudio(enabled);
    settings.muted = !ok;
    await config.saveSettings(settings);
    return ok;
  });
  ipcHandle('reset', async () => session.reset());
  ipcHandle('screenshot', async (): Promise<string | null> => {
    if (!win) return null;
    try {
      const pngBase64 = await session.screenshot();
      if (!pngBase64) return null;
      const result = await dialog.showSaveDialog(win, {
        title: ui('保存截图', 'Save screenshot'),
        defaultPath: 'gba-studio-shot.png',
        filters: [{ name: 'PNG', extensions: ['png'] }],
      });
      if (result.canceled || !result.filePath) return null;
      await fs.writeFile(result.filePath, Buffer.from(pngBase64, 'base64'));
      return result.filePath;
    } catch (err) { log.error('screenshot failed', err); return null; }
  });

  // ---------- 存档 ----------
  // 非法槽位返回 false 而不是抛异常：调用方只关心成功与否，抛错会变成未捕获的 IPC 拒绝
  ipcHandle('save-state', async (_event, slot: number) => session.saveState(slot));
  ipcHandle('get-save-sync-status', () => saveSync.getStatus());
  ipcHandle('stop-save-sync', () => saveSync.stop());
  ipcHandle('start-save-sync', async (_event, direction: unknown, slot: unknown) => {
    if (direction !== 'phone' && direction !== 'desktop') throw new Error('Invalid sync direction');
    if (slot !== undefined) {
      if (typeof slot !== 'number' || !isValidSlot(slot)) throw new Error('Invalid sync slot');
      const { romPath, bytes } = await session.stateForSync(slot);
      const rom = saveDigest(await fs.readFile(romPath));
      if (session.currentRomPath !== romPath) throw new Error('The selected game changed');
      const portable = bytes && portableGbaState(bytes);
      return saveSync.start({ direction, slot, rom, bytes: portable, receive: async incoming => {
        if (session.currentRomPath !== romPath || saveDigest(await fs.readFile(romPath)) !== rom) return false;
        if (bytes && !portable?.equals(incoming)) {
          const window = win;
          if (!window || window.isDestroyed()) return false;
          const result = await dialog.showMessageBox(window, {
            type: 'warning',
            message: ui(`用手机的即时存档覆盖电脑的存档位 ${slot}？`, `Replace PC slot ${slot} with the phone snapshot?`),
            detail: ui('电脑原有的即时存档会保留备份。', 'The original PC snapshot is kept as a backup.'),
            buttons: [ui('取消', 'Cancel'), ui('覆盖', 'Replace')],
            defaultId: 0, cancelId: 0,
          });
          if (result.response !== 1) return false;
        }
        const applied = await session.installSyncedState(romPath, slot, incoming, bytes);
        if (applied) send('notice', { key: 'save.stateSyncComplete' });
        return applied;
      } });
    }
    const { romPath, bytes } = await session.snapshotBatteryForSync();
    const rom = saveDigest(await fs.readFile(romPath));
    if (session.currentRomPath !== romPath) throw new Error('The selected game changed');
    return saveSync.start({ direction, rom, bytes, receive: async (incoming, base) => {
      if (session.currentRomPath !== romPath || saveDigest(await fs.readFile(romPath)) !== rom) return false;
      const install = async () => {
        const applied = await session.installSyncedBattery(romPath, incoming, bytes);
        if (applied) send('notice', { key: 'save.syncComplete' });
        return applied;
      };
      if (!bytes || bytes.equals(incoming) || saveDigest(bytes) === base) {
        return install();
      }
      const window = win;
      if (!window || window.isDestroyed()) return false;
      const result = await dialog.showMessageBox(window, {
        type: 'warning',
        message: ui('电脑和手机的存档不同', 'The saves on your PC and phone differ'),
        detail: ui('应用手机存档会关闭当前游戏，并备份电脑上的存档。应用后请重新打开游戏。', 'Applying the phone save closes the current game and backs up your PC save. Open the game again after applying.'),
        buttons: [ui('保留电脑存档', 'Keep PC save'), ui('使用手机存档', 'Use phone save')],
        defaultId: 0, cancelId: 0,
      });
      return result.response === 1 && install();
    } });
  });
  ipcHandle('load-state', async (_event, slot: number) => session.loadState(slot));
  ipcHandle('has-quick-state', async () => session.hasQuickState());
  ipcHandle('save-quick-state', async (_event, romPath: unknown) => session.saveQuickState(asPath(romPath)));
  ipcHandle('load-quick-state', async (_event, romPath: unknown) => session.loadQuickState(asPath(romPath)));
  ipcHandle('list-states', async () => session.listStates());
  ipcHandle('export-state', async (e: IpcMainInvokeEvent, slot: number): Promise<boolean> => {
    assertTrusted(e);
    const src = session.getStateFile(slot);
    if (!win || !src) return false;
    try { await fs.access(src); } catch { return false; }
    const result = await dialog.showSaveDialog(win, {
      title: ui(`导出即时存档 ${slot}`, `Export save slot ${slot}`),
      defaultPath: `slot${slot}.ss0`,
      filters: [{ name: 'mGBA', extensions: ['ss0'] }],
    });
    if (result.canceled || !result.filePath) return false;
    try { await fs.copyFile(src, result.filePath); return true; } catch { return false; }
  });
  ipcHandle('import-state', async (e: IpcMainInvokeEvent, slot: number): Promise<boolean | null> => {
    assertTrusted(e);
    const owner = win;
    if (!owner || !isValidSlot(slot)) return false;
    return session.importState(slot, async () => {
      const result = await dialog.showOpenDialog(owner, {
        title: ui(`导入到存档槽 ${slot}`, `Import into save slot ${slot}`),
        filters: [{ name: 'mGBA', extensions: ['ss0'] }],
        properties: ['openFile'],
      });
      return result.canceled ? null : result.filePaths[0] ?? null;
    }, async () => {
      if (owner.isDestroyed()) return false;
      const { response } = await dialog.showMessageBox(owner, {
        type: 'warning',
        message: ui(`用导入文件覆盖存档槽 ${slot}？`, `Overwrite save slot ${slot} with the imported file?`),
        detail: ui('覆盖后无法恢复原来的即时存档。', 'The current save in this slot will be replaced.'),
        buttons: [ui('取消', 'Cancel'), ui('覆盖', 'Overwrite')],
        defaultId: 0,
        cancelId: 0,
        noLink: true,
      });
      return response === 1;
    });
  });
  ipcHandle('export-sram', async () => session.exportSram());
  // 渲染层不能直接下载文件：导出统一由主进程弹原生对话框写盘
  ipcHandle('save-sram', async (e: IpcMainInvokeEvent): Promise<boolean> => {
    assertTrusted(e);
    if (!win) return false;
    const b64 = await session.exportSram();
    if (!b64) return false;
    const result = await dialog.showSaveDialog(win, {
      title: ui('导出 SRAM', 'Export SRAM'),
      defaultPath: 'gba-studio-sram.sav',
      filters: [{ name: 'SRAM', extensions: ['sav'] }],
    });
    if (result.canceled || !result.filePath) return false;
    try { await fs.writeFile(result.filePath, Buffer.from(b64, 'base64')); return true; } catch { return false; }
  });

  // ---------- 调试 ----------
  ipcHandle('read-memory', async (e: IpcMainInvokeEvent, address: number) => { assertTrusted(e); return session.readMemory(asInt(address, 0, 0x0FFFFFFF)); });
  ipcHandle('write-memory', async (e: IpcMainInvokeEvent, address: number, value: number) => {
    assertTrusted(e);
    return session.writeMemory(asInt(address, 0, 0x0FFFFFFF), asInt(value, 0, 0xFF));
  });

  // ---------- 金手指 ----------
  ipcHandle('list-cheats', async () => session.listCheats());
  ipcHandle('add-cheat', async (e: IpcMainInvokeEvent, cheat: CheatInput) => {
    assertTrusted(e);
    if (!cheat || typeof cheat !== 'object') throw new Error('参数不是金手指规则');
    return session.addCheat(cheat);
  });
  ipcHandle('update-cheat', async (e: IpcMainInvokeEvent, id: number, patch: CheatPatch) => {
    assertTrusted(e);
    if (!patch || typeof patch !== 'object') throw new Error('参数不是金手指补丁');
    return session.updateCheat(asInt(id, 1, Number.MAX_SAFE_INTEGER), patch);
  });
  ipcHandle('remove-cheat', async (e: IpcMainInvokeEvent, id: number) => { assertTrusted(e); return session.removeCheat(asInt(id, 1, Number.MAX_SAFE_INTEGER)); });

  // ---------- 设置 ----------
  ipcHandle('get-settings', async () => settings);
  ipcHandle('set-settings', async (e: IpcMainInvokeEvent, patch: Partial<AppSettings>) => {
    assertTrusted(e);
    if (!patch || typeof patch !== 'object') throw new Error('参数不是设置补丁');
    settings = sanitizeSettings({
      ...settings,
      ...patch,
      // 键位整体替换：只留补丁里的那些键。合并会把用户删掉的旧键位又带回来，
      // 改完键按老键位照样能触发。
      keyMap: patch.keyMap ?? settings.keyMap,
    });
    await config.saveSettings(settings);
    // 改主题要立刻作用到 nativeTheme：窗口底色、系统原生控件都跟着它走，
    // 深浅色真的变了会触发 updated 事件，再经 theme-changed 通知界面
    if (patch.theme !== undefined) applyThemeMode(settings.theme);
    if (patch.muted !== undefined) session.setAudio(!settings.muted);
    if (patch.speed !== undefined) session.setSpeed(settings.speed);
    send('settings-changed', settings);
    return settings;
  });
  ipcHandle('get-data-dir', async () => ({ path: paths.dataDir }));

  // ---------- 主题 ----------
  // 界面拿不到系统深浅色偏好（沙箱里没有原生能力），只能问主进程；
  // 之后的切换通过 theme-changed 事件推回去
  ipcHandle('get-theme', async () => themeState());

  // ---------- 更新 ----------
  // 手动检查不受“启动时检查”开关影响
  ipcHandle('check-updates', async (): Promise<UpdateState> => {
    // 结果统一通过 update-state 广播，界面无论从按钮还是脚本触发都能反映状态
    const unavailable = (): UpdateState => {
      const state: UpdateState = { status: 'unavailable' };
      send('update-state', state);
      return state;
    };
    if (!app.isPackaged) return unavailable();
    try { await fs.access(updateYmlPath()); } catch { return unavailable(); }
    try {
      await autoUpdater.checkForUpdates();
      return { status: 'checking' };
    } catch (err) {
      log.error('update check failed', err);
      return { status: 'error', error: errorText(err) };
    }
  });
  ipcHandle('get-app-info', async () => ({ version: APP_VERSION, name: 'GBA Studio' }));

  // ---------- 窗口 ----------
  ipcOn('win-min', () => win?.minimize());
  ipcOn('win-max', () => { if (win?.isMaximized()) win.unmaximize(); else win?.maximize(); });
  ipcOn('win-close', () => win?.close());
  // 不带参数时只回报当前状态，e2e 用它确认窗口真的进了系统全屏
  ipcHandle('win-fullscreen', async (_event, on?: unknown): Promise<boolean> => {
    if (typeof on !== 'boolean') return win?.isFullScreen() ?? false;
    return applyWindowFullScreen(on);
  });
}

/**
 * 无边框窗口不显示菜单栏，这里只是借用应用菜单注册快捷键。
 * 游戏按键以及暂停 / 步进 / 重置的快捷键由渲染层处理，因为只有渲染层知道焦点是否在输入框里。
 */
function registerMenu(): void {
  Menu.setApplicationMenu(Menu.buildFromTemplate([
    { label: '文件', submenu: [
      { label: '打开 ROM...', accelerator: 'Ctrl+O', click: () => send('menu-open', null) },
      { type: 'separator' },
      { label: '退出', accelerator: 'Ctrl+Q', click: () => app.quit() },
    ]},
    { label: '视图', submenu: [
    { label: '全屏', accelerator: FIXED_SHORTCUTS.fullscreen, click: () => { void applyWindowFullScreen(!(win?.isFullScreen() ?? false)); } },
    { label: '开发者工具', accelerator: FIXED_SHORTCUTS.devTools, click: () => win?.webContents.toggleDevTools() },
    ]},
  ]));
}

function setupAutoUpdater(): void {
  // 发现新版本后在后台下载，退出时自动安装
  autoUpdater.autoDownload = true;
  autoUpdater.autoInstallOnAppQuit = true;
  autoUpdater.on('checking-for-update', () => send('update-state', { status: 'checking' } satisfies UpdateState));
  autoUpdater.on('update-available', (info) => send('update-state', { status: 'available', version: info.version } satisfies UpdateState));
  autoUpdater.on('update-not-available', () => send('update-state', { status: 'not-available' } satisfies UpdateState));
  autoUpdater.on('download-progress', (p) => send('update-state', { status: 'downloading', percent: p.percent } satisfies UpdateState));
  autoUpdater.on('update-downloaded', (info) => {
    send('update-state', { status: 'downloaded', version: info.version } satisfies UpdateState);
  });
  autoUpdater.on('error', (err) => send('update-state', { status: 'error', error: errorText(err) } satisfies UpdateState));
}

// 全局错误边界：避免未捕获异常导致静默崩溃
process.on('uncaughtException', (err) => {
  log?.error('uncaughtException', err);
  // 主进程状态未知时继续跑会越写越坏：先落一次电池存档，再关掉会话并让界面显示错误
  try { send('playback-error', `main process error: ${errorText(err)}`); } catch { /* 窗口可能已销毁 */ }
  void session?.close(false, true, true).catch(() => { /* 关闭失败也拦不住，至少日志里有记录 */ });
});
process.on('unhandledRejection', (reason) => log?.error('unhandledRejection', reason));

// 单实例：两个进程同时操作同一份存档目录会互相覆盖电池存档
const gotTheLock = app.requestSingleInstanceLock();
if (!gotTheLock) {
  app.quit();
} else {
  app.on('second-instance', () => {
    if (!win) return;
    if (win.isMinimized()) win.restore();
    win.show();
    win.focus();
  });
  app.whenReady().then(async () => {
    paths = new PathService(app.getPath('userData'));
    saveSync = new SaveSync(paths.dataDir);
    paths.ensureDirs();
    log = new LogService(paths);
    log.init();
    config = new ConfigService(paths);
    config.setReporter(log);
    settings = await config.loadSettings();
    // 必须赶在创建窗口之前：窗口底色和 nativeTheme 的初值都依赖它
    applyThemeMode(settings.theme);
    session = new EmulatorSession(paths, config, log, (channel, payload) => {
      if (channel === 'rom-opened') invalidateRomScan();
      send(channel, payload);
    }, (msg) => {
      send('playback-error', msg);
    });

    registerIpc();
    registerMenu();
    setupAutoUpdater();
    createWindow();

    // 静默检查更新（仅 NSIS 安装版带 app-update.yml）
    if (settings.checkUpdates && app.isPackaged) {
      try {
        await fs.access(updateYmlPath());
        setTimeout(() => { void autoUpdater.checkForUpdates().catch(() => {}); }, 3000);
      } catch { /* 无更新清单则跳过 */ }
    }
  });
}

/**
 * 统一的退出流程：写电池存档 → 关会话 → 冲刷日志 → 清理中转目录。
 * 之前 window-all-closed 与 before-quit 各关一次，两次 close 并发写同一个 .sav。
 */
function shutdown(): Promise<void> {
  if (!shuttingDown) {
    shuttingDown = (async () => {
      try { await session?.close(); } catch (err) { log?.error('session close failed', err); }
      try { await log?.flush(); } catch { /* 日志冲刷失败不阻塞退出 */ }
      paths?.cleanupStaging();
    })();
  }
  return shuttingDown;
}

app.on('window-all-closed', () => {
  void shutdown().finally(() => {
    if (process.platform !== 'darwin') app.quit();
  });
});

app.on('before-quit', (e) => {
  if (isQuitting) return;
  e.preventDefault();
  isQuitting = true;
  void shutdown().finally(() => app.quit());
});
