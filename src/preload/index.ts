import { contextBridge, ipcRenderer } from 'electron';
import type { ToolApi } from '../shared/types.js';

/** 支持取消订阅的事件包装 */
function on<T>(channel: string): (cb: (payload: T) => void) => () => void {
  return (cb: (payload: T) => void): (() => void) => {
    const listener = (_event: Electron.IpcRendererEvent, payload: T): void => cb(payload);
    ipcRenderer.on(channel, listener);
    return () => ipcRenderer.removeListener(channel, listener);
  };
}

const api: ToolApi = {
  onFrame: on('frame'),
  onAudio: on('audio'),
  onAudioReset: on('audio-reset'),
  onMemory: on('memory'),
  onRomOpened: on('rom-opened'),
  onEmuClosed: on('emu-closed'),
  onSpeed: on('speed'),
  onAudioState: on('audio-state'),
  onPlaybackError: on('playback-error'),
  onMenuOpen: on('menu-open'),
  onNotice: on('notice'),
  onWinMaximized: on('win-maximized'),
  onFullscreenChanged: on('fullscreen-changed'),
  onUpdateState: on('update-state'),
  onThemeChanged: on('theme-changed'),

  openRom: () => ipcRenderer.invoke('open-rom'),
  openPath: (p: string) => ipcRenderer.invoke('open-path', p),
  listRoms: () => ipcRenderer.invoke('list-roms'),
  setFavorite: (p: string, favorite: boolean) => ipcRenderer.invoke('set-favorite', p, favorite),
  getLaunchState: () => ipcRenderer.invoke('get-launch-state'),
  setOnboardingDone: () => ipcRenderer.invoke('set-onboarding-done'),

  hold: (buttons: string[]) => ipcRenderer.invoke('hold', buttons),
  release: (buttons: string[]) => ipcRenderer.invoke('release', buttons),
  press: (button: string, frames?: number) => ipcRenderer.invoke('press', button, frames),
  pause: () => ipcRenderer.invoke('pause'),
  pauseFrame: () => ipcRenderer.invoke('pause-frame'),
  frameCount: () => ipcRenderer.invoke('frame-count'),
  setSpeed: (v: number) => ipcRenderer.invoke('set-speed', v),
  setSpeedTemp: (v: number) => ipcRenderer.invoke('set-speed-temp', v),
  stepFrame: () => ipcRenderer.invoke('step-frame'),
  setAudio: (enabled: boolean) => ipcRenderer.invoke('set-audio', enabled),
  reset: () => ipcRenderer.invoke('reset'),
  screenshot: () => ipcRenderer.invoke('screenshot'),

  saveState: (slot: number) => ipcRenderer.invoke('save-state', slot),
  loadState: (slot: number) => ipcRenderer.invoke('load-state', slot),
  hasQuickState: () => ipcRenderer.invoke('has-quick-state'),
  saveQuickState: (romPath) => ipcRenderer.invoke('save-quick-state', romPath),
  loadQuickState: (romPath) => ipcRenderer.invoke('load-quick-state', romPath),
  listStates: () => ipcRenderer.invoke('list-states'),
  exportState: (slot: number) => ipcRenderer.invoke('export-state', slot),
  importState: (slot: number) => ipcRenderer.invoke('import-state', slot),
  exportSram: () => ipcRenderer.invoke('export-sram'),
  saveSram: () => ipcRenderer.invoke('save-sram'),
  startSaveSync: (direction, slot) => ipcRenderer.invoke('start-save-sync', direction, slot),
  getSaveSyncStatus: () => ipcRenderer.invoke('get-save-sync-status'),
  stopSaveSync: () => ipcRenderer.invoke('stop-save-sync'),

  readMemory: (address: number) => ipcRenderer.invoke('read-memory', address),
  writeMemory: (address: number, value: number) => ipcRenderer.invoke('write-memory', address, value),

  listCheats: () => ipcRenderer.invoke('list-cheats'),
  addCheat: (cheat) => ipcRenderer.invoke('add-cheat', cheat),
  updateCheat: (id: number, patch) => ipcRenderer.invoke('update-cheat', id, patch),
  removeCheat: (id: number) => ipcRenderer.invoke('remove-cheat', id),

  getSettings: () => ipcRenderer.invoke('get-settings'),
  setSettings: (patch) => ipcRenderer.invoke('set-settings', patch),
  getDataDir: () => ipcRenderer.invoke('get-data-dir'),
  getTheme: () => ipcRenderer.invoke('get-theme'),

  checkUpdates: () => ipcRenderer.invoke('check-updates'),
  getAppInfo: () => ipcRenderer.invoke('get-app-info'),

  winMin: () => ipcRenderer.send('win-min'),
  winMax: () => ipcRenderer.send('win-max'),
  winClose: () => ipcRenderer.send('win-close'),
  winSetFullscreen: (on?: boolean) => ipcRenderer.invoke('win-fullscreen', on),
};

contextBridge.exposeInMainWorld('api', api);
