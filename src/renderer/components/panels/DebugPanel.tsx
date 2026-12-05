import { useState } from 'react';
import { useI18n, type StringKey } from '../../i18n';
import { api } from '../../hooks/useApi';
import type { MemoryPacket } from '../../../shared/types';
import { parseAddress } from '../../../shared/address';

const WATCH_LABELS: Record<string, StringKey> = {
  playerX: 'debug.watch.playerX',
  playerY: 'debug.watch.playerY',
  mapId: 'debug.watch.mapId',
  battleStatus: 'debug.watch.battleStatus',
};

export function DebugPanel({ memory, onToast }: { memory: MemoryPacket | null; onToast: (msg: string) => void }) {
  const { t } = useI18n();
  const [addr, setAddr] = useState('');
  const [value, setValue] = useState('');
  const [result, setResult] = useState('-');

  const target = (): number | null => {
    const parsed = parseAddress(addr);
    if (parsed === null) onToast(t('cheat.invalidAddr'));
    return parsed;
  };

  return (
    <>
      <div className="panel-head"><h1>{t('debug.title')}</h1><p>{t('debug.subtitle')}</p></div>
      <div className="panel-body preferences-grid">
        <div className="group">
          <div className="group-title">{t('debug.monitor')}</div>
          <div id="memory" data-testid="memory">
            {!memory ? (
              <div className="empty">{t('debug.notLoaded')}</div>
            ) : !memory.supported ? (
              <div className="empty" data-testid="memory-unsupported">{t('debug.watchUnsupported')}</div>
            ) : Object.entries(memory.reads).map(([k, v]) => (
              <div className="kv" key={k}>
                <span>{t(WATCH_LABELS[k] ?? 'debug.monitor')}</span>
                <span>0x{(v ?? 0).toString(16).padStart(2, '0')} ({v ?? '-'})</span>
              </div>
            ))}
          </div>
        </div>
        <div className="group">
          <div className="group-title">{t('debug.readWrite')}</div>
          <label className="field-label">{t('cheat.address')}</label>
          <input type="text" id="memAddr" value={addr} onChange={(e) => setAddr(e.target.value)} placeholder="0x020370B8" />
          <div style={{ display: 'flex', gap: 6, marginTop: 8 }}>
            <button className="btn sm" id="memRead" style={{ flex: 1 }} onClick={() => {
              const a = target();
              if (a === null) return;
              void api.readMemory(a).then((v) => {
                setResult(v === null ? t('debug.notLoaded') : `0x${v.toString(16).padStart(2, '0')} (${v})`);
              });
            }}>{t('debug.read')}</button>
            <input type="number" id="memValue" value={value} onChange={(e) => setValue(e.target.value)} placeholder={t('cheat.value')} style={{ flex: '0 0 70px' }} />
            <button className="btn sm" id="memWrite" style={{ flex: 1 }} onClick={() => {
              const a = target();
              if (a === null) return;
              const num = Number(value.trim());
              if (value.trim() === '' || !Number.isFinite(num)) { onToast(t('cheat.invalidValue')); return; }
              void api.writeMemory(a, num).then((ok) => {
                setResult(ok ? t('debug.write') + ' OK' : t('debug.write') + ' FAIL');
              });
            }}>{t('debug.write')}</button>
          </div>
          <div className="kv" id="memResult" style={{ marginTop: 10 }}><span>{t('debug.result')}</span><span>{result}</span></div>
        </div>
        <div className="group">
          <div className="group-title">{t('debug.sram')}</div>
          <button className="btn" id="dumpSram" onClick={async () => {
            // 统一走主进程的原生保存对话框，和截图 / 即时存档导出保持一致
            const saved = await api.saveSram();
            if (!saved) { onToast(t('debug.noRom')); return; }
            onToast(t('status.sramExported'));
          }}>{t('debug.exportSram')}</button>
        </div>
      </div>
    </>
  );
}
