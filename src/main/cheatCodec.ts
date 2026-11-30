import type { CheatWidth } from '../shared/types.js';

/** 一条金手指规则要写入的连续字节（小端） */
export interface CheatWrite {
  address: number;
  bytes: number[];
}

export const CHEAT_MAX_ADDRESS = 0x100000000;

/** 位宽 → 字节数 */
export function cheatByteCount(width: CheatWidth): number {
  return width === 8 ? 1 : width === 16 ? 2 : 4;
}

/**
 * 把规则展开成「起始地址 + 按小端排列的字节」。
 * 模拟核心只提供 write8，16/32 位必须自己拆字节，这里统一处理，
 * 顺便把越界（地址 + 字节数越过 4GB 地址空间）的规则判为非法。
 */
export function cheatWrite(rule: { address: number; width: CheatWidth; value: number }): CheatWrite | null {
  const address = Number(rule.address) >>> 0;
  const count = cheatByteCount(rule.width);
  if (address + count > CHEAT_MAX_ADDRESS) return null;
  const value = Number(rule.value) >>> 0;
  const bytes: number[] = [];
  for (let i = 0; i < count; i++) bytes.push((value >>> (i * 8)) & 0xff);
  return { address, bytes };
}
