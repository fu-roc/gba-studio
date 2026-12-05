import { useI18n } from '../i18n';
import { IconVolume } from './Icons';
import type { StatusKind } from './Rail';

interface Props {
  message: string;
  status: StatusKind;
  speed: number;
  audioOn: boolean;
  visible: boolean;
}

export function StatusBar({ message, status, speed, audioOn, visible }: Props) {
  const { t } = useI18n();
  return (
    <footer className="statusbar" hidden={!visible}>
      <div className="sb-left" role="status">
        <span className={'sb-dot' + (status ? ' ' + status : '')} data-testid="sb-dot" />
        <span className="sb-msg" data-testid="sb-msg">{message}</span>
      </div>
      <div className="sb-right" hidden={status === 'idle'}>
        <span>{t('status.speed')} <b data-testid="sb-speed">{speed}×</b></span>
        {!audioOn && <span><IconVolume size={14} muted />{t('status.off')}</span>}
      </div>
    </footer>
  );
}
