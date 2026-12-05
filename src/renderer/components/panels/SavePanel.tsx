import { useCallback, useEffect, useRef, useState } from 'react';
import QRCode from 'qrcode';
import { useI18n, type Lang } from '../../i18n';
import { api } from '../../hooks/useApi';
import type { SaveSyncDirection, SaveSyncStatus, SlotInfo } from '../../../shared/types';
import { IconSave } from '../Icons';

interface Props {
  onToast: (msg: string) => void;
  gba: boolean;
}

function fmtTime(ms: number, lang: Lang): string {
  return ms ? new Date(ms).toLocaleString(lang === 'zh-CN' ? 'zh-CN' : 'en-US', { hour12: false }) : '';
}

export function SavePanel({ onToast, gba }: Props) {
  const { t, lang } = useI18n();
  const [slots, setSlots] = useState<SlotInfo[]>([]);
  const [syncSlot, setSyncSlot] = useState<number>();
  const syncPanel = useRef<HTMLDivElement>(null);
  // 覆盖存档 / 读档都要先确认：手滑点一下就把几十小时的进度盖掉或丢掉，太伤了
  const [pending, setPending] = useState<{ slot: number; action: 'save' | 'load' } | null>(null);

  const refresh = useCallback(() => {
    void api.listStates().then(setSlots).catch(() => setSlots([]));
  }, []);
  useEffect(() => { refresh(); }, [refresh]);

  const act = async (slot: number, action: 'save' | 'load' | 'export' | 'import') => {
    let ok = false;
    let msg = '';
    if (action === 'save') { ok = await api.saveState(slot); msg = ok ? `${t('save.saved')} ${slot}` : t('save.saveFail'); }
    if (action === 'load') { ok = await api.loadState(slot); msg = ok ? `${t('save.loaded')} ${slot}` : t('save.loadFail'); }
    // 导出 / 导入失败时也要有反馈，否则用户以为点了没反应
    if (action === 'export') { ok = await api.exportState(slot); msg = ok ? t('save.exported') : t('save.exportFail'); }
    if (action === 'import') {
      const result = await api.importState(slot);
      if (result !== null) msg = result ? t('save.imported') : t('save.importFail');
    }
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
      <h2>{t('save.title')}</h2>
      <div className="panel-body">
          <section className="save-collection">
            <div className="save-toolbar">
              <p className="note">{t('save.note')}</p>
              <button className="btn sm" id="refreshSlots" onClick={refresh}>{t('save.refresh')}</button>
            </div>
            <div id="slots" className="save-grid" data-testid="slots">
            {slots.map((s) => (
              <div className="slot" key={s.slot}>
                <div className="slot-heading">
                  <span className={'sn' + (s.size ? ' occupied' : '')}><IconSave size={19} /></span>
                  <div>
                    <strong>{t('save.slot')} {s.slot}</strong>
                    <div className="st">{s.size ? fmtTime(s.mtime, lang) : t('save.empty')}</div>
                  </div>
                </div>
                <div className="so">
                  <button className="btn sm on" data-act="save" data-slot={s.slot} onClick={() => startAction(s.slot, 'save', s.size > 0)}>{t('save.save')}</button>
                  <button className="btn sm" data-act="load" data-slot={s.slot} disabled={!s.size} onClick={() => startAction(s.slot, 'load', true)}>{t('save.load')}</button>
                  <button className="btn sm" data-act="export" data-slot={s.slot} disabled={!s.size} onClick={() => void act(s.slot, 'export')}>{t('save.export')}</button>
                  <button className="btn sm" data-act="import" data-slot={s.slot} onClick={() => void act(s.slot, 'import')}>{t('save.import')}</button>
                  {gba && <button className="btn sm" data-act="sync" data-slot={s.slot} aria-pressed={syncSlot === s.slot} onClick={() => {
                    setSyncSlot(s.slot);
                    syncPanel.current?.scrollIntoView({ block: 'nearest' });
                  }}>{t('save.syncSlot')}</button>}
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
          </section>
        {gba && <div ref={syncPanel}>
          <SaveTransfer slot={syncSlot} hasState={slots.some(entry => entry.slot === syncSlot && !!entry.size)}
            onBattery={() => setSyncSlot(undefined)} onComplete={refresh} />
        </div>}
      </div>
    </>
  );
}

function SaveTransfer({ slot, hasState, onBattery, onComplete }: {
  slot?: number; hasState: boolean; onBattery: () => void; onComplete: () => void;
}) {
  const { lang } = useI18n();
  const ui = (zh: string, en: string) => lang === 'zh-CN' ? zh : en;
  const [status, setStatus] = useState<SaveSyncStatus>({ state: 'idle' });
  const [starting, setStarting] = useState(false);
  useEffect(() => { if (status.state === 'complete') onComplete(); }, [status.state, onComplete]);
  useEffect(() => {
    const refresh = () => { void api.getSaveSyncStatus().then(setStatus).catch(() => {}); };
    refresh();
    const timer = window.setInterval(refresh, 1200);
    return () => window.clearInterval(timer);
  }, []);

  const start = async (direction: SaveSyncDirection) => {
    setStarting(true);
    try { setStatus(await api.startSaveSync(direction, slot)); }
    catch { setStatus({ state: 'error' }); }
    finally { setStarting(false); }
  };

  const currentSlot = status.state === 'waiting' ? status.slot : slot;
  const message = {
    idle: '',
    complete: ui('存档同步完成。', 'Save synced.'),
    error: ui('无法启动同步，请重试。', 'Could not start sync. Please try again.'),
    missing: currentSlot === undefined
      ? ui('请先在游戏内保存。', 'Save in the game first.')
      : ui('请先将进度保存到这个存档位。', 'Save your progress to this slot first.'),
    'no-network': ui('请将电脑和手机连接到同一 Wi-Fi。', 'Connect your PC and phone to the same Wi-Fi.'),
    expired: ui('等待已超时，请重新启动同步。', 'Sync timed out. Start it again.'),
  };

  return (
    <section className="save-collection" aria-label={ui('同步存档', 'Sync saves')}>
      <div className="save-toolbar">
        <strong>{currentSlot === undefined ? ui('同步游戏内存档', 'Sync in-game save')
          : ui(`同步即时存档位 ${currentSlot}`, `Sync instant save slot ${currentSlot}`)}</strong>
        {status.state !== 'waiting' && <div className="so">
          <button className="btn sm" disabled={starting || (slot !== undefined && !hasState)} onClick={() => void start('phone')}>{ui('同步到手机', 'Sync to phone')}</button>
          <button className="btn sm" disabled={starting} onClick={() => void start('desktop')}>{ui('从手机接收', 'Receive from phone')}</button>
          {slot !== undefined && <button className="btn sm" disabled={starting} onClick={onBattery}>{ui('游戏内存档', 'In-game save')}</button>}
        </div>}
      </div>
      {status.state === 'waiting' ? <div>
        <p className="note">{status.slot !== undefined
          ? ui('在手机打开同一游戏，暂停后选择目标存档位，点「同步」扫描此二维码。', 'Open the same game on your phone, pause, choose a slot, and tap Sync to scan this code.')
          : status.direction === 'phone'
          ? ui('在安卓游戏库打开同一游戏的「同步存档」，选择「扫码同步」。', 'Open Sync save for the same game on Android and choose Scan to sync.')
          : ui('在安卓游戏库打开同一游戏的「同步存档」，选择「扫码同步」。应用新存档后，电脑会关闭当前游戏。', 'Open Sync save for the same game on Android and choose Scan to sync. Applying a new save closes the game on the PC.')}</p>
        <SaveSyncPairing status={status} />
        <button className="btn sm" onClick={() => { void api.stopSaveSync().then(() => api.getSaveSyncStatus()).then(setStatus); }}>{ui('停止等待', 'Stop waiting')}</button>
      </div> : <p className="note" role="status">{message[status.state]}</p>}
    </section>
  );
}

function SaveSyncPairing({ status }: { status: Extract<SaveSyncStatus, { state: 'waiting' }> }) {
  const { lang } = useI18n();
  const ui = (zh: string, en: string) => lang === 'zh-CN' ? zh : en;
  const [selected, setSelected] = useState(0);
  const [copied, setCopied] = useState('');
  const [qr, setQr] = useState<{ payload: string; image: string }>();
  const endpoint = status.endpoints[selected] ?? status.endpoints[0];
  const payload = endpoint ? `gba-studio-${status.slot === undefined ? 'sync' : 'state'}/1/${status.direction}/${endpoint.code}` : '';
  useEffect(() => {
    if (!payload) return;
    let active = true;
    void QRCode.toDataURL(payload, { width: 216, margin: 4 }).then(image => {
      if (active) setQr({ payload, image });
    }).catch(() => {});
    return () => { active = false; };
  }, [payload]);
  if (!endpoint) return null;
  return (
    <div className="save-sync-pairing">
      {qr?.payload === payload && <img src={qr.image} width={216} height={216} alt={ui('存档同步二维码', 'Save sync QR code')} />}
      {status.endpoints.length > 1 && <label>
        {ui('网络', 'Network')}
        <select value={selected} onChange={event => setSelected(Number(event.target.value))}>
          {status.endpoints.map(({ name, code }, index) => <option key={code} value={index}>{name} · {code.split(':')[0]}</option>)}
        </select>
      </label>}
      <details>
        <summary>{ui('手动配对地址', 'Manual pairing address')}</summary>
        <div className="save-sync-address">
          <label><input type="text" aria-label={ui('配对地址', 'Pairing address')} readOnly value={endpoint.code}
            onFocus={event => event.currentTarget.select()} /></label>
          <button className="btn sm" onClick={() => { void navigator.clipboard.writeText(endpoint.code).then(() => setCopied(endpoint.code)).catch(() => {}); }}>
            {copied === endpoint.code ? ui('已复制', 'Copied') : ui('复制', 'Copy')}
          </button>
        </div>
      </details>
    </div>
  );
}
