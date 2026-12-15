# 贡献说明

## 开发环境

- Node.js 22.12+
- npm 10+
- Windows（node-mgba 的预编译 DLL 目前仅 Windows；其他平台需自行编译 libmgba shim）

## 快速开始

```bash
git clone <repo>
cd gba-studio
npm install
npm run build        # 编译主进程 + 构建渲染层
npm start            # 启动开发版
```

## 项目结构

```
src/
├── main/       主进程（Electron）
├── preload/    contextBridge
├── renderer/   React UI
└── shared/     IPC 类型契约
tests/
├── unit/       Vitest 单测
└── e2e/        端到端验证
```

## 常用命令

| 命令 | 作用 |
|---|---|
| `npm run build` | 全量构建（主进程 + 渲染层） |
| `npm start` | 启动应用 |
| `npm test` | Vitest 单测 |
| `npm run verify` | 端到端验证（需工作区有绿宝石 ROM） |
| `npm run dist` | 打包 Windows x64 安装器 |

## 代码约定

- TypeScript 严格模式
- 主进程输出 CommonJS（`tsconfig.main.json`），渲染层用 ESM bundle（Vite）
- IPC 契约以 `src/shared/types.ts` 为唯一来源，新增接口需同时更新 preload 和类型
- 渲染层文案集中在 `src/renderer/i18n/translations.ts`，新增文案需中英双语
- 所有面向用户的字符串不要硬编码在组件里

## 关键约束

1. **不要改模拟核心**：`Mgba.load()` + 自建帧循环 + `screen.frame()` 是反复验证过的稳定路径，`EmulatorController` 的实时播放帧缓冲为空（全黑），不要用。
2. **路径 ASCII 化**：node-mgba 在中文路径下无法写文件，所有写入路径必须在数据目录（ASCII）内。
3. **原生模块与 asar**：koffi / sharp 的 `.node` 在 asar 内加载失败，所以 `build.asar = false`，不要改回 true。
4. **不要用 `ELECTRON_RUN_AS_NODE`**：启动器 `launch.cjs` 会清掉这个环境变量，否则 Electron 会被当纯 Node 跑。

## 提交流程

1. 确保 `npm test` 和 `npm run verify` 全部通过
2. 写清楚改动说明
3. 提交 PR

## 许可证

贡献代码即表示同意以 MIT 许可证发布。
