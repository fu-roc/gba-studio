import React, { useEffect, useState } from 'react';
import { useI18n } from '../../i18n';
import { api } from '../../hooks/useApi';
import { IconFolder, IconStar } from '../Icons';
import type { RomEntry, RomInfo, LaunchState } from '../../../shared/types';

interface Props {
  romInfo: RomInfo | null;
  onOpenRom: (path: string) => void;
  onBrowse: () => void;
  refreshKey: number;
}

function fmtSize(n: number): string {
  return n > 1048576 ? (n / 1048576).toFixed(1) + ' MB' : Math.round(n / 1024) + ' KB';
}

export function GamePanel({ romInfo, onOpenRom, onBrowse, refreshKey }: Props) {
  const { t, lang } = useI18n();
  const [roms, setRoms] = useState<RomEntry[]>([]);
  const [launch, setLaunch] = useState<LaunchState | null>(null);

  useEffect(() => {
    let alive = true;
    void Promise.all([api.listRoms(), api.getLaunchState()])
      .then(([r, l]) => { if (alive) { setRoms(r); setLaunch(l); } })
      .catch(() => { /* 扫描失败时保留上一次的列表 */ });
    return () => { alive = false; };
  }, [refreshKey]);

  const favs = roms.filter((r) => r.favorite);
  // 最近游玩：只列磁盘上还在的 ROM，按时间倒序
  const byPath = new Map(roms.map((r) => [r.path, r]));
  const recent = (launch?.library ?? [])
    .filter((r) => r.lastPlayed > 0 && byPath.has(r.path))
    .sort((a, b) => b.lastPlayed - a.lastPlayed)
    .slice(0, 5)
    .map((r) => byPath.get(r.path) as RomEntry);
  const renderCard = (r: RomEntry, showStar = true) => (
    <div key={r.path} className="rom-card" data-path={r.path} onClick={() => onOpenRom(r.path)} role="button" tabIndex={0}
      onKeyDown={(e) => { if (e.key === 'Enter') onOpenRom(r.path); }}>
      <div className="rn" title={r.name}>
        {showStar && (
          <button className={'star' + (r.favorite ? ' on' : '')} title={t('game.favorite')}
            onClick={(e) => {
              e.stopPropagation();
              const next = !r.favorite;
              // 先乐观更新，失败时再回滚，避免点了没反应
              setRoms((prev) => prev.map((x) => x.path === r.path ? { ...x, favorite: next } : x));
              void api.setFavorite(r.path, next).catch(() => {
                setRoms((prev) => prev.map((x) => x.path === r.path ? { ...x, favorite: r.favorite } : x));
              });
            }}>
            <IconStar size={13} filled={r.favorite} />
          </button>
        )}
        {r.name}
      </div>
      <div className="rm">{fmtSize(r.size)} · {r.lastPlayed ? new Date(r.lastPlayed).toLocaleDateString(lang) : ''}</div>
    </div>
  );

  const infoRows: [string, string][] = romInfo ? [
    [t('game.field.title'), romInfo.title],
    [t('game.field.platform'), romInfo.platform],
    [t('game.field.model'), romInfo.model],
    [t('game.field.code'), romInfo.gameCode],
    [t('game.field.romSize'), fmtSize(romInfo.romSize || 0)],
    [t('game.field.resolution'), `${romInfo.width}×${romInfo.height}`],
    [t('game.field.rom'), romInfo.romPath.split(/[\\/]/).pop() ?? ''],
  ] : [];

  return (
    <>
      <div className="panel-head"><h2>{t('game.title')}</h2><p>{t('game.subtitle')}</p></div>
      <div className="panel-body">
        <div className="group">
          <button className="btn primary" id="openRom" onClick={onBrowse} data-testid="open-rom">
            <IconFolder size={15} /> {t('game.openRom')}
          </button>
        </div>

        {recent.length > 0 && (
          <div className="group">
            <div className="group-title">{t('game.recent')}</div>
            {recent.map((r) => renderCard(r))}
          </div>
        )}

        {favs.length > 0 && (
          <div className="group">
            <div className="group-title">{t('game.favorite')}</div>
            {favs.map((r) => renderCard(r))}
          </div>
        )}

        <div className="group">
          <div className="group-title">{t('game.allRoms')} <span>({roms.length})</span></div>
          <div id="romList">
            {roms.length ? roms.map((r) => renderCard(r)) : <div className="empty">{t('game.noRoms')}</div>}
          </div>
        </div>

        <div className="group">
          <div className="group-title">{t('game.info')}</div>
          {infoRows.length ? infoRows.map(([k, v]) => (
            <div className="kv" key={k}><span>{k}</span><span title={v}>{v || '-'}</span></div>
          )) : <div className="empty">{t('game.notLoaded')}</div>}
        </div>
      </div>
    </>
  );
}
