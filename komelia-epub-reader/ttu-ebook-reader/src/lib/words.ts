// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".

import {pickLanguage} from '../../../shared/language';
import en from '../locales/en.json';

/** The reader's own texts: locales/en.json, and a file beside it for each other language (de.json, pt-BR.json). */
const files = import.meta.glob<Record<string, string>>('../locales/*.json', {eager: true, import: 'default'});
const languages = new Map(Object.entries(files).map(([path, texts]) => [path.split('/').pop()!.slice(0, -5), texts]));

let texts: Record<string, string> = en;

/** To be called before the page is shown: a text that is on it already stays as it is. */
export function useLanguage(tag: string | null) {
  texts = languages.get(pickLanguage(tag, [...languages.keys()])) ?? en;
}

/** The text [key] with its {values} filled in; in English while a language doesn't have it yet. */
export function tr(key: keyof typeof en, values: Record<string, string | number> = {}): string {
  return (texts[key] || en[key]).replace(/\{(\w+)\}/g, (all, name) => String(values[name] ?? all));
}
