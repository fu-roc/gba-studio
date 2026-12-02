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
  // 覆盖存档 / 读档都要先确认：手滑点一下就把几十小时的进度盖掉或丢掉，太伤了
  const [pending, setPending] = useState<{ slot: number; action: 'save' | 'load' } | null>(null);

  const refresh = useCallback(() => {
    void api.listStates().then(setSlots).catch(() => setSlots([]));
  }, []);
  useEffect(() => { refresh(); }, [refresh, refreshKey]);
  // 切换游戏 / 刷新列表后，上一轮的确认态不该还挂着
  useEffect(() => { setPending(null); }, [refreshKey]);

  const act = async (slot: number, action: 'save' | 'load' | 'export' | 'import') => {
    let ok = false;
    let msg = '';
    if (action === 'save') { ok = await api.saveState(slot); msg = ok ? `${t('save.saved')} ${slot}` : t('save.saveFail'); }
    if (action === 'load') { ok = await api.loadState(slot); msg = ok ? `${t('save.loaded')} ${slot}` : t('save.loadFail'); }
    // 导出 / 导入失败时也要有反馈，否则用户以为点了没反应
    if (action === 'export') { ok = await api.exportState(slot); msg = ok ? t('save.exported') : t('save.exportFail'); }
    if (action === 'import') { ok = await api.importState(slot); msg = ok ? t('save.imported') : t('save.importFail'); }
    if (msg) onToast(msg);
    setPending(null);
    refresh();
  };

  // 读档会丢掉「上次存档之后」的进度，所以只要槽里有存档就得确认；空槽直接存则不用
  const startAction = (slot: number, action: 'save' | 'load', hasSave: boolean) => {
    if (action === 'load' || hasSave) { setPending({ slot, action }); return; }
    setPending(null);
    void act(slot, action);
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
                  <button className="btn sm" data-act="save" data-slot={s.slot} disabled={!romLoaded} onClick={() => startAction(s.slot, 'save', s.size > 0)}>{t('save.save')}</button>
                  <button className="btn sm" data-act="load" data-slot={s.slot} disabled={!romLoaded || !s.size} onClick={() => startAction(s.slot, 'load', true)}>{t('save.load')}</button>
                  <button className="btn sm" data-act="export" data-slot={s.slot} disabled={!s.size} onClick={() => void act(s.slot, 'export')}>{t('save.export')}</button>
                  <button className="btn sm" data-act="import" data-slot={s.slot} disabled={!romLoaded} onClick={() => void act(s.slot, 'import')}>{t('save.import')}</button>
                </div>
                {pending?.slot === s.slot && (
                  <div className="slot-confirm" data-testid={pending.action === 'save' ? 'save-confirm' : 'load-confirm'} data-slot={s.slot}>
                    <span>{pending.action === 'save' ? t('save.overwriteHint') : t('save.loadHint')}</span>
                    <button className="btn sm danger" data-act={pending.action === 'save' ? 'confirm-save' : 'confirm-load'} data-slot={s.slot} onClick={() => void act(s.slot, pending.action)}>{pending.action === 'save' ? t('save.overwrite') : t('save.load')}</button>
                    <button className="btn sm" data-act="cancel-save" data-slot={s.slot} onClick={() => setPending(null)}>{t('save.cancel')}</button>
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
