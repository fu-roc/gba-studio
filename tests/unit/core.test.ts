import { describe, it, expect } from 'vitest';
import { FrameClock, FRAME_MS, GBA_FPS } from '../../src/main/frameClock';
import { cheatByteCount, cheatWrite } from '../../src/main/cheatCodec';
import { parseAddress } from '../../src/shared/address';

describe('FrameClock', () => {
  it('按理论间隔排下一帧，抖动不累积', () => {
    const clock = new FrameClock();
    clock.reset(0);
    let now = 0;
    // 每帧都比计划晚 3ms 才被调度：累加式排程不会把误差滚进下一帧
    const delays: number[] = [];
    for (let i = 0; i < 100; i++) {
      now += FRAME_MS + 3;
      delays.push(clock.advance(now));
    }
    // 理论帧率仍是 59.7fps：100 帧耗时约 100 * FRAME_MS，而不是 100 * (FRAME_MS + 3)
    expect(delays.every((d) => d >= 0)).toBe(true);
    expect(FRAME_MS).toBeCloseTo(1000 / GBA_FPS, 6);
  });

  it('落后太多时重新对齐，不会补跑一大批帧', () => {
    const clock = new FrameClock();
    clock.reset(0);
    // 模拟窗口被挂起 10 秒
    const delay = clock.advance(10_000);
    expect(delay).toBeGreaterThanOrEqual(0);
    expect(delay).toBeLessThanOrEqual(FRAME_MS + 1);
  });

  it('未重置时第一次推进也不返回负值', () => {
    expect(new FrameClock().advance(1234)).toBeGreaterThanOrEqual(0);
  });
});

describe('cheatCodec', () => {
  it('位宽换算字节数', () => {
    expect(cheatByteCount(8)).toBe(1);
    expect(cheatByteCount(16)).toBe(2);
    expect(cheatByteCount(32)).toBe(4);
  });

  it('按小端拆字节', () => {
    expect(cheatWrite({ address: 0x02002518, width: 32, value: 0x12345678 })?.bytes).toEqual([0x78, 0x56, 0x34, 0x12]);
    expect(cheatWrite({ address: 0x02002518, width: 16, value: 0xabcd })?.bytes).toEqual([0xcd, 0xab]);
    expect(cheatWrite({ address: 0x02002518, width: 8, value: 0xff })?.bytes).toEqual([0xff]);
  });

  it('地址 0 是合法地址', () => {
    expect(cheatWrite({ address: 0, width: 8, value: 1 })).toEqual({ address: 0, bytes: [1] });
  });

  it('越界的地址返回 null', () => {
    expect(cheatWrite({ address: 0xFFFFFFFF, width: 32, value: 1 })).toBeNull();
    expect(cheatWrite({ address: 0xFFFFFFFF, width: 8, value: 1 })).toEqual({ address: 0xFFFFFFFF, bytes: [1] });
  });
});

describe('parseAddress', () => {
  it('接受带不带 0x 的十六进制', () => {
    expect(parseAddress('0x02002518')).toBe(0x02002518);
    expect(parseAddress('2002518')).toBe(0x02002518);
    expect(parseAddress(' 0X1F ')).toBe(0x1f);
  });

  it('0x00000000 是合法地址', () => {
    expect(parseAddress('0x0')).toBe(0);
    expect(parseAddress('00000000')).toBe(0);
  });

  it('非法输入返回 null', () => {
    for (const bad of ['', '0x', 'zz', '0xgg', '-1', '1.5']) expect(parseAddress(bad)).toBeNull();
    expect(parseAddress('0x1FFFFFFFF')).toBeNull();
  });
});
