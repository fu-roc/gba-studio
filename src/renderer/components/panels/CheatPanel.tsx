import { useCallback, useEffect, useState } from 'react';
import { useI18n } from '../../i18n';
import { api } from '../../hooks/useApi';
import type { CheatRule, CheatWidth } from '../../../shared/types';
import { parseAddress } from '../../../shared/address';

interface Props {
  onToast: (msg: string) => void;
  romLoaded: boolean;
}

export function CheatPanel({ onToast, romLoaded }: Props) {
  const { t } = useI18n();
  const [list, setList] = useState<CheatRule[]>([]);
  const [label, setLabel] = useState('');
  const [address, setAddress] = useState('');
  const [width, setWidth] = useState<CheatWidth>(32);
  const [value, setValue] = useState('999999');
  /** 正在编辑的规则 id：列表里就地改名称 / 地址 / 位宽 / 数值 */
  const [editingId, setEditingId] = useState<number | null>(null);
  const [draft, setDraft] = useState({ label: '', address: '', width: 32 as CheatWidth, value: '' });

  const refresh = useCallback(() => {
    void api.listCheats().then(setList).catch(() => setList([]));
  }, []);
  useEffect(() => { refresh(); }, [refresh]);

  const writeFailed = () => onToast(t('cheat.writeFail'));

  const add = async () => {
    const addr = parseAddress(address);
    // 0x00000000 也是合法地址，不能用真假值判断
    if (addr === null) { onToast(t('cheat.invalidAddr')); return; }
    const num = Number(value.trim());
    if (value.trim() === '' || !Number.isFinite(num)) { onToast(t('cheat.invalidValue')); return; }
    try {
      await api.addCheat({ label: label.trim() || t('cheat.unnamed'), address: addr, width, value: num >>> 0, enabled: true });
      setLabel(''); setAddress('');
      onToast(t('cheat.added'));
      refresh();
    } catch { writeFailed(); }
  };

  const toggle = async (rule: CheatRule) => {
    try {
      if (await api.updateCheat(rule.id, { enabled: !rule.enabled })) refresh();
      else writeFailed();
    } catch { writeFailed(); }
  };

  const startEdit = (rule: CheatRule) => {
    setEditingId(rule.id);
    setDraft({
      label: rule.label,
      address: '0x' + rule.address.toString(16).toUpperCase().padStart(8, '0'),
      width: rule.width,
      value: String(rule.value),
    });
  };

  const saveEdit = async (rule: CheatRule) => {
    const addr = parseAddress(draft.address);
    if (addr === null) { onToast(t('cheat.invalidAddr')); return; }
    const num = Number(draft.value.trim());
    if (draft.value.trim() === '' || !Number.isFinite(num)) { onToast(t('cheat.invalidValue')); return; }
    try {
      const updated = await api.updateCheat(rule.id, {
        label: draft.label.trim() || t('cheat.unnamed'),
        address: addr,
        width: draft.width,
        value: num >>> 0,
      });
      if (!updated) { writeFailed(); return; }
      setEditingId(null);
      onToast(t('cheat.updated'));
      refresh();
    } catch { writeFailed(); }
  };

  return (
    <>
      <div className="panel-head"><h1>{t('cheat.title')}</h1><p>{t('cheat.subtitle')}</p></div>
      <div className="panel-body preferences-grid">
        <div className="group">
          <div className="group-title">{t('cheat.add')}</div>
          {!romLoaded && <div className="empty" data-testid="cheat-need-rom">{t('cheat.needRom')}</div>}
          <label className="field-label">{t('cheat.label')}</label>
          <input type="text" id="cheatLabel" value={label} disabled={!romLoaded} onChange={(e) => setLabel(e.target.value)} placeholder={t('cheat.unnamed')} />
          <label className="field-label">{t('cheat.address')}</label>
          <input type="text" id="cheatAddr" value={address} disabled={!romLoaded} onChange={(e) => setAddress(e.target.value)} placeholder="0x02002518" />
          <div style={{ display: 'flex', gap: 8 }}>
            <div style={{ flex: 1 }}>
              <label className="field-label">{t('cheat.width')}</label>
              <select id="cheatWidth" value={width} disabled={!romLoaded} onChange={(e) => setWidth(Number(e.target.value) as CheatWidth)}>
                <option value="8">8 bit</option><option value="16">16 bit</option><option value="32">32 bit</option>
              </select>
            </div>
            <div style={{ flex: 1 }}>
              <label className="field-label">{t('cheat.value')}</label>
              <input type="number" id="cheatValue" value={value} disabled={!romLoaded} onChange={(e) => setValue(e.target.value)} />
            </div>
          </div>
          <button className="btn primary" id="addCheat" style={{ marginTop: 12 }} disabled={!romLoaded} onClick={() => void add()} data-testid="add-cheat">{t('cheat.addBtn')}</button>
        </div>

        <div className="group">
          <div className="group-title">{t('cheat.list')}</div>
          <div id="cheatList" data-testid="cheat-list">
            {list.length ? list.map((c) => (
              <div className="cheat-card" data-id={c.id} key={c.id}>
                <div className="ch">
                  <button className={'toggle' + (c.enabled ? ' on' : '')} role="switch" aria-checked={c.enabled}
                    aria-label={c.enabled ? t('cheat.disable') : t('cheat.enable')} data-act="toggle" onClick={() => void toggle(c)} />
                  <div className={'cl' + (c.enabled ? '' : ' off')}>{c.label}</div>
                  <button className="btn sm" data-act="edit" onClick={() => (editingId === c.id ? setEditingId(null) : startEdit(c))}>{t('cheat.edit')}</button>
                  <button className="btn sm danger" data-act="remove" onClick={() => void api.removeCheat(c.id).then((ok) => {
                    if (ok) refresh();
                    else writeFailed();
                  }).catch(writeFailed)}>{t('cheat.remove')}</button>
                </div>
                {editingId === c.id ? (
                  <div className="cheat-edit" data-act="edit-form">
                    <input type="text" aria-label={t('cheat.label')} value={draft.label}
                      onChange={(e) => setDraft({ ...draft, label: e.target.value })} />
                    <div style={{ display: 'flex', gap: 8 }}>
                      <input type="text" aria-label={t('cheat.address')} value={draft.address}
                        onChange={(e) => setDraft({ ...draft, address: e.target.value })} style={{ flex: 1 }} />
                      <select aria-label={t('cheat.width')} value={draft.width}
                        onChange={(e) => setDraft({ ...draft, width: Number(e.target.value) as CheatWidth })}>
                        <option value="8">8 bit</option><option value="16">16 bit</option><option value="32">32 bit</option>
                      </select>
                      <input type="number" aria-label={t('cheat.value')} value={draft.value}
                        onChange={(e) => setDraft({ ...draft, value: e.target.value })} style={{ flex: 1 }} />
                    </div>
                    <div style={{ display: 'flex', gap: 8, marginTop: 8 }}>
                      <button className="btn sm primary" data-act="save" onClick={() => void saveEdit(c)}>{t('cheat.save')}</button>
                      <button className="btn sm" data-act="cancel" onClick={() => setEditingId(null)}>{t('cheat.cancel')}</button>
                    </div>
                  </div>
                ) : (
                  <div className="ca">0x{c.address.toString(16).toUpperCase().padStart(8, '0')} · {c.width}bit · {c.value}</div>
                )}
              </div>
            )) : <div className="empty">{t('cheat.none')}</div>}
          </div>
        </div>

        <div className="group">
          <div className="group-title">{t('cheat.title')}</div>
          <div className="note">{t('cheat.note')}</div>
        </div>
      </div>
    </>
  );
}
