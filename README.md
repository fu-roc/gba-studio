# GBA Studio

GBA Studio 是一款开源的 Windows 模拟器，支持 **Game Boy Advance、Game Boy 和 Game Boy Color**。打开游戏文件即可开始游玩，随时保存进度，也能把 GBA 存档同步到 Android，在手机上接着玩。

[**下载 Windows x64 安装包（v1.0.2）**](https://github.com/fu-roc/gba-studio/releases/download/v1.0.2/GBA-Studio-1.0.2-x64.exe) · [查看最新发布](https://github.com/fu-roc/gba-studio/releases/latest) · [Android 版](#android-版)

![GBA Studio 的 Windows 游戏库，显示打开游戏、搜索、最近游玩和收藏入口](docs/screenshot.png)

## 安装后怎么玩

1. 运行下载的 `.exe` 安装包，按向导操作。
2. 打开 GBA Studio，点「打开游戏」，选择你的 `.gba`、`.gb` 或 `.gbc` 文件。请准备你合法拥有的游戏文件。
3. 用方向键移动，`Z` 是 A 键，`X` 是 B 键。

当前安装包尚未签名，Windows 可能显示 SmartScreen 提示。[查看签名说明](docs/SIGNING.md)

## 游玩功能

- **从游戏库继续玩**。按名称搜索、收藏常玩的游戏，或让应用启动时自动打开上次玩的游戏。
- **给关键时刻留一份存档**。快速槽和 8 个手动槽位各自独立。手动存档支持导入和导出，覆盖已有槽位前会询问确认。
- **加快重复的操作**。最高支持 16× 快进，可调整长按倍率和快进音量。
- **按自己的习惯游玩**。在「按键与画面」里重设键位或切换画面滤镜，也可以使用物理手柄和屏幕虚拟手柄。

| 常用操作 | 快捷键 |
| --- | --- |
| 快速存档 / 快速读档 | `F5` / `F8` |
| 暂停或继续 | 短按空格 |
| 临时快进 | 长按空格，松开恢复原速 |
| 进入 / 退出全屏 | `F11` / `Esc` |

[完整用户指南](docs/USER_GUIDE.md)

## Android 版

Android 版支持横竖屏和可自定义的触控布局，可从源码构建 APK。GitHub Releases 提供 Windows 安装包。[Android 构建与安装说明](android/README.md)

Windows 和 Android 连上同一 Wi-Fi 后，在电脑的「游戏存档」里选择同步方向，再用 Android 扫码。两台设备需要使用同一份 GBA 游戏文件。[同步游戏内存档](docs/USER_GUIDE.md#同步游戏内存档) · [同步即时存档槽](docs/USER_GUIDE.md#同步即时存档槽)

## 存档与反馈

Windows 存档和设置保存在 `%APPDATA%\GBA Studio`，安装版支持从 GitHub Releases 获取更新。若从旧便携版迁移，可退出应用并备份两边的文件，再将原 `data/` 中需要的文件复制到这个目录。迁移时请保留原 ROM 路径以便匹配存档。

使用中遇到问题，欢迎附上系统版本、应用版本和复现步骤提交反馈。[GitHub Issues](https://github.com/fu-roc/gba-studio/issues)

## 源码与许可证

桌面端使用 Electron、React 和 TypeScript，模拟核心由 mGBA 提供。项目采用 MIT 许可证，mGBA 采用 MPL-2.0。[开发指南](docs/CONTRIBUTING.md) · [发布流程](docs/RELEASE.md) · [许可证](LICENSE)
