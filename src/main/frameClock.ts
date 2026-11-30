/** GBA 刷新率（Hz）。59.7275 是 mGBA 使用的精确值 */
export const GBA_FPS = 59.7275;
/** 每帧的目标间隔（毫秒） */
export const FRAME_MS = 1000 / GBA_FPS;
/** 落后超过这么多毫秒就重新对齐时钟，避免窗口挂起后补帧风暴 */
const MAX_CATCHUP_MS = 250;

/**
 * 帧时钟：按理论时间累加下一帧的起点，而不是「上一帧耗时 + 固定间隔」。
 * setTimeout 的实际触发时间总比设定值晚一点，逐帧重算会把这点抖动不断累积，
 * 长时间运行后帧率明显偏低；累加式调度则让抖动相互抵消。
 */
export class FrameClock {
  private nextAt = 0;

  constructor(private readonly frameMs: number = FRAME_MS) {}

  /** 会话开始 / 暂停恢复时调用，把时钟对齐到当前时刻 */
  reset(now: number): void {
    this.nextAt = now;
  }

  /** 推进一帧，返回距离下一帧起点还应等待的毫秒数（>= 0） */
  advance(now: number): number {
    if (!this.nextAt) this.nextAt = now;
    this.nextAt += this.frameMs;
    if (this.nextAt < now - MAX_CATCHUP_MS) this.nextAt = now + this.frameMs;
    return Math.max(0, this.nextAt - now);
  }
}
