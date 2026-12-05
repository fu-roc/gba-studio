import { useEffect, useRef, useState } from 'react';
import { useI18n } from '../i18n';
import { api } from '../hooks/useApi';
import { IconFolder, IconGame } from './Icons';

export function Onboarding({ onComplete }: { onComplete: () => void }) {
  const { t } = useI18n();
  const dialog = useRef<HTMLDialogElement>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(false);

  useEffect(() => {
    const modal = dialog.current;
    modal?.showModal();
    return () => modal?.close();
  }, []);

  const finish = async (browse: boolean) => {
    if (busy) return;
    setBusy(true);
    setError(false);
    try {
      if (browse) {
        const result = await api.openRom();
        if (!result) return;
        if (!result.ok) { setError(true); return; }
      }
      await api.setOnboardingDone();
      onComplete();
    } catch { setError(true); }
    finally { setBusy(false); }
  };

  return (
    <dialog ref={dialog} className="onboarding" aria-labelledby="welcome-title" data-testid="onboarding"
      onCancel={(event) => { event.preventDefault(); void finish(false); }}>
      <div className="onboard-logo"><IconGame size={32} /></div>
      <h1 id="welcome-title">{t('onboard.welcome')}</h1>
      <p>{t('onboard.selectRomBody')}</p>
      <p className="onboard-note">{t('onboard.disclaimerBody')}</p>
      {error && <p className="onboard-error" role="alert">{t('game.loadHint')}</p>}
      <div className="onboard-actions">
        <button className="btn primary" onClick={() => void finish(true)} disabled={busy} data-testid="onboard-browse">
          <IconFolder size={17} /> {t('game.openRom')}
        </button>
        <button className="btn" onClick={() => void finish(false)} disabled={busy} data-testid="onboard-skip">
          {t('onboard.skip')}
        </button>
      </div>
    </dialog>
  );
}
