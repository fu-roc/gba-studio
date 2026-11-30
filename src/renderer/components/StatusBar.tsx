import React, { useEffect, useState } from 'react';
import { useI18n, type Lang } from '../i18n';
import type { StatusKind } from './Rail';

interface Props {
  message: string;
  status: StatusKind;
  romCode: string;
  speed: number;
  audioOn: boolean;
  lang: Lang;
}

export function StatusBar({ message, status, romCode, speed, audioOn, lang }: Props) {
  const { t } = useI18n();
  const [time, setTime] = useState('');
  useEffect(() => {
    const tick = () => setTime(new Date().toLocaleTimeString(lang === 'zh-CN' ? 'zh-CN' : 'en-US', { hour12: false }));
    tick();
    const id = window.setInterval(tick, 1000);
    return () => window.clearInterval(id);
  }, [lang]);

  return (
    <footer className="statusbar">
      <div className="sb-left">
        <span className={'sb-dot' + (status ? ' ' + status : '')} data-testid="sb-dot" />
        <span className="sb-msg" data-testid="sb-msg">{message}</span>
      </div>
      <div className="sb-right">
        <span>{t('status.rom')} <b>{romCode || '—'}</b></span>
        <span>{t('status.speed')} <b data-testid="sb-speed">{speed}×</b></span>
        <span>{t('status.audio')} <b>{audioOn ? t('status.on') : t('status.off')}</b></span>
        <span>{time}</span>
      </div>
    </footer>
  );
}
