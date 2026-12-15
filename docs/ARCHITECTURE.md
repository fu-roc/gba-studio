# 架构说明

## 总览

```
GBA Studio
├── 主进程 (src/main/)        Electron 主进程，仿真核心 + 服务层 + IPC
│   ├── EmulatorSession       会话封装：帧循环、音频、输入、存档、金手指
│   ├── ConfigService         设置 / 启动状态 / 金手指规则持久化
│   ├── LogService            本地日志落盘（零联网）
│   ├── PathService           用户数据目录 + ASCII 中转路径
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
- 快进时继续输出音频，渲染层限制播放队列。暂停、静音、重置、读档和切换会话会清理已排程音源

### 数据目录与存档（PathService）

安装版的数据位于 `%APPDATA%\GBA Studio`。node-mgba 写入电池存档与即时存档时先用 ASCII 路径中转，再移入数据目录。导入即时存档时，独立模拟核心会先验证副本，覆盖占用槽位需要用户确认。

即时存档和电池存档沿用基于 ROM 路径的文件名。金手指也按 ROM 路径隔离，旧规则迁移后默认关闭，由玩家核对并重新启用。

### 错误边界与日志
- 主进程注册 `uncaughtException` / `unhandledRejection` 全局捕获，写本地日志；渲染层有 `ErrorBoundary`
- 打开 ROM / 设置等带结果的 IPC 返回 `{ ok, data | error }`；按键与内存接口返回裸值（`void` / `null` / `boolean`），由调用方按返回值判断
- IPC 入口统一校验来源（`assertTrusted`）与参数范围，渲染进程开了 `sandbox: true`
- `LogService` 异步攒批写 `%APPDATA%/GBA Studio/logs/gba-studio.log`，按 2MB × 3 轮转，零联网

### 渲染层（React + Vite）
- 界面分为游戏库、游玩、存档、按键与画面及设置。切换页面时保留游玩画布和模拟会话
- `useEmulator` hook 管理帧、音频、运行/速度状态
- `useGamepad` hook 轮询标准 Gamepad API（无手柄时休眠，靠 `gamepadconnected` 唤醒）
- 键盘 / 手柄 / 虚拟手柄的按下状态由 `useInput` 引用计数合并，同一按键多来源不会互相顶掉
- i18n context 提供中英双语，文案集中在 `i18n/translations.ts`
- 金手指、调试和游玩页的 FPS / 单帧工具受 `settings.advancedMode` 控制

### 为什么禁用 asar
node-mgba 依赖 koffi（FFI）和 sharp（图像编码），二者都加载原生 `.node` 模块。在 asar 内这些原生模块加载失败（sharp 检测 asar 后复制到 temp 的机制在本环境失败）。为保证打包版可运行，`build.asar = false`，所有文件以普通目录打包。代价是安装目录文件较多，但换来原生模块的可靠运行。

### 自动更新
- 安装版（NSIS）通过 electron-updater + GitHub Releases 检查更新，仓库为 [fu-roc/gba-studio](https://github.com/fu-roc/gba-studio)
- 开发版跳过自动更新检查
- 发布流程见 [RELEASE.md](RELEASE.md)
- 检查更新受设置 `checkUpdates` 控制，可在设置页关闭

## 数据流

```
ROM 文件 ──读取──> EmulatorSession ──帧(Uint8Array)──> IPC ──> React Canvas
                        │
                        ├──音频(Int16 PCM)──> IPC ──> AudioContext
                        ├──内存轮询──> IPC ──> 调试面板
                        └──存档/金手指──> 用户数据目录
```

## 测试

- `tests/unit/`：Vitest 单测，覆盖 PathService、ConfigService 纯逻辑，以及并发写盘 / 金手指队列 / 电池存档队列
- `tests/e2e/verify.cjs`：CDP 驱动的桌面端到端验证
- `tests/e2e/resume.cjs`：重启恢复链路验证
- `tests/e2e/verify-packaged.cjs`：打包版实测（ROM 加载 + 渲染）
