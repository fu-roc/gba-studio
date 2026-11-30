import { api } from './useApi';

/** 输入来源：键盘、物理手柄、屏幕虚拟手柄 */
export type InputSource = 'keyboard' | 'gamepad' | 'pad';

/**
 * 每个按键当前被哪些来源按住。
 * 键盘和手柄共用同一套 hold / release，如果不做引用计数，
 * 手柄按住「右」时键盘松一次「右」就会把方向键释放掉。
 */
const holders = new Map<string, Set<InputSource>>();

/** 按下：只有第一个来源真正发 IPC */
export function holdButton(button: string, source: InputSource): void {
  let sources = holders.get(button);
  if (!sources) { sources = new Set(); holders.set(button, sources); }
  if (sources.has(source)) return;
  sources.add(source);
  if (sources.size === 1) void api.hold([button]);
}

/** 松开：最后一个来源松开时才真正发 IPC */
export function releaseButton(button: string, source: InputSource): void {
  const sources = holders.get(button);
  if (!sources || !sources.has(source)) return;
  sources.delete(source);
  if (!sources.size) {
    holders.delete(button);
    void api.release([button]);
  }
}

/** 一次性释放某个来源按住的所有键（失焦、手柄拔出、组件卸载） */
export function releaseSource(source: InputSource): void {
  for (const [button, sources] of [...holders]) {
    if (!sources.has(source)) continue;
    sources.delete(source);
    if (!sources.size) {
      holders.delete(button);
      void api.release([button]);
    }
  }
}

/** 会话关闭时清空全部记录，避免下一局带着上一局的按键状态 */
export function resetInputState(): void {
  holders.clear();
}
