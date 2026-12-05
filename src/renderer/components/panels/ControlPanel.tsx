import { useEffect, useRef, useState } from 'react';
import { useI18n } from '../../i18n';
import type { EmulatorView } from '../Stage';
import type { AppSettings } from '../../../shared/types';
import { KeyMapEditor } from '../KeyMapEditor';
import { shortcutLabel } from '../keyLabels';
import { FIXED_SHORTCUTS } from '../../../shared/shortcuts';

interface Props {
  emu: EmulatorView;
  settings: AppSettings;
  onSettings: (patch: Partial<AppSettings>) => void;
}

/** 可选的全部档位：勾选哪几档，画面下方工具条就只显示这几档快进按钮 */
const ALL_SPEEDS = Array.from({ length: 16 }, (_, i) => i + 1);

/**
 * 快进档位编辑：勾上哪几档，工具条上就出现哪几个快进按钮。
 * 至少留一档，取消最后一档没有意义，所以直接忽略。
 */
function SpeedPresetEditor({ settings, emu, onSettings }: {
  settings: AppSettings;
  emu: EmulatorView;
  onSettings: (patch: Partial<AppSettings>) => void;
}) {
  const { t } = useI18n();
  const toggle = (s: number): void => {
    const cur = settings.speedPresets;
    const has = cur.includes(s);
    if (has && cur.length <= 1) return;
    const next = (has ? cur.filter((v) => v !== s) : [...cur, s]).sort((a, b) => a - b);
    const patch: Partial<AppSettings> = { speedPresets: next };
    // 当前速度正好被取消掉时，顺手挪到剩下最小的那一档。
    // 用 emu.speed 而不是 settings.speed：工具条和空格改速度只动模拟核心，
    // 设置里的 speed 不一定跟着走，拿它判断会漏掉这种情况。
    if (!next.includes(emu.speed)) patch.speed = next[0];
    onSettings(patch);
  };
  return (
    <>
      <div className="group-title" style={{ marginTop: 10 }}>{t('control.speedPresets')}</div>
      <div className="speed-group" data-testid="speed-presets">
        {ALL_SPEEDS.map((s) => (
          <button key={s} className={settings.speedPresets.includes(s) ? 'on' : ''} data-preset={s}
            aria-pressed={settings.speedPresets.includes(s)} onClick={() => toggle(s)}>{s}×</button>
        ))}
      </div>
    </>
  );
}

export function ControlPanel({ emu, settings, onSettings }: Props) {
  const { t } = useI18n();
  // 音量滑块拖动时每次 change 都落盘会写几十次文件：先只改内存，停下来再持久化
  const [volume, setVolume] = useState(settings.volume ?? 0.7);
  const [fastVolume, setFastVolume] = useState(settings.fastForwardVolume);
  const saveTimer = useRef(0);
  const saveFastTimer = useRef(0);
  useEffect(() => { setVolume(settings.volume ?? 0.7); }, [settings.volume]);
  useEffect(() => { setFastVolume(settings.fastForwardVolume); }, [settings.fastForwardVolume]);
  useEffect(() => () => {
    window.clearTimeout(saveTimer.current);
    window.clearTimeout(saveFastTimer.current);
  }, []);
  const commitVolume = (value: number) => {
    setVolume(value);
    window.clearTimeout(saveTimer.current);
    saveTimer.current = window.setTimeout(() => onSettings({ volume: value }), 250);
  };
  return (
    <>
      <div className="panel-head"><h1>{t('control.title')}</h1><p>{t('control.subtitle')}</p></div>
      <div className="panel-body preferences-grid">
        {/* 暂停 / 步进 / 重置 / 静音 / 切速度都在画面下方的工具条上，这里只放设置项，避免同一件事两套开关 */}
        <div className="group">
          <div className="group-title">{t('control.speed')}</div>
          <SpeedPresetEditor settings={settings} emu={emu} onSettings={onSettings} />
          <label className="field-label" style={{ marginTop: 10 }}>{t('control.boostSpeed')}</label>
          <div className="kv">
            <input type="range" id="boost-speed" min="1" max="16" step="1" value={settings.boostSpeed}
              onChange={(e) => onSettings({ boostSpeed: Number(e.target.value) })}
              style={{ width: '100%' }} data-testid="boost-speed" aria-label="Hold Space speed" />
            <b>{settings.boostSpeed}×</b>
          </div>
        </div>

        <div className="group">
          <div className="group-title">{t('control.audio')}</div>
          <label className="field-label">{t('control.volume')}</label>
          <input type="range" min="0" max="100" value={Math.round(volume * 100)}
            onChange={(e) => commitVolume(Number(e.target.value) / 100)} style={{ width: '100%' }} aria-label="Volume" />
          <label className="field-label" htmlFor="fast-forward-volume">{t('control.fastForwardVolume')}</label>
          <div className="kv">
            <input type="range" id="fast-forward-volume" min="0" max="100" value={Math.round(fastVolume * 100)}
              onChange={(event) => {
                const value = Number(event.target.value) / 100;
                setFastVolume(value);
                window.clearTimeout(saveFastTimer.current);
                saveFastTimer.current = window.setTimeout(() => onSettings({ fastForwardVolume: value }), 250);
              }} style={{ width: '100%' }} />
            <b>{Math.round(fastVolume * 100)}%</b>
          </div>
          <label className="kv">
            <span>{t('control.muteHighSpeed')}</span>
            <input type="checkbox" checked={settings.muteHighSpeed}
              onChange={(event) => onSettings({ muteHighSpeed: event.target.checked })} data-testid="mute-high-speed" />
          </label>
        </div>

        <div className="group">
          <div className="group-title">{t('control.display')}</div>
          <label className="field-label">{t('control.zoom')}</label>
          <select id="zoom" value={settings.zoom} onChange={(e) => onSettings({ zoom: Number(e.target.value) })} data-testid="zoom">
            <option value="1">1× · 240×160</option>
            <option value="2">2× · 480×320</option>
            <option value="3">3× · 720×480</option>
            <option value="4">4× · 960×640</option>
          </select>
          <label className="field-label">{t('control.filter')}</label>
          <select id="filter" value={settings.filter} onChange={(e) => onSettings({ filter: e.target.value as AppSettings['filter'] })} data-testid="filter">
            <option value="pixelated">{t('control.filter.pixelated')}</option>
            <option value="smooth">{t('control.filter.smooth')}</option>
          </select>
        </div>

        <div className="group keyboard-settings">
          <h2 className="group-title">{t('control.keymap')}</h2>
          <KeyMapEditor settings={settings} onSettings={onSettings} />
          <h2 className="group-title shortcuts-heading">{t('key.shortcutFixed')}</h2>
          <div className="kv"><span>{t('save.quickSave')}</span><span>{FIXED_SHORTCUTS.quickSave}</span></div>
          <div className="kv"><span>{t('save.quickLoad')}</span><span>{FIXED_SHORTCUTS.quickLoad}</span></div>
          <div className="kv"><span>{t('key.spaceTap')}</span><span>{shortcutLabel(['Space'])}</span></div>
          <div className="kv"><span>{t('key.spaceHold')}</span><span>{shortcutLabel(['Space'])} · {settings.boostSpeed}×</span></div>
          {settings.advancedMode && <div className="kv"><span>{t('key.step')}</span><span>{shortcutLabel(['KeyN'])}</span></div>}
          <div className="kv"><span>{t('key.reset')}</span><span>Ctrl+R</span></div>
        </div>
      </div>
    </>
  );
}
