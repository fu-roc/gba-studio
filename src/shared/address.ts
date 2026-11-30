/** 地址一律按十六进制解析（带不带 0x 都行）；非法输入返回 null。地址 0x00000000 是合法地址 */
export function parseAddress(input: string): number | null {
  const hex = String(input).trim().replace(/^0x/i, '');
  if (!/^[0-9a-f]+$/i.test(hex)) return null;
  const value = Number.parseInt(hex, 16);
  return Number.isSafeInteger(value) && value <= 0xFFFFFFFF ? value : null;
}
