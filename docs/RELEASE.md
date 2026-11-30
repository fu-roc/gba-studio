# 发布流程

## 自动发布（GitHub Actions，推荐）

`.github/workflows/release.yml` 会在推送 `v*` 标签时构建 Windows 安装版与便携版并发布到 Releases。

```bash
git tag v1.0.1
git push origin v1.0.1
```

> 该工作流文件需要仓库 token 具备 `workflow` 权限才能推送：
> `gh auth refresh -s workflow`，然后在浏览器里确认。

## 本地发布（CI 不可用时）

```bash
npm run dist:nsis        # 安装版 → release/GBA-Studio-<版本>-x64.exe
npm run dist:portable    # 便携版 → release/GBA-Studio-<版本>-Portable.exe
```

打包完成后手工建 Release：

```bash
gh release create v1.0.1 \
  "release/GBA-Studio-1.0.1-x64.exe" \
  "release/GBA-Studio-1.0.1-Portable.exe" \
  "release/GBA-Studio-1.0.1-x64.exe.blockmap" \
  "release/latest.yml" \
  --title "v1.0.1" --notes "变更说明"
```

`latest.yml` 必须一起上传，否则安装版检测不到更新。

## 版本号

`package.json` 的 `version` 是唯一版本源：主进程通过 `app.getVersion()` 读取，安装包与 `latest.yml` 都由它生成。发布前先改这里再打包。

## 打包注意

- 产物目录 `release/`，已在 `.gitignore` 中忽略
- 打包使用 `asar: false`，因为 node-mgba 的原生模块需要以真实文件形式存在
- 若 electron-builder 在 `winCodeSign` 缓存解压阶段报符号链接权限错误
  （`Cannot create symbolic link ... darwin/10.12/lib/libcrypto.dylib`，普通用户没有创建符号链接的特权），
  用下面的参数跳过签名与 exe 改写即可，本项目的发布包本来也不签名：

  ```bash
  CSC_IDENTITY_AUTO_DISCOVERY=false \
  ELECTRON_BUILDER_BINARIES_MIRROR=https://npmmirror.com/mirrors/electron-builder-binaries/ \
  npx electron-builder --win nsis --publish never -c.win.signAndEditExecutable=false
  ```

  `ELECTRON_BUILDER_BINARIES_MIRROR` 用于在 GitHub Releases 下载 nsis/winCodeSign 资源超时的网络环境下改走国内镜像。
- 注意：`-c.win.signAndEditExecutable=false` 会跳过 rcedit，exe 图标与版本信息保持 Electron 默认值；
  需要正规图标的发行版请在管理员终端（或开启 Windows 开发者模式的机器）里去掉该参数重新打包。
- `npm run repack:asar` 是手动重打包 app.asar 的降级方案，需要先有 `release/win-unpacked`
