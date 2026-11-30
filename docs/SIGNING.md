# 代码签名与 SmartScreen

## 当前状态

本项目采用 **MIT 开源许可证**，源码托管在 GitHub 公开仓库（计划），因此可以使用 SignPath 等面向开源项目的免费代码签名服务。

**在拿到签名证书之前**，发布的安装器 / 便携版是未签名的，Windows 会显示 SmartScreen 警告。这是正常现象，不影响功能。

## 用户遇到 SmartScreen 提示时

1. 在警告窗口点击「更多信息」
2. 点击「仍要运行」

或者：右键 exe → 属性 → 如有「解除锁定」勾选 → 应用。

## 配置 SignPath 免费签名

SignPath.io 为符合条件的开源项目提供免费的代码签名：

1. 在 https://signpath.io/ 注册并提交开源项目申请
2. 项目需满足：OSI 批准许可证（本项目为 MIT）、公开仓库、一定社区活跃度
3. 审核通过后获得签名证书和 API 凭证
4. 在 GitHub Actions 中接入 SignPath 官方 Action，对构建产物签名

本项目打包配置（`package.json` 的 `build` 字段）已预留签名接入点。拿到证书后可：

- 用 `electron-builder` 的 `sign` 配置指定证书
- 或在 CI 中对生成的 exe 调用 SignPath 签名 API

## 购买商业证书（可选）

如果需要立即消除 SmartScreen 警告，可购买 OV / EV 代码签名证书：

- OV 证书：便宜，但 SmartScreen 信任建立较慢
- EV 证书：贵，需要硬件令牌，但立即建立 SmartScreen 信任

拿到证书文件路径和密码后，在 `package.json` 的 `build.win` 增加：

```json
"certificateFile": "path/to/cert.pfx",
"certificatePassword": "..."
```

> **安全提示**：不要把证书密码硬编码进仓库，用环境变量注入。

## 为什么签名重要

- 消除「未知发布者」警告，提升用户信任
- 自动更新在部分 Windows 配置下会校验签名，未签名可能拦截
- 企业环境部署通常需要签名
