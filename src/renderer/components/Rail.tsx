import React from 'react';
import { useI18n, type StringKey } from '../i18n';
import { IconGame, IconControl, IconSave, IconCheat, IconDebug, IconSettings } from './Icons';

export type PanelId = 'game' | 'control' | 'save' | 'cheat' | 'debug' | 'settings';
export type StatusKind = 'idle' | 'on' | 'pause' | 'err';

interface Props {
  active: PanelId;
  onChange: (id: PanelId) => void;
  advancedMode: boolean;
  status: StatusKind;
}

const NAV: { id: PanelId; label: StringKey; Icon: React.FC<{ size?: number }>; advanced?: boolean }[] = [
  { id: 'game', label: 'nav.game', Icon: IconGame },
  { id: 'control', label: 'nav.control', Icon: IconControl },
  { id: 'save', label: 'nav.save', Icon: IconSave },
  { id: 'cheat', label: 'nav.cheat', Icon: IconCheat },
  { id: 'debug', label: 'nav.debug', Icon: IconDebug, advanced: true },
  { id: 'settings', label: 'nav.settings', Icon: IconSettings },
];

export function Rail({ active, onChange, advancedMode, status }: Props) {
  const { t } = useI18n();
  const items = NAV.filter((n) => !n.advanced || advancedMode);
  return (
    <nav className="rail">
      {items.map(({ id, label, Icon }) => (
        <button key={id} className={'rail-item' + (active === id ? ' active' : '')}
          data-panel={id} title={t(label)} aria-label={t(label)} aria-current={active === id}
          onClick={() => onChange(id)}>
          <Icon size={19} />
          <span>{t(label)}</span>
        </button>
      ))}
      <div className="rail-spacer" />
      <div className="rail-bottom"><div className={'rail-dot' + (status === 'idle' ? '' : ' ' + status)} data-testid="rail-dot" /></div>
    </nav>
  );
}
