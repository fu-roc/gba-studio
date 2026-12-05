<h1 align="center">GBA Studio</h1>

<p align="center">
  <strong>适用于 Windows 的开源 Game Boy 模拟器</strong><br>
  Game Boy Advance · Game Boy · Game Boy Color
</p>

<p align="center">
  <a href="https://github.com/fu-roc/gba-studio/releases/download/v1.0.2/GBA-Studio-1.0.2-x64.exe">
    <img src="https://img.shields.io/badge/%E4%B8%8B%E8%BD%BD%20Windows%20x64%20%C2%B7%20v1.0.2-22523E?style=for-the-badge" alt="下载 GBA Studio v1.0.2 Windows x64 安装包">
  </a>
</p>

<p align="center">
  <a href="#快速开始">快速开始</a> ·
  <a href="https://github.com/fu-roc/gba-studio/releases/latest">查看最新发布</a> ·
  <a href="#android-与存档同步">Android 与存档同步</a>
</p>

<p align="center">
  <img src="docs/screenshot.png" width="960" alt="GBA Studio 游戏库，显示 GBA、Game Boy 和 Game Boy Color 示例条目以及收藏和搜索入口">
</p>

## 快速开始

1. 下载 Windows x64 的 `.exe` 安装包，运行安装向导。
2. 启动后点击「打开游戏」，选择你合法拥有的 `.gba`、`.gb` 或 `.gbc` 游戏文件。安装包仅包含模拟器。
3. 用方向键移动，<kbd>Z</kbd> 和 <kbd>X</kbd> 对应 A 和 B。键位可在「按键与画面」中修改。

当前安装包为未签名构建，Windows 可能显示 SmartScreen 提示。[签名与安装说明](docs/SIGNING.md)

## 游玩体验

| 功能 | 可用操作 |
| --- | --- |
| 游戏 | 在游戏库搜索和收藏游戏，可在启动时自动打开上次游玩的游戏 |
| 存档 | 独立快捷槽、8 个手动存档槽、导入和导出，覆盖已有手动槽位前确认 |
| 快进 | 最高 16× 快进，支持设置临时快进倍率和快进音量 |
| 操控 | 自定义键位，支持物理和虚拟手柄、全屏以及像素化 / 平滑滤镜 |

<details>
<summary>查看常用快捷键</summary>

| 操作 | 默认快捷键 |
| --- | --- |
| 快速存档 / 快速读档 | <kbd>F5</kbd> / <kbd>F8</kbd> |
| 暂停 / 继续 | 短按 <kbd>Space</kbd> |
| 临时快进 | 长按 <kbd>Space</kbd>，松开恢复原速 |
| 全屏 / 退出全屏 | <kbd>F11</kbd> / <kbd>Esc</kbd> |

</details>

## Android 与存档同步

Android 版支持横屏和竖屏，可分别调整触控按键布局。APK 可从源码构建。[Android 构建与安装说明](android/README.md)

在电脑和手机上使用同一份 GBA 游戏文件，连接同一 Wi-Fi 后，可从电脑的「游戏存档」发起扫码同步。两个方向均支持游戏内存档和即时存档槽。[游戏内存档同步](docs/USER_GUIDE.md#同步游戏内存档) · [即时存档同步](docs/USER_GUIDE.md#同步即时存档槽)

## 帮助与开发

[用户指南](docs/USER_GUIDE.md) · [提交问题](https://github.com/fu-roc/gba-studio/issues) · [开发指南](docs/CONTRIBUTING.md) · [发布流程](docs/RELEASE.md)

<details>
<summary>存档位置与旧便携版迁移</summary>

Windows 的存档和设置保存在 `%APPDATA%\GBA Studio`。从旧便携版迁移时，退出应用并备份两边的文件，再将旧版 `data/` 中需要的文件复制到该目录。请保留原 ROM 路径以便匹配存档。

</details>

<details>
<summary>从源码运行 Windows 版</summary>

需要 Windows 和 Node.js 22.12 或更高版本。在仓库根目录运行以下命令。

```powershell
npm ci
npm run build
npm start
```

</details>

GBA Studio 使用 MIT 许可证，模拟核心 mGBA 使用 MPL-2.0。[许可证](LICENSE)
