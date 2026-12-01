# GBA Studio

一个精致的 GBA / GB / GBC 模拟器桌面应用。基于 Electron + React + node-mgba 构建，界面中英双语，支持安装版与便携版。

> **重要**：GBA Studio 不内置、不分发任何游戏 ROM。请只加载你拥有合法副本的游戏，或来自合法开源项目的 ROM。

![GBA Studio](docs/screenshot.png)

## 特性

- **模拟核心**：基于 mGBA（业界公认的高精度 GBA 模拟器），60fps 实时运行
- **画面**：GBA 主机风格外壳，1×–4× 缩放，像素化 / 平滑滤镜，2× PNG 截图，系统级全屏（F11 或按钮，Esc 退出，任务栏一并让开）
- **主题**：亮色 / 暗色两套配色，默认跟随系统深浅色，可在设置里手动锁定
- **音频**：模拟核心 PCM 通过 AudioContext 播放，支持音量与静音
- **控制**：键盘映射 + 屏幕虚拟手柄 + 标准 Gamepad API 物理手柄
- **速度**：1×–16× 快进，档位可在控制面板里自选；短按空格暂停 / 继续，长按空格临时提速（倍率可设）、松开即恢复。倍速时音频照常输出，暂停与单帧步进不受影响
- **存档**：8 个即时存档槽（存 / 读 / 导入 / 导出 `.ss0`），电池存档自动写回
- **金手指**：地址锁定器，任意地址 + 位宽（8/16/32 位）+ 数值持续写入
- **ROM 库**：自动扫描最近游玩目录，支持收藏置顶与最近游玩
- **体验**：首次引导（版权声明 → ROM 选择 → 键位速查）、自动恢复上次游戏、中英双语、本地日志、自动更新（安装版）
- **高级工具**：设置里开启后显示调试页（内存监视 / 读写 / SRAM 导出）——为后续 AI 自动操作预留的底层接口

## 安装

### 便携版（推荐先试）
1. 到 [Releases](https://github.com/fu-roc/gba-studio/releases) 下载 `GBA-Studio-1.0.1-Portable.exe`
2. 放到任意目录，双击运行
3. 首次运行会在 exe 旁生成 `data/` 目录

便携版把配置、存档、日志都写在 exe 同目录的 `data/`，换电脑时连同目录一起拷走即可。

### 安装版
下载 Releases 里的 NSIS 安装器，安装后可创建桌面和开始菜单快捷方式，并支持自动更新。安装版把数据写到 `%APPDATA%\GBA Studio`。

> Windows 会对未签名应用显示 SmartScreen 提示，点「更多信息 → 仍要运行」即可。详见 [签名说明](docs/SIGNING.md)。

## 使用

首次启动会显示三步引导：确认版权声明、选择 ROM、查看键位速查。之后启动会自动恢复上次游玩的游戏。

| 操作 | 默认按键 |
|---|---|
| 方向 | ↑ ↓ ← → |
| A / B | Z / X |
| L / R | A / S |
| START / SELECT | Enter / Backspace |
| 暂停 / 继续 | Space |
| 单帧步进 | N |
| 重置 | Ctrl + R |

游戏按键可以在「控制」面板里点按钮后按新键重新绑定，引导页的速查表会跟着变。

详细见 [用户指南](docs/USER_GUIDE.md)。

## 数据目录

应用自动采用两种模式之一（见 [架构说明](docs/ARCHITECTURE.md)）：

- **便携模式**：exe 同目录存在 `portable` 文件时，数据写入 exe 旁的 `data/`
- **安装模式**：数据写入 `%APPDATA%\GBA Studio`

目录下包含 `settings.json`（设置）、`launch.json`（最近游玩）、`cheats.json`（金手指）、`saves/`（存档）、`logs/`（日志）。

> 注：由于 node-mgba 的 Windows shim 使用 ANSI 路径 API，所有存档路径都在 ASCII 数据目录内，与 ROM 所在的（可能是中文的）路径解耦。

## 安卓版

手机端在同仓库的 `android/` 目录下，独立的 Compose + JNI 工程，复用同一份 mGBA 核心。界面中英双语，跟随系统语言或应用内切换；按键是浮在画面上的半透明拇指布局，不占用画面区域。

- 构建：`cd android && gradlew.bat :app:assembleArm64Debug`（真机）或 `:app:assembleEmulatorDebug`（模拟器，应用 ID 带 `.emulator` 后缀）
- 产物：`android/app/build/outputs/apk/arm64/debug/app-arm64-debug.apk`
- 设计、目录结构与验收记录见 [安卓设计](docs/ANDROID_DESIGN.md) 和 [安卓验收](android/docs/ACCEPTANCE.md)

## 开发

```bash
npm install
npm run build          # 编译主进程 + 构建渲染层
npm start              # 启动（自动清 ELECTRON_RUN_AS_NODE）
npm run dev:hot        # 开发模式：Vite dev server + Electron，改界面热更新
npm test               # Vitest 单元测试
npm run typecheck      # 主进程 + 渲染层类型检查
npm run lint           # ESLint（含 react-hooks 规则）
npm run verify         # 端到端验证（需工作区有绿宝石 ROM）
npm run dist           # 打包（输出到 release/）
```

打 tag 推送（`git tag v1.0.1 && git push --tags`）会触发 GitHub Actions 自动构建并发布到 Releases，安装版据此自动更新。详见 [发布流程](docs/RELEASE.md)。

技术栈：TypeScript + Electron 38 + React 18 + Vite 6 + node-mgba 0.3.2 + electron-updater + Vitest。

## 许可证

MIT（见 [LICENSE](LICENSE)）。本项目使用的 mGBA 核心为 MPL-2.0，详见 LICENSE 末尾说明。

## 致谢

- [mGBA](https://mgba.io/) — 高精度 GBA 模拟核心
- [node-mgba](https://github.com/ARISE-Foundation/node-mgba) — Node.js 绑定
