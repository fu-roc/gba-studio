import React, { useCallback, useEffect, useRef, useState } from 'react';
import { I18nContext, translate, type Lang, type StringKey } from './i18n';
import { api } from './hooks/useApi';
import { useEmulator } from './hooks/useEmulator';
import { useGamepad } from './hooks/useGamepad';
import { holdButton, releaseButton, releaseSource, resetInputState } from './hooks/useInput';
import { TitleBar } from './components/TitleBar';
import { Rail, type PanelId, type StatusKind } from './components/Rail';
import { Stage } from './components/Stage';
import { StatusBar } from './components/StatusBar';
import { Toast, type ToastHandle } from './components/Toast';
import { Onboarding } from './components/Onboarding';
import { GamePanel } from './components/panels/GamePanel';
import { ControlPanel } from './components/panels/ControlPanel';
import { SavePanel } from './components/panels/SavePanel';
import { CheatPanel } from './components/panels/CheatPanel';
import { DebugPanel } from './components/panels/DebugPanel';
import { SettingsPanel } from './components/panels/SettingsPanel';
import { DEFAULT_SETTINGS, type AppSettings } from '../shared/types';

export function App() {
  const [settings, setSettings] = useState<AppSettings | null>(null);
  const [active, setActive] = useState<PanelId>('game');
  const [version, setVersion] = useState('');
  // 没有加载游戏时状态栏显示的文案
  const [idleKey, setIdleKey] = useState<StringKey>('status.notLoaded');
  const [loading, setLoading] = useState(false);
  const [showOnboarding, setShowOnboarding] = useState(false);
  const [refreshKey, setRefreshKey] = useState(0);
  /** 当前是不是深色：由主进程给的系统偏好和设置里的主题模式共同决定 */
  const [themeDark, setThemeDark] = useState(true);
  /** 沉浸式全屏：藏掉标题栏 / 侧栏 / 状态栏 / 工具条，只留画面 */
  const [immersive, setImmersive] = useState(false);
  const toastRef = useRef<ToastHandle>(null);
  const bootRef = useRef(false);
  /** 最近一次加载是否失败：emu-closed 可能先于 open 的返回值到达，用它决定状态栏文案 */
  const loadFailedRef = useRef(false);

  const emu = useEmulator(settings, immersive);

  // 进出全屏要同时做两件事：窗口进系统级全屏（任务栏一起让开）+ 界面收起外壳。
  // 用 ref 读当前值，回调保持稳定，键盘那个 effect 才不会每次重订阅。
  const immersiveRef = useRef(false);
  immersiveRef.current = immersive;
  const toggleImmersive = useCallback(() => {
    const next = !immersiveRef.current;
    setImmersive(next);
    void api.winSetFullscreen(next);
  }, []);
  const exitImmersive = useCallback(() => {
    setImmersive(false);
    void api.winSetFullscreen(false);
  }, []);

  const lang = (settings?.language ?? 'zh-CN') as Lang;
  const t = useCallback((key: StringKey) => translate(key, lang), [lang]);
  const toast = useCallback((key: StringKey, detail?: string) => {
    const text = translate(key, lang);
    toastRef.current?.show(detail ? `${text} · ${detail}` : text);
  }, [lang]);

  // 只注册一次的事件监听和快捷键，要调用最新的状态和回调，统一从这里取
  const latest = useRef({
    emu, toast,
    keyMap: settings?.keyMap ?? DEFAULT_SETTINGS.keyMap,
    boostSpeed: settings?.boostSpeed ?? DEFAULT_SETTINGS.boostSpeed,
  });
  latest.current = {
    emu, toast,
    keyMap: settings?.keyMap ?? DEFAULT_SETTINGS.keyMap,
    boostSpeed: settings?.boostSpeed ?? DEFAULT_SETTINGS.boostSpeed,
  };

  const step = useCallback(async () => {
    const { emu: current, toast: notify } = latest.current;
    const ok = await current.doStep();
    if (!ok && current.romInfo) notify('status.pauseFirst');
  }, []);

  /**
   * 空格一键两用：短按暂停 / 继续，按住超过 200ms 就临时提速到设置里的「长按倍速」，
   * 松开再恢复原倍率。计时器在按下时启动，keyup 时按它有没有来得及触发来分流。
   */
  const spaceTimer = useRef(0);
  const boostHeld = useRef(false);
  // 空格按下时才算「这次按键归空格管」，否则在输入框里敲空格、松开时会误触发暂停
  const spaceArmed = useRef(false);
  const spaceDown = useCallback(() => {
    window.clearTimeout(spaceTimer.current);
    spaceArmed.current = true;
    spaceTimer.current = window.setTimeout(() => {
      boostHeld.current = true;
      void latest.current.emu.setSpeedTemp(latest.current.boostSpeed);
    }, 200);
  }, []);
  const spaceUp = useCallback(() => {
    window.clearTimeout(spaceTimer.current);
    if (!spaceArmed.current) return;
    spaceArmed.current = false;
    if (boostHeld.current) {
      boostHeld.current = false;
      void latest.current.emu.setSpeedTemp(0);
      return;
    }
    void latest.current.emu.togglePlay();
  }, []);

  const reset = useCallback(async () => {
    const { emu: current, toast: notify } = latest.current;
    if (await current.doReset()) notify('status.reset');
  }, []);

  const browse = useCallback(async () => {
    const result = await api.openRom();
    if (result && !result.ok) latest.current.toast('status.loadFail', result.error);
  }, []);

  const openRomPath = useCallback(async (romPath: string) => {
    setLoading(true);
    const result = await latest.current.emu.openPath(romPath);
    setLoading(false);
    if (!result || !result.ok) {
      // 打开新 ROM 失败：会话可能已经被关掉（emu-closed 与本次返回值谁先到不确定），
      // 记下失败标志，状态栏文案在两种到达顺序下都显示「加载失败」
      loadFailedRef.current = true;
      setIdleKey('status.loadFail');
      latest.current.toast('status.loadFail', result?.error);
    }
  }, []);

  // 加载设置与版本，恢复上次游戏
  useEffect(() => {
    if (bootRef.current) return;
    bootRef.current = true;
    void (async () => {
      try {
        const [s, info, launch, theme] = await Promise.all([
          api.getSettings(), api.getAppInfo(), api.getLaunchState(), api.getTheme(),
        ]);
        setSettings(s);
        setVersion(info.version);
        setThemeDark(theme.dark);
        if (!launch.onboardingDone) {
          setShowOnboarding(true);
        } else if (s.autoResume && launch.lastRomPath) {
          setIdleKey('status.resuming');
          setLoading(true);
          const result = await latest.current.emu.openPath(launch.lastRomPath);
          setLoading(false);
          if (!result || !result.ok) setIdleKey('status.resumeFail');
        }
      } catch (err) {
        console.error('boot failed', err);
        setIdleKey('status.loadFail');
        setSettings((prev) => prev ?? DEFAULT_SETTINGS);
      }
    })();
  }, []);

  // 事件驱动的 UI 状态同步
  useEffect(() => {
    const offs = [
      api.onRomOpened(() => { loadFailedRef.current = false; setIdleKey('status.notLoaded'); setRefreshKey((k) => k + 1); }),
      api.onEmuClosed(() => { resetInputState(); setIdleKey(loadFailedRef.current ? 'status.loadFail' : 'status.notLoaded'); }),
      api.onMenuOpen(() => void browse()),
      api.onNotice((p) => latest.current.toast(p.key)),  // key 都在 translations 里有编译期断言
      api.onThemeChanged((state) => setThemeDark(state.dark)),
      // 窗口全屏状态是权威值：F11、Esc、系统手势都能改它，界面外壳跟着收起或恢复
      api.onFullscreenChanged((on) => setImmersive(on)),
    ];
    return () => offs.forEach((off) => off());
  }, [browse]);

  // 主题落到 <html data-theme> 上，CSS 变量整套跟着换，组件样式一行都不用改
  useEffect(() => {
    document.documentElement.dataset.theme = themeDark ? 'dark' : 'light';
  }, [themeDark]);

  // 键盘输入。焦点在输入框 / 下拉框里时不拦截，否则金手指和调试页没法打字
  useEffect(() => {
    const active = new Set<string>();
    const isTextTarget = (target: EventTarget | null): boolean => {
      if (!(target instanceof HTMLElement)) return false;
      return target.isContentEditable
        || target.tagName === 'INPUT' || target.tagName === 'TEXTAREA' || target.tagName === 'SELECT';
    };
    // 键盘只释放自己按住的那一份：手柄 / 虚拟手柄按着同一个键时不会被连带松开
    const releaseAll = (): void => {
      active.clear();
      releaseSource('keyboard');
      // 切走窗口时可能收不到空格的 keyup：顺手把临时倍速收回来，别让它一直挂着
      window.clearTimeout(spaceTimer.current);
      spaceArmed.current = false;
      if (boostHeld.current) {
        boostHeld.current = false;
        void latest.current.emu.setSpeedTemp(0);
      }
    };
    const onDown = (e: KeyboardEvent) => {
      if (isTextTarget(e.target)) return;
      // Esc 退出全屏：放在游戏按键之前，不参与键位映射
      if (e.code === 'Escape') { e.preventDefault(); if (!e.repeat) exitImmersive(); return; }
      if (e.code === 'Space') { e.preventDefault(); if (!e.repeat) spaceDown(); return; }
      if (e.code === 'KeyN') { e.preventDefault(); if (!e.repeat) void step(); return; }
      if ((e.ctrlKey || e.metaKey) && e.code === 'KeyR') { e.preventDefault(); if (!e.repeat) void reset(); return; }
      // 带修饰键的组合键不是游戏按键
      if (e.ctrlKey || e.metaKey || e.altKey) return;
      const button = latest.current.keyMap[e.code];
      if (!button || active.has(button)) return;
      e.preventDefault();
      active.add(button);
      holdButton(button, 'keyboard');
    };
    const onUp = (e: KeyboardEvent) => {
      if (e.code === 'Space') { spaceUp(); return; }
      const button = latest.current.keyMap[e.code];
      if (!button) return;
      active.delete(button);
      releaseButton(button, 'keyboard');
    };
    window.addEventListener('keydown', onDown);
    window.addEventListener('keyup', onUp);
    window.addEventListener('blur', releaseAll);
    return () => {
      window.removeEventListener('keydown', onDown);
      window.removeEventListener('keyup', onUp);
      window.removeEventListener('blur', releaseAll);
      releaseAll();
    };
  }, [step, reset, exitImmersive, spaceDown, spaceUp]);

  const updateSettings = useCallback((patch: Partial<AppSettings>) => {
    setSettings((prev) => ({
      ...(prev ?? DEFAULT_SETTINGS),
      ...patch,
      // 键位整体替换，不跟旧值合并：改键后旧键位就该失效
      keyMap: patch.keyMap ?? prev?.keyMap ?? DEFAULT_SETTINGS.keyMap,
    }));
    // 锁定亮 / 暗时先自己推一次：系统本来就是同一个明暗的话，
    // 主进程改 themeSource 不会触发 updated 事件，光等事件会漏掉这一次
    if (patch.theme !== undefined && patch.theme !== 'system') setThemeDark(patch.theme === 'dark');
    void api.setSettings(patch);
  }, []);

  useGamepad(api, settings?.gamepadEnabled ?? true);

  const emuView = {
    canvasRef: emu.canvasRef,
    romInfo: emu.romInfo,
    running: emu.running,
    speed: emu.speed,
    audioOn: emu.audioOn,
    statsRef: emu.statsRef,
    togglePlay: () => void emu.togglePlay(),
    doStep: () => void step(),
    toggleAudio: () => void emu.toggleAudio(),
    doReset: () => void reset(),
    setSpeed: (v: number) => void emu.setSpeed(v),
    setSpeedTemp: (v: number) => void emu.setSpeedTemp(v),
    screenshot: () => void api.screenshot().then((p) => { if (p) toast('status.savedShot', p.split(/[\\/]/).pop()); }),
    hold: (b: string) => holdButton(b, 'pad'),
    release: (b: string) => releaseButton(b, 'pad'),
    immersive,
    toggleImmersive,
  };

  // 状态栏：有游戏时跟着运行状态走，没游戏时显示最近一次的加载结果
  const romLoaded = emu.romInfo !== null;
  let status: StatusKind = 'idle';
  let statusText = t(idleKey);
  if (loading && !romLoaded) statusText = t('status.loading');
  if (romLoaded) {
    if (emu.playbackError) { status = 'err'; statusText = `${t('status.error')} · ${emu.playbackError}`; }
    else if (emu.running) { status = 'on'; statusText = t('status.running'); }
    else { status = 'pause'; statusText = t('status.paused'); }
  }

  if (!settings) {
    return <div className="boot"><div className="boot-logo">GBA Studio</div><div className="boot-sub">Loading…</div></div>;
  }

  return (
    <I18nContext.Provider value={{ lang, t }}>
      <div className={'app-root' + (immersive ? ' immersive' : '')}>
        <TitleBar romInfo={emu.romInfo} version={version} />
        <div className="shell">
          <Rail active={active} onChange={setActive} advancedMode={settings.advancedMode} status={status} />
          <aside className="panel">
            {active === 'game' && <GamePanel romInfo={emu.romInfo} onOpenRom={(p) => void openRomPath(p)} onBrowse={() => void browse()} refreshKey={refreshKey} />}
            {active === 'control' && <ControlPanel emu={emuView} settings={settings} onSettings={updateSettings} />}
            {active === 'save' && <SavePanel onToast={(msg) => toastRef.current?.show(msg)} refreshKey={refreshKey} romLoaded={romLoaded} />}
            {active === 'cheat' && <CheatPanel onToast={(msg) => toastRef.current?.show(msg)} refreshKey={refreshKey} romLoaded={romLoaded} />}
            {active === 'debug' && settings.advancedMode && <DebugPanel memory={emu.memory} onToast={(msg) => toastRef.current?.show(msg)} />}
            {active === 'settings' && <SettingsPanel settings={settings} onSettings={updateSettings} />}
          </aside>
          <Stage emu={emuView} speedPresets={settings.speedPresets} />
        </div>
        <StatusBar message={statusText} status={status}
          romCode={emu.romInfo?.gameCode ?? ''} speed={emu.speed} audioOn={emu.audioOn} lang={lang} />
        <Toast ref={toastRef} />
        {showOnboarding && (
          <Onboarding onComplete={() => setShowOnboarding(false)} keyMap={settings.keyMap} />
        )}
      </div>
    </I18nContext.Provider>
  );
}
