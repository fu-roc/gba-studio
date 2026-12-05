# GBA Studio

一个精致的 GBA / GB / GBC 模拟器桌面应用。基于 Electron + React + node-mgba 构建，提供中英双语界面和 Windows x64 安装版。

> **重要**：GBA Studio 不内置、不分发任何游戏 ROM。请只加载你拥有合法副本的游戏，或来自合法开源项目的 ROM。

![GBA Studio](docs/screenshot.png)

## 特性

- **模拟核心**：基于 mGBA（业界公认的高精度 GBA 模拟器），60fps 实时运行
- **画面**：独立游玩页，支持 1×–4× 缩放、像素化 / 平滑滤镜、2× PNG 截图和系统级全屏（F11 进入，Esc 退出）
- **主题**：亮色 / 暗色两套配色，默认跟随系统深浅色，可在设置里手动锁定
- **音频**：模拟核心 PCM 通过 AudioContext 播放，支持音量与静音
- **控制**：键盘映射 + 屏幕虚拟手柄 + 标准 Gamepad API 物理手柄
- **速度**：1×–16× 快进，档位可在控制面板里自选；短按空格暂停 / 继续，长按空格临时提速（倍率可设）、松开即恢复。支持设置快进音频的播放上限
- **存档**：游玩页可快速存档（F5）和快速读档（F8），另有 8 个支持导入和导出 `.ss0` 的手动槽位，电池存档自动写回
- **金手指**：地址锁定器，任意地址 + 位宽（8/16/32 位）+ 数值持续写入
- **游戏库**：打开或继续游戏，按名称搜索，查看最近游玩和收藏
- **体验**：首次启动可打开游戏或先浏览游戏库，支持自动恢复上次游戏、中英双语、本地日志与自动更新
- **高级工具**：在设置里开启金手指和调试页，支持内存监视、读写与 SRAM 导出

## 安装

到 [Releases](https://github.com/fu-roc/gba-studio/releases) 下载最新版 `GBA-Studio-<版本>-x64.exe`。安装后可创建桌面和开始菜单快捷方式，并支持自动更新。

> Windows 会对未签名应用显示 SmartScreen 提示，点「更多信息 → 仍要运行」即可。详见 [签名说明](docs/SIGNING.md)。

## 使用

首次启动可直接打开游戏文件，也可先浏览游戏库。之后启动会自动恢复上次游玩的游戏，可在设置中关闭。

| 操作 | 默认按键 |
|---|---|
| 方向 | ↑ ↓ ← → |
| A / B | Z / X |
| L / R | A / S |
| START / SELECT | Enter / Backspace |
| 暂停 / 继续 | Space |
| 单帧步进 | N |
| 重置 | Ctrl + R |

可在「按键与画面」里重新绑定按键。游玩页下方会显示当前的常用键位。

详细见 [用户指南](docs/USER_GUIDE.md)。

## 数据目录

应用数据位于 `%APPDATA%\GBA Studio`，包含 `settings.json`（设置）、`launch.json`（最近游玩）、`cheats.json`（金手指）、`saves/`（存档）、`logs/`（日志）。

旧便携版如果曾在 EXE 旁生成 `data/`，可退出应用后将其中的配置和存档复制到安装版的数据目录。已有同名文件时先备份两份数据，再选择要保留的版本。存档按 ROM 路径匹配，迁移时请保留原 ROM 路径。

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

推送与 `package.json` 对应的版本标签会触发 GitHub Actions 构建安装包。安装版通过 GitHub Releases 获取更新。详见 [发布流程](docs/RELEASE.md)。

技术栈：TypeScript + Electron + React + Vite + node-mgba + electron-updater + Vitest。

## 许可证

MIT（见 [LICENSE](LICENSE)）。本项目使用的 mGBA 核心为 MPL-2.0，详见 LICENSE 末尾说明。

## 致谢

- [mGBA](https://mgba.io/) — 高精度 GBA 模拟核心
- [node-mgba](https://github.com/ARISE-Foundation/node-mgba) — Node.js 绑定
