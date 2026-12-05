import React from 'react';
import { useI18n, type StringKey } from '../i18n';
import { IconGame, IconLibrary, IconControl, IconCheat, IconDebug, IconSettings } from './Icons';

export type PanelId = 'game' | 'play' | 'control' | 'cheat' | 'debug' | 'settings';
export type StatusKind = 'idle' | 'on' | 'pause' | 'err';

interface Props {
  active: PanelId;
  onChange: (id: PanelId) => void;
  advancedMode: boolean;
}

const NAV: { id: PanelId; label: StringKey; Icon: React.FC<{ size?: number }>; advanced?: boolean }[] = [
  { id: 'game', label: 'nav.game', Icon: IconLibrary },
  { id: 'play', label: 'nav.play', Icon: IconGame },
  { id: 'control', label: 'nav.control', Icon: IconControl },
  { id: 'cheat', label: 'nav.cheat', Icon: IconCheat, advanced: true },
  { id: 'debug', label: 'nav.debug', Icon: IconDebug, advanced: true },
  { id: 'settings', label: 'nav.settings', Icon: IconSettings },
];

export function Rail({ active, onChange, advancedMode }: Props) {
  const { t } = useI18n();
  const items = NAV.filter((n) => !n.advanced || advancedMode);
  return (
    <nav className="rail" aria-label={t('nav.label')}>
      {items.map(({ id, label, Icon }) => (
        <button key={id} className={'rail-item' + (active === id ? ' active' : '')}
          data-panel={id} title={t(label)} aria-current={active === id ? 'page' : undefined}
          onClick={() => onChange(id)}>
          <Icon size={18} />
          <span>{t(label)}</span>
        </button>
      ))}
    </nav>
  );
}
