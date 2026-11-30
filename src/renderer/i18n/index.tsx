import { createContext, useContext } from 'react';
import type { Lang } from './translations';
import { translate, type StringKey } from './translations';

interface I18nContextValue {
  lang: Lang;
  t: (key: StringKey) => string;
}

export const I18nContext = createContext<I18nContextValue>({
  lang: 'zh-CN',
  t: (key) => translate(key, 'zh-CN'),
});

export function useI18n(): I18nContextValue {
  return useContext(I18nContext);
}

export { translate, type StringKey, type Lang };
