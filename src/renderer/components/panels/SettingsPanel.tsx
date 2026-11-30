import React, { useEffect, useState } from 'react';
import { useI18n, type Lang } from '../../i18n';
import { api } from '../../hooks/useApi';
import type { AppSettings, ThemeMode, UpdateState } from '../../../shared/types';
import { IconDownload } from '../Icons';

interface Props {
  settings: AppSettings;
  onSettings: (patch: Partial<AppSettings>) => void;
}

export function SettingsPanel({ settings, onSettings }: Props) {
  const { t } = useI18n();
  const [version, setVersion] = useState('');
  const [dataDir, setDataDir] = useState<{ path: string; portable: boolean } | null>(null);
  const [update, setUpdate] = useState<UpdateState>({ status: 'idle' });

  useEffect(() => {
    void api.getAppInfo().then((i) => setVersion(i.version));
    void api.getDataDir().then(setDataDir);
    // 检查结果是通过 update-state 事件回来的，invoke 本身只返回 checking
    return api.onUpdateState(setUpdate);
  }, []);

  const updateMsg = (() => {
    switch (update.status) {
      case 'available': return `${t('settings.updateAvailable')} ${update.version ?? ''}`;
      case 'not-available': return t('settings.updateNotAvailable');
      case 'unavailable': return t('settings.updateUnavailable');
      case 'downloading': return `${t('settings.updateDownloading')} ${Math.round(update.percent ?? 0)}%`;
      case 'downloaded': return t('settings.updateDownloaded');
      case 'error': return update.error ?? '';
      case 'checking': return '…';
      default: return '';
    }
  })();

  return (
    <>
      <div className="panel-head"><h2>{t('settings.title')}</h2><p>{t('settings.subtitle')}</p></div>
      <div className="panel-body">
        <div className="group">
          <div className="group-title">{t('settings.language')}</div>
          <select value={settings.language} onChange={(e) => onSettings({ language: e.target.value as Lang })} data-testid="language">
            <option value="zh-CN">简体中文</option>
            <option value="en-US">English</option>
          </select>
        </div>

        <div className="group">
          <div className="group-title">{t('settings.theme')}</div>
          <select value={settings.theme} onChange={(e) => onSettings({ theme: e.target.value as ThemeMode })} data-testid="theme">
            <option value="system">{t('settings.themeSystem')}</option>
            <option value="light">{t('settings.themeLight')}</option>
            <option value="dark">{t('settings.themeDark')}</option>
          </select>
        </div>

        <div className="group">
          <div className="group-title">{t('settings.general')}</div>
          <label className="check-row"><input type="checkbox" checked={settings.autoResume}
            onChange={(e) => onSettings({ autoResume: e.target.checked })} /> {t('settings.autoResume')}</label>
          <label className="check-row"><input type="checkbox" checked={settings.checkUpdates}
            onChange={(e) => onSettings({ checkUpdates: e.target.checked })} /> {t('settings.checkUpdates')}</label>
          <label className="check-row"><input type="checkbox" checked={settings.gamepadEnabled}
            onChange={(e) => onSettings({ gamepadEnabled: e.target.checked })} /> {t('settings.gamepad')}</label>
        </div>

        <div className="group">
          <div className="group-title">{t('settings.advanced')}</div>
          <label className="check-row"><input type="checkbox" checked={settings.advancedMode}
            onChange={(e) => onSettings({ advancedMode: e.target.checked })} data-testid="advanced-mode" /> {t('settings.advancedMode')}</label>
        </div>

        <div className="group">
          <div className="group-title">{t('settings.about')}</div>
          <div className="kv"><span>{t('settings.version')}</span><span>v{version}</span></div>
          <div className="kv"><span>{t('settings.dataDir')}</span><span title={dataDir?.path}>{dataDir?.portable ? t('settings.portable') : t('settings.installed')}</span></div>
          <div className="kv"><span>{t('settings.license')}</span><span>MIT</span></div>
          <button className="btn" style={{ marginTop: 10 }} onClick={() => void api.checkUpdates().then(setUpdate)} data-testid="check-updates">
            <IconDownload size={15} /> {t('settings.checkUpdate')}
          </button>
          {updateMsg && <div className="note" style={{ marginTop: 8 }}>{updateMsg}</div>}
        </div>
      </div>
    </>
  );
}
