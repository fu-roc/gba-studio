import React, { useEffect, useRef, useState } from 'react';
import { useI18n } from '../i18n';
import { IconPlay, IconPause, IconStep, IconCamera, IconVolume, IconReset, IconChevron, IconExpand, IconShrink, IconCartridge, IconControl, IconSave, IconDownload } from './Icons';
import type { RomInfo } from '../../shared/types';
import { FIXED_SHORTCUTS } from '../../shared/shortcuts';
import { buttonKeyLabel } from './keyLabels';

export interface EmulatorView {
  canvasRef: React.RefObject<HTMLCanvasElement>;
  romInfo: RomInfo | null;
  running: boolean;
  speed: number;
  audioOn: boolean;
  /** fps 的 DOM 挂载点：由 useEmulator 直接写 textContent，不参与 React 渲染 */
  statsRef: React.MutableRefObject<{ fps: HTMLElement | null }>;
  togglePlay: () => void;
  doStep: () => void;
  toggleAudio: () => void;
  doReset: () => void;
  setSpeed: (v: number) => void;
  screenshot: () => void;
  hold: (b: string) => void;
  release: (b: string) => void;
  /** 沉浸式全屏：藏起所有外壳，只留画面 */
  immersive: boolean;
  toggleImmersive: () => void;
}

const PAD_BUTTONS: { btn: string; label: string; cls: string }[] = [
  { btn: 'UP', label: '▲', cls: 'up' },
  { btn: 'LEFT', label: '◀', cls: 'left' },
  { btn: 'DOWN', label: '▼', cls: 'down' },
  { btn: 'RIGHT', label: '▶', cls: 'right' },
];

interface Props {
  emu: EmulatorView;
  visible: boolean;
  speedPresets: number[];
  keyMap: Record<string, string>;
  advancedMode: boolean;
  quick: { available: boolean; busy: boolean; save: () => void; requestLoad: () => void };
  onLibrary: () => void;
  onSaves: () => void;
  onControls: () => void;
  children?: React.ReactNode;
}

export function Stage({ emu, visible, speedPresets, keyMap, advancedMode, quick, onLibrary, onSaves, onControls, children }: Props) {
  const { t } = useI18n();
  const [padOpen, setPadOpen] = useState(false);
  const [held, setHeld] = useState<Set<string>>(new Set());
  const padRef = useRef<HTMLDivElement>(null);
  /** 全屏时那个退出按钮要不要亮着：进全屏亮 3 秒，之后鼠标一动再亮 3 秒 */
  const [exitHint, setExitHint] = useState(false);
  const loaded = emu.romInfo !== null;
  const showingSaves = Boolean(children) && !emu.immersive;
  const playLabel = t(emu.running ? 'player.pause' : 'player.resume');

  useEffect(() => {
    if (padOpen && visible && !emu.immersive) padRef.current?.scrollIntoView({ block: 'nearest' });
  }, [padOpen, visible, emu.immersive]);

  // held 只是界面高亮；真正的按下 / 松开由 App 层的引用计数统一处理，
  // 这样虚拟手柄和键盘按住同一个键时不会互相顶掉。
  const press = (b: string) => { if (held.has(b)) return; setHeld((s) => new Set(s).add(b)); emu.hold(b); };
  const release = (b: string) => { setHeld((s) => { const n = new Set(s); n.delete(b); return n; }); emu.release(b); };

  useEffect(() => {
    if (!emu.immersive) { setExitHint(false); return; }
    let timer = 0;
    const reveal = (): void => {
      setExitHint(true);
      window.clearTimeout(timer);
      timer = window.setTimeout(() => setExitHint(false), 3000);
    };
    reveal();
    window.addEventListener('mousemove', reveal);
    return () => { window.clearTimeout(timer); window.removeEventListener('mousemove', reveal); };
  }, [emu.immersive]);

  const padProps = (b: string) => ({
    // 捕获指针是为了手指滑出按钮后仍能收到 pointerup；合成事件可能没有有效 pointerId，
    // 捕获失败不能影响按下本身，否则按键会"点了没反应"
    onPointerDown: (e: React.PointerEvent) => {
      e.preventDefault();
      try { (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId); } catch { /* 无有效指针时忽略 */ }
      press(b);
    },
    onPointerUp: (e: React.PointerEvent) => { e.preventDefault(); release(b); },
    onPointerCancel: () => release(b),
    onPointerLeave: (e: React.PointerEvent) => { if (e.buttons === 0) release(b); },
    className: 'pb' + (held.has(b) ? ' held' : ''),
    'data-btn': b,
  });

  return (
    <main className={'stage' + (emu.immersive ? ' immersive' : '')} hidden={!visible && !emu.immersive}>
      <header className="player-heading page-heading">
        <div>
          {emu.romInfo && <p className="player-platform">{emu.romInfo.platform === 'GBA' ? 'Game Boy Advance' : 'Game Boy / Color'}</p>}
          <h1>{emu.romInfo?.title || t('nav.play')}</h1>
        </div>
        {loaded && (
          <div className="player-actions">
            <button className="btn primary" onClick={quick.save} disabled={quick.busy}
              title={t('save.quickSaveHint')} data-testid="quick-save">
              <IconSave size={17} /> {t('save.quickSave')} <kbd>{FIXED_SHORTCUTS.quickSave}</kbd>
            </button>
            <button className="btn" onClick={quick.requestLoad} disabled={quick.busy || !quick.available}
              title={t(quick.available ? 'save.quickLoad' : 'save.quickEmpty')} data-testid="quick-load">
              <IconDownload size={17} /> {t('save.quickLoad')} <kbd>{FIXED_SHORTCUTS.quickLoad}</kbd>
            </button>
            <button className="btn all-saves" onClick={onSaves} aria-expanded={showingSaves} data-testid="player-saves">
              {t(showingSaves ? 'player.backToPlay' : 'save.allSlots')}
            </button>
          </div>
        )}
      </header>

      {showingSaves && <section className="player-saves" data-testid="player-save-panel">{children}</section>}
      <div className="player-screen" data-loaded={loaded} hidden={showingSaves}>
        <canvas id="screen" ref={emu.canvasRef} width="240" height="160" data-testid="screen"
          tabIndex={loaded ? 0 : -1} aria-label={t('player.screen')} />
        {!loaded && (
          <div className="player-empty">
            <span className="cartridge-icon"><IconCartridge size={28} /></span>
            <h2>{t('player.empty')}</h2>
            <button className="btn primary" onClick={onLibrary}>{t('player.library')}</button>
          </div>
        )}
      </div>

      <div className="transport" hidden={!loaded || showingSaves} aria-label={t('nav.play')}>
        <button className="tbtn primary" id="tPlay" onClick={emu.togglePlay}
          title={playLabel} data-testid="t-play">
          {emu.running ? <IconPause size={17} /> : <IconPlay size={17} />}
          {playLabel}
        </button>
        <label className="play-speed">
          <span>{t('control.speed')}</span>
          <select value={emu.speed} onChange={(event) => emu.setSpeed(Number(event.target.value))} data-testid="play-speed">
            {!speedPresets.includes(emu.speed) && <option value={emu.speed}>{emu.speed}×</option>}
            {speedPresets.map((speed) => <option key={speed} value={speed}>{speed}×</option>)}
          </select>
        </label>
        <div className="transport-spacer" />
        <button className="tbtn icon-action" id="tShot" onClick={emu.screenshot} title={t('save.screenshot')} aria-label={t('save.screenshot')} data-testid="t-shot"><IconCamera size={18} /></button>
        <button className={'tbtn' + (emu.audioOn ? ' on' : '')} id="tAudio" onClick={emu.toggleAudio}
          title={t(emu.audioOn ? 'player.mute' : 'player.unmute')} aria-label={t(emu.audioOn ? 'player.mute' : 'player.unmute')}
          data-testid="t-audio"><IconVolume size={18} muted={!emu.audioOn} /></button>
        <button className="tbtn" id="tFull" onClick={emu.toggleImmersive}
          title={t(emu.immersive ? 'control.exitFullscreen' : 'control.fullscreen')}
          aria-label={t(emu.immersive ? 'control.exitFullscreen' : 'control.fullscreen')}
          data-testid="t-full"><IconExpand size={18} /></button>
        <details className="player-more">
          <summary className="tbtn">{t('player.more')} <IconChevron size={14} /></summary>
          <div className="player-menu">
            {advancedMode && (
              <button className="btn" id="tStep" onClick={emu.doStep} data-testid="t-step"><IconStep size={16} /> {t('control.step')}</button>
            )}
            <button className="btn" id="tReset" onClick={(event) => {
              event.currentTarget.closest('details')?.removeAttribute('open');
              emu.doReset();
            }} data-testid="t-reset"><IconReset size={16} /> {t('control.reset')}</button>
          </div>
        </details>
      </div>

      <div className="pad-drawer" hidden={!loaded || showingSaves}>
        <div className="player-help">
          <button className="pad-toggle" onClick={onControls}>
            <IconControl size={16} /> {t('control.keymap')}
          </button>
          <div className="quick-keys">
            <span>{t('key.ab')} <kbd>{buttonKeyLabel(keyMap, 'A')}</kbd> <kbd>{buttonKeyLabel(keyMap, 'B')}</kbd></span>
            <span>{t('player.pause')} <kbd>Space</kbd></span>
          </div>
          {advancedMode && <span className="stat-mini"><b data-testid="fps" ref={(el) => { emu.statsRef.current.fps = el; }}>—</b> fps</span>}
          <button className={'pad-toggle' + (padOpen ? ' open' : '')} id="padToggle" onClick={() => setPadOpen((v) => !v)}
            aria-expanded={padOpen} data-testid="pad-toggle">
            <IconChevron size={14} up={padOpen} /> {t('status.virtualPad')}
          </button>
        </div>
        <div className={'pad' + (padOpen ? ' open' : '')} ref={padRef} id="pad" data-testid="pad">
          <div className="dpad">
            {PAD_BUTTONS.map(({ btn, label, cls }) => (
              <div key={btn} {...padProps(btn)} className={`pb ${cls}${held.has(btn) ? ' held' : ''}`}>{label}</div>
            ))}
            <div className="pb center" />
          </div>
          <div className="midpad">
            <div className="lr">
              <div {...padProps('L')} className={`pb${held.has('L') ? ' held' : ''}`}>L</div>
              <div {...padProps('R')} className={`pb${held.has('R') ? ' held' : ''}`}>R</div>
            </div>
            <div className="sys">
              <div {...padProps('SELECT')} className={`pb${held.has('SELECT') ? ' held' : ''}`}>SELECT</div>
              <div {...padProps('START')} className={`pb${held.has('START') ? ' held' : ''}`}>START</div>
            </div>
          </div>
          <div className="ab">
            <div {...padProps('B')} className={`pb btnB${held.has('B') ? ' held' : ''}`}>B</div>
            <div {...padProps('A')} className={`pb btnA${held.has('A') ? ' held' : ''}`}>A</div>
          </div>
        </div>
      </div>

      {/* 全屏时工具条被藏起来了，留一个半透明的出口，不然只能靠 Esc 才出得来 */}
      {emu.immersive && (
        <button className={'immersive-exit' + (exitHint ? ' show' : '')} onClick={emu.toggleImmersive} data-testid="exit-fullscreen">
          <IconShrink size={13} /> {t('control.exitFullscreen')}
        </button>
      )}
    </main>
  );
}
