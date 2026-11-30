/**
 * 画面在给定可用区域里能放大的倍数。
 * 放大时取整数倍：像素画只有整数倍缩放才是干净的，6.75 倍会糊；
 * 缩小时保留小数，避免画面比可用区域还大。
 */
export function fitScale(width: number, height: number, availWidth: number, availHeight: number): number {
  if (width <= 0 || height <= 0) return 1;
  const raw = Math.min(availWidth / width, availHeight / height);
  if (!Number.isFinite(raw) || raw <= 0) return 1;
  return raw >= 1 ? Math.floor(raw) : raw;
}
