import { useEffect, useRef, useState } from 'react';
import type { RomInfo } from '../../shared/types';
import type { StringKey } from '../i18n';
import { api } from './useApi';

export function useQuickSave(rom: RomInfo | null, notify: (key: StringKey) => void) {
  const [savedFor, setSavedFor] = useState<RomInfo | null>(null);
  const [confirmFor, setConfirmFor] = useState<RomInfo | null>(null);
  const [busy, setBusy] = useState(false);
  const inFlight = useRef(false);
  const currentRom = useRef(rom);
  currentRom.current = rom;

  useEffect(() => {
    setSavedFor(null);
    setConfirmFor(null);
    if (!rom) return;
    let active = true;
    void api.hasQuickState().then((found) => {
      if (active && found) setSavedFor(rom);
    }).catch(() => {});
    return () => { active = false; };
  }, [rom]);

  const available = !!rom && savedFor === rom;
  const confirming = !!rom && confirmFor === rom;

  const run = async (load: boolean) => {
    if (!rom || inFlight.current || (load && !confirming)) return;
    inFlight.current = true;
    setBusy(true);
    setConfirmFor(null);
    let ok = false;
    try {
      ok = await (load ? api.loadQuickState(rom.romPath) : api.saveQuickState(rom.romPath));
    } catch { /* 下方统一显示结果 */ }
    finally {
      inFlight.current = false;
      setBusy(false);
    }
    if (currentRom.current !== rom) return;
    if (ok && !load) setSavedFor(rom);
    notify(load ? (ok ? 'save.quickLoaded' : 'save.loadFail') : (ok ? 'save.quickSaved' : 'save.saveFail'));
  };

  return {
    available,
    busy,
    confirming,
    save: () => void run(false),
    requestLoad: () => {
      if (!rom || inFlight.current) return;
      if (available) setConfirmFor(rom);
      else notify('save.quickEmpty');
    },
    confirmLoad: () => void run(true),
    cancelLoad: () => setConfirmFor(null),
  };
}
