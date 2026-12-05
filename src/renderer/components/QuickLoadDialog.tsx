import { useEffect, useRef } from 'react';
import { useI18n } from '../i18n';

export function QuickLoadDialog({ onCancel, onConfirm }: { onCancel: () => void; onConfirm: () => void }) {
  const { t } = useI18n();
  const ref = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const dialog = ref.current;
    dialog?.showModal();
    return () => dialog?.close();
  }, []);

  return (
    <dialog ref={ref} className="onboarding quick-load-dialog" aria-labelledby="quick-load-title"
      aria-describedby="quick-load-hint" data-testid="quick-load-confirmation"
      onCancel={(event) => { event.preventDefault(); onCancel(); }}>
      <h1 id="quick-load-title">{t('save.quickLoadTitle')}</h1>
      <p id="quick-load-hint">{t('save.quickLoadHint')}</p>
      <div className="onboard-actions">
        <button className="btn" onClick={onCancel} data-testid="quick-load-cancel">{t('save.cancel')}</button>
        <button className="btn primary" onClick={onConfirm} data-testid="quick-load-confirm">{t('save.load')}</button>
      </div>
    </dialog>
  );
}
