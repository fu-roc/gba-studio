/** 模拟器加载后回传给渲染层的游戏元信息 */
export interface RomInfo {
  title: string;
  platform: string;
  model: string;
  gameCode: string;
  romSize: number;
  width: number;
  height: number;
  romPath: string;
  savPath: string;
}

export interface OpenResult extends RomInfo {
  ok: true;
}
export interface ErrorResult {
  ok: false;
  error: string;
}
export type OpenResponse = OpenResult | ErrorResult | null;

/** 扫描到的 ROM 条目 */
export interface RomEntry {
  name: string;
  path: string;
  size: number;
  mtime: number;
  /** 是否收藏 */
  favorite: boolean;
  /** 上次游玩时间 */
  lastPlayed: number;
}

/** 每帧画面数据 */
export interface FramePacket {
  buffer: Uint8Array;
  width: number;
  height: number;
  strideBytes: number;
  frameIndex: number;
  frameCounter: number;
}

/** 音频块（Int16 立体声 PCM） */
export interface AudioPacket {
  buffer: Uint8Array;
  sampleRate: number;
  sampleFrames: number;
  frameIndex: number;
  pts: number;
}

/** 内存监视值 */
export interface MemoryReads {
  playerX: number | null;
  playerY: number | null;
  mapId: number | null;
  battleStatus: number | null;
}
export interface MemoryPacket {
  gameCode: string;
  reads: MemoryReads;
  /** 当前游戏是否有内存监视地址配置；false 时 reads 全为 null */
  supported: boolean;
  frameCounter: number;
}

/** 即时存档槽信息 */
export interface SlotInfo {
  slot: number;
  size: number;
  mtime: number;
}

/** 金手指规则按 ROM 路径隔离，旧规则可能只有 gameCode。 */
export type CheatWidth = 8 | 16 | 32;
export interface CheatRule {
  id: number;
  label: string;
  address: number;
  width: CheatWidth;
  value: number;
  enabled: boolean;
  gameCode?: string;
  romPath?: string;
}
export type CheatInput = Omit<CheatRule, 'id' | 'gameCode' | 'romPath'>;
export type CheatPatch = Partial<CheatInput>;

/** 主题模式：system 跟随系统深浅色，light / dark 手动锁死 */
export type ThemeMode = 'system' | 'light' | 'dark';

/** 当前生效的主题：mode 是用户的选择，dark 是解析出来的实际外观 */
export interface ThemeState {
  mode: ThemeMode;
  dark: boolean;
}

/** 用户设置（持久化） */
export interface AppSettings {
  language: 'zh-CN' | 'en-US';
  volume: number;
  fastForwardVolume: number;
  muteHighSpeed: boolean;
  muted: boolean;
  speed: number;
  /** 长按空格的临时倍速（1–16 的整数），松开空格立刻恢复原来的速度 */
  boostSpeed: number;
  /** 倍速档位：工具条和控制面板里的快进按钮用哪几档（1–16 的整数，升序） */
  speedPresets: number[];
  zoom: number;
  filter: 'pixelated' | 'smooth';
  theme: ThemeMode;
  advancedMode: boolean;
  autoResume: boolean;
  checkUpdates: boolean;
  gamepadEnabled: boolean;
  keyMap: Record<string, string>;
}

export const DEFAULT_SETTINGS: AppSettings = {
  language: 'zh-CN',
  volume: 0.7,
  fastForwardVolume: 0.5,
  muteHighSpeed: true,
  muted: false,
  speed: 1,
  boostSpeed: 8,
  speedPresets: [1, 2, 4, 8, 16],
  zoom: 2,
  filter: 'pixelated',
  theme: 'system',
  advancedMode: false,
  autoResume: true,
  checkUpdates: true,
  gamepadEnabled: true,
  keyMap: {
    ArrowUp: 'UP', ArrowDown: 'DOWN', ArrowLeft: 'LEFT', ArrowRight: 'RIGHT',
    KeyZ: 'A', KeyX: 'B', KeyA: 'L', KeyS: 'R', Enter: 'START', Backspace: 'SELECT',
  },
};

/** ROM 库条目（含收藏/最近游玩） */
export interface LibraryRom {
  path: string;
  name: string;
  favorite: boolean;
  lastPlayed: number;
  seenAt: number;
}

/** 启动状态 */
export interface LaunchState {
  onboardingDone: boolean;
  lastRomPath: string | null;
  library: LibraryRom[];
}

/** 更新状态。unavailable：开发版或缺少更新清单。 */
export interface UpdateState {
  status: 'idle' | 'checking' | 'available' | 'not-available' | 'downloading' | 'downloaded' | 'error' | 'unavailable';
  version?: string;
  percent?: number;
  error?: string;
}

/** 主进程主动发给界面的提示；取值是渲染层 i18n 的 key */
export type NoticeKey = 'save.batteryImported' | 'save.batteryCorrupt' | 'save.writeFail' | 'cheat.migrated' | 'cheat.writeFail';

/** 渲染层通过 preload 暴露的 API */
export type SaveSyncDirection = 'phone' | 'desktop';
export type SaveSyncStatus =
  | { state: 'waiting'; direction: SaveSyncDirection; slot?: number; endpoints: { name: string; code: string }[] }
  | { state: 'idle' | 'complete' | 'error' | 'missing' | 'no-network' | 'expired' };

export interface ToolApi {
  startSaveSync(direction: SaveSyncDirection, slot?: number): Promise<SaveSyncStatus>;
  getSaveSyncStatus(): Promise<SaveSyncStatus>;
  stopSaveSync(): Promise<void>;
  // 事件订阅
  onFrame(cb: (p: FramePacket) => void): () => void;
  onAudio(cb: (p: AudioPacket) => void): () => void;
  onAudioReset(cb: (p: null) => void): () => void;
  onMemory(cb: (p: MemoryPacket) => void): () => void;
  onRomOpened(cb: (p: RomInfo) => void): () => void;
  onEmuClosed(cb: (p: null) => void): () => void;
  onSpeed(cb: (p: { speed: number }) => void): () => void;
  onAudioState(cb: (p: { enabled: boolean }) => void): () => void;
  onPlaybackError(cb: (p: string) => void): () => void;
  onMenuOpen(cb: (p: unknown) => void): () => void;
  onNotice(cb: (p: { key: NoticeKey }) => void): () => void;
  onWinMaximized(cb: (p: boolean) => void): () => void;
  onUpdateState(cb: (p: UpdateState) => void): () => void;

  // ROM 控制
  openRom(): Promise<OpenResponse>;
  openPath(p: string): Promise<OpenResponse>;
  listRoms(): Promise<RomEntry[]>;
  setFavorite(p: string, favorite: boolean): Promise<boolean>;
  getLaunchState(): Promise<LaunchState>;
  setOnboardingDone(): Promise<boolean>;

  // 仿真控制
  hold(buttons: string[]): Promise<void>;
  release(buttons: string[]): Promise<void>;
  press(button: string, frames?: number): Promise<void>;
  pause(): Promise<boolean>;
  /** 暂停并返回暂停那一刻的帧数（在途帧已落地），渲染层据此对齐界面帧数 */
  pauseFrame(): Promise<number | null>;
  /** 读当前累计帧数（界面只显示 fps，这个接口给测试用） */
  frameCount(): Promise<number>;
  setSpeed(v: number): Promise<number>;
  /** 临时改速度、不写进设置：长按空格提速和松开恢复都走它，磁盘上的 speed 保持不变 */
  setSpeedTemp(v: number): Promise<number>;
  stepFrame(): Promise<number | null>;
  setAudio(enabled: boolean): Promise<boolean>;
  reset(): Promise<boolean>;
  screenshot(): Promise<string | null>;

  // 存档
  saveState(slot: number): Promise<boolean>;
  loadState(slot: number): Promise<boolean>;
  hasQuickState(): Promise<boolean>;
  saveQuickState(romPath: string): Promise<boolean>;
  loadQuickState(romPath: string): Promise<boolean>;
  listStates(): Promise<SlotInfo[]>;
  exportState(slot: number): Promise<boolean>;
  /** 取消文件选择或覆盖时返回 null。 */
  importState(slot: number): Promise<boolean | null>;
  exportSram(): Promise<string | null>;
  /** 弹原生保存对话框把 SRAM 写成 .sav；取消或未加载时返回 false */
  saveSram(): Promise<boolean>;

  // 调试（高级层）
  readMemory(address: number): Promise<number | null>;
  writeMemory(address: number, value: number): Promise<boolean>;

  // 金手指
  listCheats(): Promise<CheatRule[]>;
  addCheat(cheat: CheatInput): Promise<CheatRule>;
  updateCheat(id: number, patch: CheatPatch): Promise<CheatRule | null>;
  removeCheat(id: number): Promise<boolean>;

  // 设置
  getSettings(): Promise<AppSettings>;
  setSettings(patch: Partial<AppSettings>): Promise<AppSettings>;
  getDataDir(): Promise<{ path: string }>;

  // 更新与日志
  checkUpdates(): Promise<UpdateState>;
  getAppInfo(): Promise<{ version: string; name: string }>;

  // 主题
  getTheme(): Promise<ThemeState>;
  onThemeChanged(cb: (state: ThemeState) => void): () => void;

  // 窗口
  winMin(): void;
  winMax(): void;
  winClose(): void;
  /** 切到系统级全屏（任务栏一起让开）；不传参数只查询当前状态 */
  winSetFullscreen(on?: boolean): Promise<boolean>;
  onFullscreenChanged(cb: (on: boolean) => void): () => void;
}

declare global {
  interface Window {
    api: ToolApi;
  }
}
