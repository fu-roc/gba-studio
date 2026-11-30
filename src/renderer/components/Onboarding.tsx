import React, { useState } from 'react';
import { useI18n } from '../i18n';
import { api } from '../hooks/useApi';
import { IconFolder } from './Icons';
import { buttonKeyLabel } from './keyLabels';

interface Props {
  onComplete: () => void;
  /** 当前键位：引导里的速查表要跟着改键走，不能再写死 Z / X */
  keyMap: Record<string, string>;
}

/** 三步引导：版权声明 → ROM 选择 → 键位速查 */
export function Onboarding({ onComplete, keyMap }: Props) {
  const { t } = useI18n();
  const [step, setStep] = useState(0);
  const [error, setError] = useState('');

  const browse = async () => {
    const result = await api.openRom();
    if (result && result.ok) {
      await api.setOnboardingDone();
      onComplete();
    } else if (result && !result.ok) {
      // 加载失败：留在这一步并说明原因，用户可以换一个文件
      setError(result.error);
    }
  };

  const skip = async () => {
    await api.setOnboardingDone();
    onComplete();
  };

  return (
    <div className="onboarding" data-testid="onboarding">
      <div className="onboard-card">
        <div className="onboard-logo">
          <svg viewBox="0 0 24 24" fill="none" width="36" height="36"><path d="M6 8h12a4 4 0 0 1 4 4v1a4 4 0 0 1-4 4h-1.2a2 2 0 0 1-1.6-.8l-.8-1.1a2 2 0 0 0-1.6-.8h-2.6a2 2 0 0 0-1.6.8l-.8 1.1a2 2 0 0 1-1.6.8H6a4 4 0 0 1-4-4v-1a4 4 0 0 1 4-4Z" stroke="#fff" strokeWidth="1.6"/><circle cx="8" cy="13" r="1.2" fill="#fff"/><circle cx="16" cy="13" r="1.2" fill="#fff"/></svg>
        </div>
        <h1>{t('onboard.welcome')}</h1>
        <div className="onboard-steps">
          <span className={step === 0 ? 'on' : step > 0 ? 'done' : ''} />
          <span className={step === 1 ? 'on' : step > 1 ? 'done' : ''} />
          <span className={step === 2 ? 'on' : ''} />
        </div>

        {step === 0 && (
          <div className="onboard-step" data-testid="onboard-step-0">
            <div className="onboard-icon">!</div>
            <h2>{t('onboard.disclaimer')}</h2>
            <p>{t('onboard.disclaimerBody')}</p>
          </div>
        )}

        {step === 1 && (
          <div className="onboard-step" data-testid="onboard-step-1">
            <div className="onboard-icon"><IconFolder size={26} /></div>
            <h2>{t('onboard.selectRom')}</h2>
            <p>{t('onboard.selectRomBody')}</p>
            <button className="btn primary" onClick={() => void browse()} data-testid="onboard-browse">
              <IconFolder size={15} /> {t('onboard.browse')}
            </button>
            {error && <div className="onboard-error" role="alert" data-testid="onboard-error">{t('onboard.loadFail')} · {error}</div>}
          </div>
        )}

        {step === 2 && (
          <div className="onboard-step" data-testid="onboard-step-2">
            <h2>{t('onboard.keys')}</h2>
            <p>{t('onboard.keysBody')}</p>
            <div className="key-grid">
              <div><span>{t('key.up')} {t('key.down')} {t('key.left')} {t('key.right')}</span>
                <b>{[keyMap['ArrowUp'], keyMap['ArrowDown'], keyMap['ArrowLeft'], keyMap['ArrowRight']].filter(Boolean).length ? '↑ ↓ ← →' : '—'}</b></div>
              <div><span>{t('key.ab')}</span><b>{buttonKeyLabel(keyMap, 'A')} / {buttonKeyLabel(keyMap, 'B')}</b></div>
              <div><span>{t('key.lr')}</span><b>{buttonKeyLabel(keyMap, 'L')} / {buttonKeyLabel(keyMap, 'R')}</b></div>
              <div><span>{t('key.startSelect')}</span><b>{buttonKeyLabel(keyMap, 'START')} / {buttonKeyLabel(keyMap, 'SELECT')}</b></div>
              <div><span>{t('key.spaceTap')}</span><b>Space</b></div>
              <div><span>{t('key.spaceHold')}</span><b>Space</b></div>
              <div><span>{t('key.step')}</span><b>N</b></div>
              <div><span>{t('key.reset')}</span><b>Ctrl+R</b></div>
            </div>
          </div>
        )}

        <div className="onboard-actions">
          {step > 0 && <button className="btn sm" onClick={() => setStep((s) => s - 1)}>{t('onboard.back')}</button>}
          <button className="btn sm" data-testid="onboard-skip" onClick={() => void skip()}>{t('onboard.skip')}</button>
          {step < 2 ? (
            <button className="btn primary sm" onClick={() => setStep((s) => s + 1)} data-testid="onboard-next">{t('onboard.next')}</button>
          ) : (
            <button className="btn primary sm" onClick={() => void skip()} data-testid="onboard-start">{t('onboard.start')}</button>
          )}
        </div>
      </div>
    </div>
  );
}
