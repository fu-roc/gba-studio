import { useEffect, useRef } from 'react';
import type { ToolApi } from '../../shared/types';
import { holdButton, releaseButton, releaseSource } from './useInput';

/** 标准 Gamepad API → GBA 按键映射 */
const BUTTON_MAP: Record<number, string> = {
  0: 'A',      // A / Cross
  1: 'B',      // B / Circle
  2: 'SELECT', // Back / Share
  3: 'START',  // Start / Options
  12: 'UP',
  13: 'DOWN',
  14: 'LEFT',
  15: 'RIGHT',
  4: 'L',      // LB / L1
  5: 'R',      // RB / R1
};

/** 摇杆推过这个幅度视为按下方向键 */
const AXIS_THRESHOLD = 0.5;

/**
 * 物理手柄轮询。每帧比较按键状态，按下 / 松开走引用计数（见 useInput）。
 * 没有手柄连接时不轮询，等 gamepadconnected 事件再启动。
 */
export function useGamepad(_api: ToolApi, enabled: boolean): void {
  const pressedRef = useRef<Set<string>>(new Set());
  const enabledRef = useRef(enabled);
  enabledRef.current = enabled;

  useEffect(() => {
    let raf = 0;
    let watching = false;

    const releaseAll = (): void => {
      releaseSource('gamepad');
      pressedRef.current = new Set();
    };

    const poll = (): void => {
      const wasPressed = pressedRef.current;
      const nowPressed = new Set<string>();
      if (enabledRef.current && typeof navigator.getGamepads === 'function') {
        const pad = Array.from(navigator.getGamepads()).find((p): p is Gamepad => p !== null && p.connected);
        if (pad) {
          for (const [idx, button] of Object.entries(BUTTON_MAP)) {
            if (pad.buttons[Number(idx)]?.pressed) nowPressed.add(button);
          }
          // 左摇杆也能控制方向
          const [axisX = 0, axisY = 0] = pad.axes;
          if (axisY < -AXIS_THRESHOLD) nowPressed.add('UP');
          if (axisY > AXIS_THRESHOLD) nowPressed.add('DOWN');
          if (axisX < -AXIS_THRESHOLD) nowPressed.add('LEFT');
          if (axisX > AXIS_THRESHOLD) nowPressed.add('RIGHT');
        }
      }
      for (const button of nowPressed) {
        if (!wasPressed.has(button)) holdButton(button, 'gamepad');
      }
      for (const button of wasPressed) {
        if (!nowPressed.has(button)) releaseButton(button, 'gamepad');
      }
      pressedRef.current = nowPressed;
      raf = requestAnimationFrame(poll);
    };

    const start = (): void => {
      if (watching) return;
      watching = true;
      raf = requestAnimationFrame(poll);
    };
    const stop = (): void => {
      watching = false;
      if (raf) cancelAnimationFrame(raf);
      raf = 0;
      releaseAll();
    };

    // 没有手柄时不必每帧轮询：等浏览器通知有手柄接入再开始
    const onConnected = (): void => start();
    const onDisconnected = (): void => {
      const anyLeft = Array.from(navigator.getGamepads()).some((p) => p?.connected);
      if (!anyLeft) stop();
    };
    window.addEventListener('gamepadconnected', onConnected);
    window.addEventListener('gamepaddisconnected', onDisconnected);
    if (Array.from(navigator.getGamepads?.() ?? []).some((p) => p?.connected)) start();

    return () => {
      window.removeEventListener('gamepadconnected', onConnected);
      window.removeEventListener('gamepaddisconnected', onDisconnected);
      stop();
    };
  }, []);
}
