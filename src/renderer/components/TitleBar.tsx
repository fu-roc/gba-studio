import React, { useEffect, useState } from 'react';
import { useI18n } from '../i18n';
import { api } from '../hooks/useApi';
import type { RomInfo } from '../../shared/types';

interface Props {
  romInfo: RomInfo | null;
  version: string;
}

export function TitleBar({ romInfo, version }: Props) {
  const { t } = useI18n();
  const [maximized, setMaximized] = useState(false);
  useEffect(() => api.onWinMaximized(setMaximized), []);
  const name = romInfo?.title || (romInfo?.romPath.split(/[\\/]/).pop() ?? '');
  const maxLabel = maximized ? t('titlebar.restore') : t('titlebar.maximize');

  return (
    <header className="titlebar">
      <div className="brand">
        <div className="logo">
          <svg viewBox="0 0 24 24" fill="none"><path d="M6 8h12a4 4 0 0 1 4 4v1a4 4 0 0 1-4 4h-1.2a2 2 0 0 1-1.6-.8l-.8-1.1a2 2 0 0 0-1.6-.8h-2.6a2 2 0 0 0-1.6.8l-.8 1.1a2 2 0 0 1-1.6.8H6a4 4 0 0 1-4-4v-1a4 4 0 0 1 4-4Z" stroke="#fff" strokeWidth="1.7"/><circle cx="8" cy="13" r="1.2" fill="#fff"/><circle cx="16" cy="13" r="1.2" fill="#fff"/></svg>
        </div>
        <span className="name">{t('app.name')}</span>
        <span className="ver">v{version}</span>
      </div>
      <div className="divider" />
      <div className="doc-title" data-testid="doc-title">
        {name ? <><b>{name}</b> — {romInfo?.platform}</> : <><b>{t('titlebar.noGame')}</b> — {t('titlebar.chooseRom')}</>}
      </div>
      <div className="window-controls">
        <button className="wbtn" onClick={() => api.winMin()} title={t('titlebar.minimize')} aria-label={t('titlebar.minimize')}>
          <svg viewBox="0 0 12 12"><path d="M2 6h8" stroke="currentColor" strokeWidth="1.2"/></svg>
        </button>
        <button className="wbtn" onClick={() => api.winMax()} title={maxLabel} aria-label={maxLabel} data-testid="win-max">
          {maximized ? (
            <svg viewBox="0 0 12 12"><path d="M4.5 2.5h5v5" fill="none" stroke="currentColor" strokeWidth="1.1"/><rect x="2.5" y="4.5" width="5" height="5" fill="none" stroke="currentColor" strokeWidth="1.1"/></svg>
          ) : (
            <svg viewBox="0 0 12 12"><rect x="2.5" y="2.5" width="7" height="7" fill="none" stroke="currentColor" strokeWidth="1.1"/></svg>
          )}
        </button>
        <button className="wbtn close" onClick={() => api.winClose()} title={t('titlebar.close')} aria-label={t('titlebar.close')}>
          <svg viewBox="0 0 12 12"><path d="M2.5 2.5l7 7m0-7-7 7" stroke="currentColor" strokeWidth="1.2"/></svg>
        </button>
      </div>
    </header>
  );
}
