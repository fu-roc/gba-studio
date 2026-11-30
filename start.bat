@echo off
cd /d "%~dp0"
rem 主进程产物在 dist\main\main，渲染层在 dist\renderer；缺哪个就重新构建
if not exist "dist\main\main\index.js" call npm run build
if not exist "dist\renderer\index.html" call npm run build
node launch.cjs
