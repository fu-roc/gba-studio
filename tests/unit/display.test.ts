import { describe, it, expect } from 'vitest';
import { fitScale } from '../../src/shared/display';

describe('fitScale', () => {
  it('放大时只取整数倍，像素画才不会糊', () => {
    // 1080p 的窗口放 GBA 的 240×160：6.75 倍，落到 6 倍
    expect(fitScale(240, 160, 1620, 1080)).toBe(6);
    expect(fitScale(240, 160, 480, 320)).toBe(2);
    // 差一点点不到 3 倍，只能给 2 倍，否则画面会超出窗口
    expect(fitScale(240, 160, 719, 479)).toBe(2);
  });

  it('装不下时保留小数，按短边缩到刚好放得下', () => {
    expect(fitScale(240, 160, 120, 80)).toBe(0.5);
    expect(fitScale(1000, 500, 500, 500)).toBe(0.5);
  });

  it('可用区域或画面尺寸不合法时退回 1 倍', () => {
    expect(fitScale(0, 0, 800, 600)).toBe(1);
    expect(fitScale(240, 160, 0, 0)).toBe(1);
    expect(fitScale(240, 160, Number.POSITIVE_INFINITY, Number.POSITIVE_INFINITY)).toBe(1);
  });
});
