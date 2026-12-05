export const FIXED_SHORTCUTS = {
  exitFullscreen: 'Escape',
  fullscreen: 'F11',
  devTools: 'F12',
  pauseOrBoost: 'Space',
  frameStep: 'KeyN',
  quickSave: 'F5',
  quickLoad: 'F8',
} as const;

const reservedCodes: ReadonlySet<string> = new Set(Object.values(FIXED_SHORTCUTS));

export function isReservedGameKey(code: string): boolean {
  return reservedCodes.has(code);
}
