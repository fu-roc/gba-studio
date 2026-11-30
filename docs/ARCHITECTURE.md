# 架构说明

## 总览

```
GBA Studio
├── 主进程 (src/main/)        Electron 主进程，仿真核心 + 服务层 + IPC
│   ├── EmulatorSession       会话封装：帧循环、音频、输入、存档、金手指
│   ├── ConfigService         设置 / 启动状态 / 金手指规则持久化
│   ├── LogService            本地日志落盘（零联网）
│   ├── PathService           双模式数据位置 + ASCII 路径
│   └── index.ts              窗口、菜单、IPC 注册、更新、生命周期
├── 预加载 (src/preload/)      contextBridge 暴露带类型的 window.api
├── 渲染层 (src/renderer/)     React + Vite，组件化 UI + 双语 + hooks
└── 共享类型 (src/shared/)     IPC 契约与数据结构的单一来源
```

## 关键设计决策

### 核心会话化（EmulatorSession）
旧版本把所有状态放在模块级裸变量里，并发打开 ROM 会互相干扰。新版本把每个会话封装成 `EmulatorSession`，用 token 机制保证异步操作（帧循环、音频回调、内存轮询、金手指）在会话切换后立即失效。退出时显式 flush 电池存档。

### 帧循环
保留已验证的 `Mgba.load()` + 自建 `setTimeout` 循环 + `screen.frame()` 路径：
- 用累加式帧时钟排帧（`FrameClock`）：每帧把目标时刻推进一个理论帧间隔，`setTimeout` 的抖动不会累积成帧率漂移；落后超过 250ms 时重新对齐，不补跑
- 每 16.7ms 推进 `speed` 帧，只把最后一帧送显
- 帧数据（`Uint8Array`）经 IPC 结构化克隆传给渲染进程，渲染层 `putImageData` 直绘；每帧一次拷贝，不是零拷贝
- 快进时丢弃音频，避免爆音和积压

### 双模式数据位置（PathService）
- **便携模式**：exe 同目录存在 `portable` 标记文件 → 数据写入 `data/`
- **安装模式**：数据写入 `%APPDATA%\GBA Studio`

所有写入路径（即时存档、电池存档、日志、配置）都在 ASCII 数据目录内。**原因**：node-mgba 的 Windows shim 用 ANSI 路径 API，中文路径下写文件会失败。电池存档用「游戏代码 + ROM 路径哈希」生成稳定的 ASCII 文件名，与 ROM 所在路径解耦。

### 错误边界与日志
- 主进程注册 `uncaughtException` / `unhandledRejection` 全局捕获，写本地日志；渲染层有 `ErrorBoundary`
- 打开 ROM / 设置等带结果的 IPC 返回 `{ ok, data | error }`；按键与内存接口返回裸值（`void` / `null` / `boolean`），由调用方按返回值判断
- IPC 入口统一校验来源（`assertTrusted`）与参数范围，渲染进程开了 `sandbox: true`
- `LogService` 异步攒批写 `%APPDATA%/logs/gba-studio.log`，按 2MB × 3 轮转，零联网

### 渲染层（React + Vite）
- 组件化拆分：TitleBar / Rail / Stage / StatusBar / 5 个面板 / Onboarding
- `useEmulator` hook 管理帧、音频、运行/速度状态
- `useGamepad` hook 轮询标准 Gamepad API（无手柄时休眠，靠 `gamepadconnected` 唤醒）
- 键盘 / 手柄 / 虚拟手柄的按下状态由 `useInput` 引用计数合并，同一按键多来源不会互相顶掉
- i18n context 提供中英双语，文案集中在 `i18n/translations.ts`
- 高级层（调试页）受 `settings.advancedMode` 控制

### 为什么禁用 asar
node-mgba 依赖 koffi（FFI）和 sharp（图像编码），二者都加载原生 `.node` 模块。在 asar 内这些原生模块加载失败（sharp 检测 asar 后复制到 temp 的机制在本环境失败）。为保证打包版可运行，`build.asar = false`，所有文件以普通目录打包。代价是安装目录文件较多，但换来原生模块的可靠运行。

### 自动更新
- 安装版（NSIS）通过 electron-updater + GitHub Releases 检查更新，仓库为 [fu-roc/gba-studio](https://github.com/fu-roc/gba-studio)
- 便携版没有 `app-update.yml`，自动跳过更新检查
- 发布流程见 [RELEASE.md](RELEASE.md)
- 检查更新受设置 `checkUpdates` 控制，可在设置页关闭

## 数据流

```
ROM 文件 ──读取──> EmulatorSession ──帧(Uint8Array)──> IPC ──> React Canvas
                        │
                        ├──音频(Int16 PCM)──> IPC ──> AudioContext
                        ├──内存轮询──> IPC ──> 调试面板
                        └──存档/金手指──> 数据目录(ASCII)
```

## 测试

- `tests/unit/`：Vitest 单测，覆盖 PathService、ConfigService 纯逻辑，以及并发写盘 / 金手指队列 / 电池存档队列
- `tests/e2e/verify.cjs`：CDP 驱动的端到端验证，27 项覆盖全部功能
- `tests/e2e/resume.cjs`：重启恢复链路验证
- `tests/e2e/verify-packaged.cjs`：打包版实测（ROM 加载 + 渲染）
