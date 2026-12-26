// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".

/**
 * Which of the languages a reader has fits the app's, given as "pt-BR": that one, else the language without the
 * country, else English.
 */
export function pickLanguage(wanted: string | null | undefined, available: string[]): string {
  const tag = (wanted ?? '').toLowerCase().replace('_', '-');
  const has = (name: string) => available.find((it) => it.toLowerCase() === name);
  return has(tag) ?? has(tag.split('-')[0]) ?? 'en';
}
