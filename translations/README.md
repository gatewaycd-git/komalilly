# Translating Komalilly

All of the app's texts are in three files, in US English. A language is added to the app once all three are translated
completely: a mix of two languages helps nobody. Until then it waits in [unfinished](unfinished).

| File | What it holds |
| --- | --- |
| [strings.xml](../komelia-ui/src/commonMain/composeResources/values/strings.xml) | The app itself, about 2,000 texts |
| [en.json of the ッツ reader](../komelia-epub-reader/ttu-ebook-reader/src/locales/en.json) | The ッツ EPUB reader, about 120 |
| [en.json of Komga's reader](../komelia-epub-reader/komga-webui/src/locales/en.json) | Komga's EPUB reader, about 60 |

## How to

1. Copy the three files, and translate the texts in the copies. The names in front (`name="…"` and `"key":`) stay.
   `translations/unfinished` has a start for Chinese and Russian, from Komelia.
2. Send them in a pull request on [GitHub](https://github.com/gatewaycd-git/komalilly), or attach them to an issue if you
   don't use Git. An unfinished translation is welcome too: it goes into `translations/unfinished`, and others can
   go on from there.

The file `later.xml` next to `strings.xml` can be left out: its texts are on pages that can't be opened now.

You don't need to build the app for this. If a text is unclear, ask in an issue: a clearer English text helps
everyone.

## What to watch for

- **Places for names and numbers.** `%1$s`, `%2$d` and `{count}` are filled in by the app. Keep each of them, in the
  order your language needs: `%2$s of %1$s` is fine.
- **One and many.** Texts in `<plurals>` have one form for each kind of number. Give the
  [forms your language has](https://www.unicode.org/cldr/charts/latest/supplemental/language_plural_rules.html): `few`
  and `many` in Polish, only `other` in Japanese. Where a form stands for more than one number, such as `one` for 1, 21
  and 31 in Russian, put the number in (`%1$d`), even where English says "Download the book".
- **Signs.** `&amp;` stands for &, `&lt;` for <, and `\n` starts a new line.
- **Length.** The app makes room for texts that are half as long again as the English ones. Short ones on buttons
  are best kept short.
- **Names stay**: Komalilly, Komga, ComicVine, AniList, MangaUpdates, ッツ, and the names of settings on Komga's own
  pages.
- **The tone** is plain and friendly, without technical words: say what happened and what helps.

## Adding a complete language to the app

For whoever puts it in; `pt-BR` stands for the language here (`de` when it is the same everywhere).

1. `komelia-ui/src/commonMain/composeResources/values-pt-rBR/strings.xml`, with an `r` before the region.
2. `pt-BR.json` next to the `en.json` of each EPUB reader.
3. A line in `APP_LANGUAGES`, in `komelia-ui/src/commonMain/kotlin/snd/komelia/ui/AppLanguage.kt`. From the second
   language on, Settings > Appearance offers the choice.
4. With the first language added: a `res/xml/locales_config.xml` with all of them, named in the Android manifest as
   `android:localeConfig`, for Android's own page for the app's language.
5. `./gradlew :komelia-ui:jvmTest --tests "*.LanguagesTest"` lists every text that is missing, or has other places for
   names and numbers than the English one.
