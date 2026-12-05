import { useEffect, useState } from 'react';
import { useI18n } from '../i18n';
import { api } from '../hooks/useApi';
import type { RomInfo } from '../../shared/types';
import { IconGame } from './Icons';

interface Props {
  romInfo: RomInfo | null;
  showGame: boolean;
}

export function TitleBar({ romInfo, showGame }: Props) {
  const { t } = useI18n();
  const [maximized, setMaximized] = useState(false);
  useEffect(() => api.onWinMaximized(setMaximized), []);
  const name = romInfo?.title || (romInfo?.romPath.split(/[\\/]/).pop() ?? '');
  const maxLabel = maximized ? t('titlebar.restore') : t('titlebar.maximize');

  return (
    <header className="titlebar">
      <div className="brand">
        <div className="logo"><IconGame size={19} /></div>
        <span className="name">{t('app.name')}</span>
      </div>
      <div className="doc-title" data-testid="doc-title" hidden={!name || !showGame}>
        {name ? <><b>{name}</b> · {romInfo?.platform}</> : t('titlebar.noGame')}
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
