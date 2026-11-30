import React, { useEffect, useState } from 'react';
import { useI18n } from '../i18n';
import { IconPlay, IconPause, IconStep, IconCamera, IconVolume, IconReset, IconChevron, IconExpand, IconShrink } from './Icons';
import type { RomInfo } from '../../shared/types';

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
  /** 临时改速度（不写设置）：长按空格提速传倍速值，松开传 0 恢复原倍率 */
  setSpeedTemp: (v: number) => void;
  screenshot: () => void;
  hold: (b: string) => void;
  release: (b: string) => void;
  /** 沉浸式全屏：藏起所有外壳，只留画面 */
  immersive: boolean;
  toggleImmersive: () => void;
}

/** 工具条只放档位按钮：档位表来自设置，和控制面板共用同一份 */

const PAD_BUTTONS: { btn: string; label: string; cls: string }[] = [
  { btn: 'UP', label: '▲', cls: 'up' },
  { btn: 'LEFT', label: '◀', cls: 'left' },
  { btn: 'DOWN', label: '▼', cls: 'down' },
  { btn: 'RIGHT', label: '▶', cls: 'right' },
];

export function Stage({ emu, speedPresets }: { emu: EmulatorView; speedPresets: number[] }) {
  const { t } = useI18n();
  const [padOpen, setPadOpen] = useState(false);
  const [held, setHeld] = useState<Set<string>>(new Set());
  /** 全屏时那个退出按钮要不要亮着：进全屏亮 3 秒，之后鼠标一动再亮 3 秒 */
  const [exitHint, setExitHint] = useState(false);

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
    <main className={'stage' + (emu.immersive ? ' immersive' : '')}>
      <div className="console">
        <div className="screen-bezel"><canvas id="screen" ref={emu.canvasRef} width="240" height="160" data-testid="screen" /></div>
        <div className="console-foot">
          <div className="power"><i className={emu.romInfo ? 'on' : ''} data-testid="power-led" /><span>POWER</span></div>
          <div className="model">GAME BOY ADVANCE</div>
        </div>
      </div>

      <div className="transport">
        <button className={'tbtn primary' + (emu.running ? '' : ' on')} id="tPlay" onClick={emu.togglePlay}
          title={t('control.pause')} aria-label={t('control.pause')} data-testid="t-play">
          {emu.running ? <IconPause size={15} /> : <IconPlay size={15} />}
        </button>
        <button className="tbtn" id="tStep" onClick={emu.doStep} title={t('control.step')} aria-label={t('control.step')} data-testid="t-step"><IconStep size={15} /></button>
        <div className="tsep" />
        <div className="speed-group">
          {speedPresets.map((s) => (
            <button key={s} className={emu.speed === s ? 'on' : ''} data-speed={s}
              onClick={() => emu.setSpeed(s)} aria-label={`${s}×`}>{s}×</button>
          ))}
        </div>
        <div className="tsep" />
        <button className="tbtn" id="tShot" onClick={emu.screenshot} title={t('save.screenshot')} aria-label={t('save.screenshot')} data-testid="t-shot"><IconCamera size={15} /></button>
        <button className={'tbtn' + (emu.audioOn ? ' on' : '')} id="tAudio" onClick={emu.toggleAudio}
          title={t('control.audio')} aria-label={t('control.audio')} data-testid="t-audio"><IconVolume size={15} muted={!emu.audioOn} /></button>
        <button className="tbtn" id="tReset" onClick={emu.doReset} title={t('control.reset')} aria-label={t('control.reset')} data-testid="t-reset"><IconReset size={15} /></button>
        <div className="tsep" />
        <div className="stat-mini"><b data-testid="fps" ref={(el) => { emu.statsRef.current.fps = el; }}>—</b> fps</div>
        <div className="tsep" />
        <button className="tbtn" id="tFull" onClick={emu.toggleImmersive}
          title={t(emu.immersive ? 'control.exitFullscreen' : 'control.fullscreen')}
          aria-label={t(emu.immersive ? 'control.exitFullscreen' : 'control.fullscreen')}
          data-testid="t-full"><IconExpand size={15} /></button>
      </div>

      <div className="pad-drawer">
        <button className={'pad-toggle' + (padOpen ? ' open' : '')} id="padToggle" onClick={() => setPadOpen((v) => !v)}
          aria-expanded={padOpen} data-testid="pad-toggle">
          <IconChevron size={12} up={padOpen} /> {t('status.virtualPad')}
        </button>
        <div className={'pad' + (padOpen ? ' open' : '')} id="pad" data-testid="pad">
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
