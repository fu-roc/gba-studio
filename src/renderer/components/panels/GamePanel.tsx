import { useEffect, useState } from 'react';
import { useI18n, type StringKey } from '../../i18n';
import { api } from '../../hooks/useApi';
import { IconCartridge, IconFolder, IconPlay, IconSearch, IconStar } from '../Icons';
import type { RomEntry, RomInfo } from '../../../shared/types';

interface Props {
  romInfo: RomInfo | null;
  onOpenRom: (path: string) => void;
  onBrowse: () => void;
  refreshKey: number;
  loading: boolean;
  visible: boolean;
}

const FILTERS = [
  ['all', 'game.allRoms'],
  ['recent', 'game.recent'],
  ['favorite', 'game.favorite'],
] as const satisfies readonly [string, StringKey][];
type Filter = typeof FILTERS[number][0];

function gameName(file: string): string {
  return file.replace(/\.[^.]+$/, '');
}

export function GamePanel({ romInfo, onOpenRom, onBrowse, refreshKey, loading, visible: isVisible }: Props) {
  const { t, lang } = useI18n();
  const [roms, setRoms] = useState<RomEntry[]>([]);
  const [ready, setReady] = useState(false);
  const [filter, setFilter] = useState<Filter>('all');
  const [query, setQuery] = useState('');

  useEffect(() => {
    if (!isVisible) return;
    let alive = true;
    void api.listRoms()
      .then((entries) => { if (alive) setRoms(entries); })
      .catch(() => {})
      .finally(() => { if (alive) setReady(true); });
    return () => { alive = false; };
  }, [refreshKey, isVisible]);

  const recent = roms.filter((rom) => rom.lastPlayed > 0).sort((a, b) => b.lastPlayed - a.lastPlayed);
  const featured = romInfo ?? (recent[0] ? { title: gameName(recent[0].name), romPath: recent[0].path } : null);
  const collection = filter === 'recent' ? recent : filter === 'favorite' ? roms.filter((rom) => rom.favorite) : roms;
  const term = query.trim().toLocaleLowerCase();
  const visible = collection.filter((rom) => rom.name.toLocaleLowerCase().includes(term));
  const dateFormat = new Intl.DateTimeFormat(lang, { month: 'short', day: 'numeric' });

  const toggleFavorite = async (rom: RomEntry) => {
    const change = (favorite: boolean) => setRoms((entries) => entries.map((entry) => entry.path === rom.path ? { ...entry, favorite } : entry));
    change(!rom.favorite);
    try {
      if (!(await api.setFavorite(rom.path, !rom.favorite))) change(rom.favorite);
    } catch { change(rom.favorite); }
  };

  return (
    <div className="page-content library-content">
      <header className="page-heading">
        <h1>{t('game.title')}</h1>
        {featured && (
          <button className="btn open-game" onClick={onBrowse} disabled={loading} data-testid="open-rom">
            <IconFolder size={17} /> {t('game.openRom')}
          </button>
        )}
      </header>

      <section className="library-hero" aria-labelledby="library-hero-title">
        <img className="hero-art" src="./handheld-library.webp" alt="" draggable={false} />
        <div className="hero-content">
          {featured && <p className="hero-kicker">{t(romInfo ? 'game.inSession' : 'game.recent')}</p>}
          <h2 id="library-hero-title" title={featured?.title}>{featured?.title || t('game.welcome')}</h2>
          {!featured && <p>{t('game.welcomeHint')}</p>}
          <button className="btn primary hero-action" onClick={featured ? () => onOpenRom(featured.romPath) : onBrowse}
            disabled={loading} data-testid={featured ? 'continue-game' : 'open-rom'}>
            {featured ? <IconPlay size={17} /> : <IconFolder size={17} />}
            {t(loading ? 'status.loading' : romInfo ? 'game.return' : featured ? 'game.continue' : 'game.openRom')}
          </button>
        </div>
      </section>

      <section className="collection" aria-labelledby="collection-title">
        <div className="collection-heading">
          <h2 id="collection-title">{t('game.collection')}</h2>
          <label className="game-search">
            <IconSearch size={17} />
            <input id="gameSearch" type="search" value={query} onChange={(e) => setQuery(e.target.value)}
              placeholder={t('game.search')} aria-label={t('game.search')} />
          </label>
        </div>
        <div className="library-filters" role="group" aria-label={t('game.filters')}>
          {FILTERS.map(([id, label]) => (
            <button key={id} onClick={() => setFilter(id)} aria-pressed={filter === id}>{t(label)}</button>
          ))}
        </div>
        <div className="rom-grid" id="romList">
          {visible.map((rom) => (
            <article key={rom.path} className="rom-card" data-path={rom.path}>
              <button className="rom-open" onClick={() => onOpenRom(rom.path)} disabled={loading} title={rom.name}>
                <span className="cartridge-icon" data-format={rom.name.split('.').pop()?.toLowerCase()}><IconCartridge size={24} /></span>
                <span className="rom-copy">
                  <strong className="rn">{gameName(rom.name)}</strong>
                  <span className="rm">
                    {rom.name.split('.').pop()?.toUpperCase()}
                    {rom.lastPlayed > 0 && <> <span aria-hidden="true">·</span> {dateFormat.format(rom.lastPlayed)}</>}
                  </span>
                </span>
              </button>
              <button className={'star' + (rom.favorite ? ' on' : '')} title={t('game.favorite')}
                aria-label={`${t('game.favorite')} · ${gameName(rom.name)}`} aria-pressed={rom.favorite}
                onClick={() => void toggleFavorite(rom)}>
                <IconStar size={18} filled={rom.favorite} />
              </button>
            </article>
          ))}
        </div>
        {!visible.length && (
          <div className="collection-empty" role="status">
            <IconCartridge size={24} />
            <div>
              <strong>{t(!ready ? 'game.searching' : term ? 'game.noMatches' : filter === 'favorite' ? 'game.noFavorites' : filter === 'recent' ? 'game.noRecent' : 'game.noRoms')}</strong>
              {ready && !term && filter === 'all' && <p>{t('game.emptyHint')}</p>}
            </div>
          </div>
        )}
      </section>
    </div>
  );
}
