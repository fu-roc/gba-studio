import type { StringKey, Lang } from '../i18n';

/** 每个 GBA 按键对应的文案 key（改键界面和说明面板共用，避免三处硬编码各写一遍） */
export const BUTTON_LABELS: Record<string, StringKey> = {
  UP: 'key.up', DOWN: 'key.down', LEFT: 'key.left', RIGHT: 'key.right',
  A: 'key.a', B: 'key.b', L: 'key.l', R: 'key.r', START: 'key.start', SELECT: 'key.select',
};

export const BUTTON_ORDER = ['UP', 'DOWN', 'LEFT', 'RIGHT', 'A', 'B', 'L', 'R', 'START', 'SELECT'];

const ARROWS: Record<string, string> = { Up: '↑', Down: '↓', Left: '←', Right: '→' };

const NAMED: Record<string, string> = {
  Space: 'Space', Enter: 'Enter', Backspace: '⌫', Tab: 'Tab', Escape: 'Esc',
  ShiftLeft: 'LShift', ShiftRight: 'RShift', ControlLeft: 'LCtrl', ControlRight: 'RCtrl',
  AltLeft: 'LAlt', AltRight: 'RAlt', CapsLock: 'Caps', Minus: '-', Equal: '=',
  Comma: ',', Period: '.', Slash: '/', Semicolon: ';', Quote: "'", Backquote: '`',
  BracketLeft: '[', BracketRight: ']', Backslash: '\\',
};

/** 键盘事件 code → 给人看的名字：KeyZ → Z，Digit1 → 1，ArrowUp → ↑ */
export function keyCodeLabel(code: string): string {
  if (!code) return '';
  if (code.startsWith('Key')) return code.slice(3);
  if (code.startsWith('Digit')) return code.slice(5);
  if (code.startsWith('Numpad')) return `Num${code.slice(6)}`;
  if (code.startsWith('Arrow')) return ARROWS[code.slice(5)] ?? code;
  return NAMED[code] ?? code;
}

/** 当前按键映射里绑到某个手柄按钮的键；多键用「 / 」连接，没绑返回破折号 */
export function buttonKeyLabel(keyMap: Record<string, string>, button: string): string {
  const codes = Object.keys(keyMap).filter((code) => keyMap[code] === button);
  if (!codes.length) return '—';
  return codes.map(keyCodeLabel).join(' / ');
}

/** 组合键提示（暂停 / 单帧 / 重置）不参与改键，固定文案 */
export function shortcutLabel(codes: string[]): string {
  return codes.map(keyCodeLabel).join(' / ');
}

void (0 as unknown as Lang);
