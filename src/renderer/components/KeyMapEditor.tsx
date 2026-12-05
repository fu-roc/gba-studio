import { useState } from 'react';
import { useI18n } from '../i18n';
import { BUTTON_LABELS, BUTTON_ORDER, buttonKeyLabel } from './keyLabels';
import { DEFAULT_SETTINGS, type AppSettings } from '../../shared/types';
import { FIXED_SHORTCUTS, isReservedGameKey } from '../../shared/shortcuts';

/**
 * 改键：点一个按钮进入监听，按下键盘任意键即绑定。
 * 原来 keyMap 能持久化但界面没有入口，用户只能看写死的提示。
 */
export function KeyMapEditor({ settings, onSettings }: {
  settings: AppSettings;
  onSettings: (patch: Partial<AppSettings>) => void;
}) {
  const { t } = useI18n();
  const [listening, setListening] = useState<string | null>(null);
  const [reserved, setReserved] = useState(false);

  const bind = (button: string, code: string) => {
    const next: Record<string, string> = {};
    // 一个键只绑一个按钮：先清掉这个 code 以及这个按钮的旧绑定
    for (const [existing, bound] of Object.entries(settings.keyMap) as [string, string][]) {
      if (existing === code || bound === button) continue;
      next[existing] = bound;
    }
    next[code] = button;
    onSettings({ keyMap: next });
  };

  return (
    <div className="keymap-editor">
      {BUTTON_ORDER.map((button) => (
        <div className="kv" key={button}>
          <span>{t(BUTTON_LABELS[button] ?? 'key.ab')}</span>
          <button
            className={'btn sm' + (listening === button ? ' on' : '')}
            data-testid={`keymap-${button}`}
            onClick={() => { setListening(button); setReserved(false); }}
            onKeyDown={(e) => {
              if (listening !== button) return;
              e.preventDefault();
              e.stopPropagation();
              // 组合键不作为游戏按键，和全局键盘处理保持一致
              if (e.ctrlKey || e.metaKey || e.altKey) return;
              if (e.code === FIXED_SHORTCUTS.exitFullscreen) {
                setListening(null);
                setReserved(false);
                return;
              }
              if (isReservedGameKey(e.code)) { setReserved(true); return; }
              bind(button, e.code);
              setListening(null);
              setReserved(false);
            }}
            onBlur={() => setListening((cur) => (cur === button ? null : cur))}
          >
            {listening === button ? t('key.pressKey') : buttonKeyLabel(settings.keyMap, button)}
          </button>
        </div>
      ))}
      {listening && reserved && <p className="note" role="status">{t('key.reserved')}</p>}
      <button className="btn sm" data-testid="keymap-reset"
        onClick={() => onSettings({ keyMap: { ...DEFAULT_SETTINGS.keyMap } })}>{t('key.resetDefaults')}</button>
    </div>
  );
}
