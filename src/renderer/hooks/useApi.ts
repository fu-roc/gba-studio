import type { ToolApi } from '../../shared/types';

/** preload 注入的 API 单例。类型转换仅在启动时执行一次。 */
export const api = (window as unknown as { api: ToolApi }).api;
