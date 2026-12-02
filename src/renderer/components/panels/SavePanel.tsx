import React, { useCallback, useEffect, useState } from 'react';
import { useI18n, type Lang } from '../../i18n';
import { api } from '../../hooks/useApi';
import type { SlotInfo } from '../../../shared/types';

interface Props {
  onToast: (msg: string) => void;
  refreshKey: number;
  romLoaded: boolean;
}

function fmtSize(n: number): string {
  return n > 1048576 ? (n / 1048576).toFixed(1) + ' MB' : Math.round(n / 1024) + ' KB';
}
function fmtTime(ms: number, lang: Lang): string {
  return ms ? new Date(ms).toLocaleString(lang === 'zh-CN' ? 'zh-CN' : 'en-US', { hour12: false }) : '';
}

export function SavePanel({ onToast, refreshKey, romLoaded }: Props) {
  const { t, lang } = useI18n();
  const [slots, setSlots] = useState<SlotInfo[]>([]);
  // 槽里已有存档时要先确认：手滑点一下就把几十小时的进度覆盖掉，太伤了
  const [confirmSlot, setConfirmSlot] = useState(0);

  const refresh = useCallback(() => {
    void api.listStates().then(setSlots).catch(() => setSlots([]));
  }, []);
  useEffect(() => { refresh(); }, [refresh, refreshKey]);
  // 切换游戏 / 刷新列表后，上一轮的确认态不该还挂着
  useEffect(() => { setConfirmSlot(0); }, [refreshKey]);

  const act = async (slot: number, action: 'save' | 'load' | 'export' | 'import') => {
    let ok = false;
    let msg = '';
    if (action === 'save') { ok = await api.saveState(slot); msg = ok ? `${t('save.saved')} ${slot}` : t('save.saveFail'); }
    if (action === 'load') { ok = await api.loadState(slot); msg = ok ? `${t('save.loaded')} ${slot}` : t('save.loadFail'); }
    // 导出 / 导入失败时也要有反馈，否则用户以为点了没反应
    if (action === 'export') { ok = await api.exportState(slot); msg = ok ? t('save.exported') : t('save.exportFail'); }
    if (action === 'import') { ok = await api.importState(slot); msg = ok ? t('save.imported') : t('save.importFail'); }
    if (msg) onToast(msg);
    setConfirmSlot(0);
    refresh();
  };

  const startSave = (slot: number, hasSave: boolean) => {
    if (hasSave) { setConfirmSlot(slot); return; }
    setConfirmSlot(0);
    void act(slot, 'save');
  };

  return (
    <>
      <div className="panel-head"><h2>{t('save.title')}</h2><p>{t('save.subtitle')}</p></div>
      <div className="panel-body">
        <div className="group">
          <div className="group-title">{t('save.instant')}</div>
          {!romLoaded && <div className="empty" data-testid="save-need-rom">{t('save.needRom')}</div>}
          <div id="slots" data-testid="slots">
            {slots.map((s) => (
              <div className="slot" key={s.slot}>
                <div className="sn">{s.slot}</div>
                <div className="st">{s.size ? `${fmtTime(s.mtime, lang)} · ${fmtSize(s.size)}` : t('save.empty')}</div>
                <div className="so">
                  <button className="btn sm" data-act="save" data-slot={s.slot} disabled={!romLoaded} onClick={() => startSave(s.slot, s.size > 0)}>{t('save.save')}</button>
                  <button className="btn sm" data-act="load" data-slot={s.slot} disabled={!romLoaded || !s.size} onClick={() => void act(s.slot, 'load')}>{t('save.load')}</button>
                  <button className="btn sm" data-act="export" data-slot={s.slot} disabled={!s.size} onClick={() => void act(s.slot, 'export')}>{t('save.export')}</button>
                  <button className="btn sm" data-act="import" data-slot={s.slot} disabled={!romLoaded} onClick={() => void act(s.slot, 'import')}>{t('save.import')}</button>
                </div>
                {confirmSlot === s.slot && (
                  <div className="slot-confirm" data-testid="save-confirm" data-slot={s.slot}>
                    <span>{t('save.overwriteHint')}</span>
                    <button className="btn sm danger" data-act="confirm-save" data-slot={s.slot} onClick={() => void act(s.slot, 'save')}>{t('save.overwrite')}</button>
                    <button className="btn sm" data-act="cancel-save" data-slot={s.slot} onClick={() => setConfirmSlot(0)}>{t('save.cancel')}</button>
                  </div>
                )}
              </div>
            ))}
          </div>
          <button className="btn" id="refreshSlots" style={{ marginTop: 8 }} onClick={refresh}>{t('save.refresh')}</button>
        </div>
        <div className="group">
          <div className="group-title">{t('save.screenshot')}</div>
          <button className="btn" id="shot" onClick={async () => {
            const p = await api.screenshot();
            if (p) onToast(`${t('status.savedShot')} · ${p.split(/[\\/]/).pop()}`);
          }}>{t('save.screenshotBtn')}</button>
        </div>
        <div className="group">
          <div className="group-title">{t('save.title')}</div>
          <div className="note">{t('save.note')}</div>
        </div>
      </div>
    </>
  );
}
