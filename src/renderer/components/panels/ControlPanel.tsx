import React, { useEffect, useRef, useState } from 'react';
import { useI18n } from '../../i18n';
import type { EmulatorView } from '../Stage';
import type { AppSettings } from '../../../shared/types';
import { IconReset } from '../Icons';
import { KeyMapEditor } from '../KeyMapEditor';
import { shortcutLabel } from '../keyLabels';

interface Props {
  emu: EmulatorView;
  settings: AppSettings;
  onSettings: (patch: Partial<AppSettings>) => void;
}

const SPEEDS = [1, 2, 4, 8, 16];

export function ControlPanel({ emu, settings, onSettings }: Props) {
  const { t } = useI18n();
  // 音量滑块拖动时每次 change 都落盘会写几十次文件：先只改内存，停下来再持久化
  const [volume, setVolume] = useState(settings.volume ?? 0.7);
  const saveTimer = useRef(0);
  useEffect(() => { setVolume(settings.volume ?? 0.7); }, [settings.volume]);
  useEffect(() => () => window.clearTimeout(saveTimer.current), []);
  const commitVolume = (value: number) => {
    setVolume(value);
    window.clearTimeout(saveTimer.current);
    saveTimer.current = window.setTimeout(() => onSettings({ volume: value }), 250);
  };
  return (
    <>
      <div className="panel-head"><h2>{t('control.title')}</h2><p>{t('control.subtitle')}</p></div>
      <div className="panel-body">
        <div className="group">
          <div className="group-title">{t('control.playback')}</div>
          <div className="btn-row" style={{ marginBottom: 7 }}>
            <button className="btn sm" id="pause" style={{ flex: 1 }} onClick={emu.togglePlay} data-testid="pause">{t('control.pause')}</button>
            <button className="btn sm" id="step" style={{ flex: 1 }} onClick={emu.doStep} data-testid="step">{t('control.step')}</button>
          </div>
          <button className="btn" id="reset" onClick={emu.doReset}><IconReset size={15} /> {t('control.reset')}</button>
        </div>

        <div className="group">
          <div className="group-title">{t('control.speed')}</div>
          <div className="speed-group" id="speedRow" style={{ display: 'flex' }}>
            {SPEEDS.map((s) => (
              <button key={s} className={emu.speed === s ? 'on' : ''} data-speed={s}
                onClick={() => emu.setSpeed(s)}>{s}×</button>
            ))}
          </div>
        </div>

        <div className="group">
          <div className="group-title">{t('control.audio')}</div>
          <button className={'btn' + (emu.audioOn ? ' on' : '')} id="audioToggle" onClick={emu.toggleAudio} data-testid="audio-toggle">
            <span>{emu.audioOn ? t('control.audioOn') : t('control.audioOff')}</span>
          </button>
          <label className="field-label">{t('control.audio')}</label>
          <input type="range" min="0" max="100" value={Math.round(volume * 100)}
            onChange={(e) => commitVolume(Number(e.target.value) / 100)} style={{ width: '100%' }} aria-label="Volume" />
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

        <div className="group">
          <div className="group-title">{t('control.keymap')}</div>
          <KeyMapEditor settings={settings} onSettings={onSettings} />
          <div className="group-title" style={{ marginTop: 10 }}>{t('key.shortcutFixed')}</div>
          <div className="kv"><span>{t('key.pauseStep')}</span><span>{shortcutLabel(['Space', 'KeyN'])}</span></div>
          <div className="kv"><span>{t('key.reset')}</span><span>Ctrl+R</span></div>
        </div>
      </div>
    </>
  );
}
