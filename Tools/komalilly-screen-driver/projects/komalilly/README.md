# Komalilly for the screen driver

Komalilly's screens, steps and tests. How to run and write them is in the [driver's README](../../README.md).

> It clears the data of the app it tests and adds, renames and deletes files in one folder of its own on the device
> (`/sdcard/KomalillyChanged`). Use a test copy of the app (the debug build, or the `app.komalilly.meadow` flavor) and
> a Komga server with throwaway books, not the ones you read with. Only a device that has a `test server` in
> [`devices.yaml`](../../README.md#your-devices) gets the tests that change one.

## What it needs

- The app, installed on the device: see [Building](../../../../README.md#building), then `adb install <apk>`.
- For the tests that use a server: a [Komga](https://komga.org) you can change things on.
- The test comics: `python make_comics.py`, once. It needs nothing but Pillow.
- In the environment:

| Setting | What it is |
| --- | --- |
| `KOMGA_USER`, `KOMGA_PASSWORD` | the account on the test server (an administrator, for the test that edits a title) |
| `KOMGA_HOST` | its address, `127.0.0.1:25600` when not set |
| `KOMGA_LIBRARY`, `KOMGA_SERIES`, `KOMGA_OTHER_SERIES` | a library, a series in it with exactly three books, and another series in it |
| `KOMGA_FOLDER` | that library's folder on this computer; a test that replaces a file there makes a series of its own, `Screen driver` and the device's name |
| `READING_MODE` | `Paged` (unless set), `Continuous` or `Panels`, for the tests that read |
| `APP_ID` | the app to test, `app.komalilly.meadow` when not set |

An address starting with `127.0.0.1` is this computer: the driver makes it reachable from the device through `adb`.

## Tests and lists

What they cover, and what has no test yet: [COVERAGE.md](COVERAGE.md).

| Test | What it checks |
| --- | --- |
| `fresh-start` | the app with its data cleared, as after installing it: the welcome page and signing in |
| `replaced-file` | a book's file is replaced while it is read |
| `replaced-epub` | the same with an EPUB |
| `missing-file` | a book's file goes away while it is read, and comes back |
| `kept-place` | a book opens on the page it was left on, also after the app was ended |
| `turned-device` | turning the device there and back, three times, keeps the page |
| `swiped-pages` | swiping turns the page, also slowly, briefly or askew; with its setting on, a swipe up opens the controls |
| `swiped-two-pages` | two pages open, upright and sideways: the page after the cover is alone on the right; a swipe and a tap go on by one page |
| `moved-files` | books are moved, renamed and deleted while the app is in the background |
| `missing-folder` | a library's whole folder goes away, and comes back |
| `missing-downloads` | downloaded books are deleted with another app |
| `moved-downloads` | the download location changes: the books arrive there unchanged, and other files in both folders stay |
| `removed-downloads` | downloaded books are removed from the device, and only they; they still open from the server |
| `updated-download` | a downloaded book gets a newer file on the server: it says so, reads on in the old copy without confusing the server, then updates |
| `replaced-in-folder` | the same in a folder picked in Android: the new copy takes the old one's place there with nothing left beside it, and a copy left aside by an app that was ended gets its name back |
| `older-copy` | the question on opening such a book, and both its answers |
| `cancelled-download` | a download is cancelled while it comes, and started again |
| `broken-download` | the connection breaks during a download, and comes back |
| `wifi-download` | with "Download over Wi-Fi only" a download waits for it |
| `card-downloads` | the memory card with the downloads is taken out and put back, with the app open and started anew |
| `card-library` | the same with a local library, while one of its books is read |
| `changed-while-away` | a title is changed on the server while the app is in the background |
| `every-page` | every main page and every page in Settings opens, without a raw error on it |
| `kept-settings` | settings, the look and the sign-in are kept after the app was ended |
| `reader-back` | Back closes the reader's controls first, then leaves the book |
| `opened-first` | a book only opened, in each reader (comic, PDF, both for EPUB), is offered under Continue reading on Home; a finished one stays finished, one read incognito isn't offered |
| `next-book` | reading on past the last page opens the next book, and the one before counts as read |
| `image-formats` | a comic with a JPEG, PNG, GIF, WebP, BMP and AVIF page: each is shown in its own colour |
| `panels-mode` | the reader goes from one panel to the next, on a comic made for it; its switch in the reader, on and off |
| `print-pages` | a comic with a CMYK page and pages of 16 bits for each colour, as print shops and scanners make them |
| `scanned-pdf` | a PDF of black-and-white scans (JBIG2), as scanning programs save them: each page is shown |
| `marked-read` | a book is marked as read, and as unread again |
| `browse-books` | sixty books of a local library under Browse: the letters, orders, search, a filter, choosing several and all of them |
| `lists-and-editing` | books of a server are put in a read list, which is renamed and deleted; a book's title is edited (needs a test server) |
| `hidden-library` | a library is switched off in the app, and on again |
| `removed-library` | a local library is removed from the app: every file stays, and it can be added again |
| `broken-file` | a downloaded file that can't be read any more: the page says so in plain words, other books are not touched |
| `server-gone` | the server goes away while the app is open, and comes back |
| `started-without-server` | the app is started while its server can't be reached, or never answers |
| `server-folder` | the folder of a new library is chosen on the server; nothing is added (needs a test server) |
| `wrong-sign-in` | a wrong password, a wrong address, then the right ones |
| `two-servers` | two servers at once; one is signed out, then removed with its downloads |
| `kept-downloads` | a server is removed, and its downloads are kept as a local library |
| `api-key-sign-in` | signing in with an API key, a wrong one first; a key deleted in Komga signs the app out |
| `awkward-names` | books and series with an accent written two ways, Japanese, an emoji or a very long name in their names are read |
| `cb7-books` | CB7 and CBT books are read like CBZ, also a CB7 with a password |
| `cbr-books` | CBR books, each kind of them, also one with a password |
| `cbz-books` | CBZ books of each kind open, or say why not |
| `certificate-errors` | a secure connection refused for the server's certificate says why in a few words |
| `crash-in-file` | after a fault in a file opened from another app, that file is there again, and never the rest of the app |
| `crash-page` | after a fault the app starts itself again where it was, says so when that doesn't help, and lists it |
| `damaged-data` | a damaged file of saved data is said plainly at the start and repaired, and the damaged one is kept |
| `service-token` | a server behind Cloudflare Access opens with a token, a wrong one is said to be that, and it is kept with the sign-in; it is only read |
| `demo-server` | the public demo server takes its account over HTTPS and a book opens; it is only read |
| `drawn-cover` | a book or series with no picture gets a drawn cover |
| `epub-books` | EPUB books of each kind open, or say why not |
| `epub-pages` | the ッツ reader page by page, and the place it keeps |
| `epub-readers` | both readers for EPUB: contents, text size and the place they keep |
| `find-details` | a series looked up online, what was ticked saved, and undone (a build with Find details only) |
| `find-details-books` | a series' books matched one by one on ComicVine, saved, and put back with one Undo (needs `COMICVINE_KEY`) |
| `find-details-komga` | the same for a series on Komga, saved to the server and put back (needs a test server) |
| `find-details-library` | a whole library looked up, the matches saved at once, and put back with one Undo |
| `first-start-slow` | a first start on a slow server; `SLOW_HOST` is the address of a proxy that holds each request back |
| `folder-access` | leave to read a library's folder is gone, and given back by choosing it again |
| `forget-passwords` | a book's password is remembered only when that is agreed to, and forgotten when asked to. It forgets those of every book |
| `heic-page` | a comic with a HEIC page, as iPhones take pictures |
| `home-network` | a server on the home network that can't be reached, or that Android 17 doesn't let the app reach |
| `jump-to-epub` | to another book with the covers at the top of both readers for EPUB |
| `jump-to-issue` | to another issue with the covers at the top of the reader |
| `kept-sign-in` | a sign-in is kept for the next start only when that is agreed to |
| `marked-unread-while-away` | a downloaded book is marked unread on the server while the app is closed |
| `new-server-epub` | an EPUB of the server that was never opened opens at its very start |
| `next-book-scrolled` | reading on into the next book in Continuous mode, and back into the one before |
| `no-libraries` | without any library the app stays open, and Home and Browse lead to setting one up |
| `no-local-library` | the last library removed is a local one: the app stays open and says that there are none |
| `open-with` | files opened from another app are read, and their place is kept |
| `pdf-books` | PDF books of each kind open, or say why not |
| `preview-pinned` | the preview in Appearance stays in view while the settings scroll under it |
| `sent-files` | files another app passes on in awkward ways are read, or say why not |
| `shown-version` | the app shows the version it was built as |
| `sign-in-after-offline` | signing in after offline mode, with downloads and a sign-in that wasn't kept |
| `sign-in-from-settings` | the sign-in page offers local libraries at the first start only, not when opened from Settings |
| `sign-in-page` | a sign-in page in front of the server (Authelia, Authentik) is said as such, not as a wrong password |
| `sign-in-on-the-page` | a server behind a sign-in service is signed in to on the service's own page |
| `service-session-runs-out` | the session of such a service ends: it is renewed unseen, or signed in to again, and reading goes on |
| `closed-sign-in` | the X on the sign-in form opens the app without a server, or goes back to where the form came from |

The lists say what to run after which change. Each can be given further tests while it runs.

| List | When |
| --- | --- |
| `quick` | after any change: what everybody does every day, and what must never go wrong |
| `pages` | how things look: every page, upright and sideways |
| `browsing` | Home, Browse, details or Settings |
| `reader` | the reader, or how pages are loaded; it has `place` and `reading` in it |
| `downloads` | downloading, storage or syncing |
| `servers` | signing in, connections or the bud. It clears the app's data |
| `reading` | `replaced-file` and `missing-file`: upright, sideways, and in Continuous mode |
| `place` | `kept-place`: upright, sideways, and in Continuous mode; `turned-device` in Paged and Continuous mode |
| `everything` | before a release: all of it. It clears the app's data, so not on a device whose app should keep them |

## Its own steps

They are in `modules`, one file for each part of the app: `accounts`, `libraries`, `downloads`, `downloading`, `reader`, `bud`, `home`, `problems`, and
`server` for the test server. A mistake in one only costs the tests that use it. `app.py` has what several of them go by.

| Step | What it does |
| --- | --- |
| `sign in: address` with `user:`, `password:` | from the welcome page to Home; nothing when it's signed in already |
| `browse` | that page, from wherever the app is |
| `add local library: folder/inside` | opens the library of that folder; adds it first when it isn't there |
| `downloads folder: Folder/Inner` | where downloads are kept; on the `memory card/` too; `app storage` puts it back |
| `confirm download` | taps Confirm in the question, and answers Android's own about notifications that comes with the first one |
| `remove downloads` | of the series whose page is shown, from the device only |
| `send sign-in form: address` with `user:`, `password:` | fills in the form that is shown and sends it, whatever comes of it; `secure: true` for https:// (insecure connections off) |
| `bad certificate server: kind` | an HTTPS server on this computer whose certificate is `expired` (on 2026-03-14), for a `wrong name` or `self-signed`; gives its address for `save as` |
| `sign in with key: address` with `key:` | the same as `sign in`, with an API key instead of a username and password |
| `send key form: address` with `key:` | fills in the form with an API key and sends it, whatever comes of it |
| `api key: http://address` with `user:`, `password:` | makes a new API key on the test server for that account; keep it with `save as` |
| `delete api key: key` with `server:`, `user:`, `password:` | deletes a key `api key` made, as its owner could in Komga's web page |
| `remove local library: name` | from the app only, its files stay; nothing when there is none |
| `settings page: name`, `downloads page` | one of the pages in Settings; the list of what is downloaded now |
| `server book: file` with `server:`, `user:`, `password:`, `library:`, `folder:` | makes or replaces the one book of a series of the device's own on the test server; `save as` keeps the series' name |
| `forget progress: series` with `server:`, `user:`, `password:` | on the server, as if nobody had read it |
| `forget read list: name` with `server:`, `user:`, `password:` | deletes the read lists of that name on the server |
| `open library: name`, `open series: name`, `read: book` | one after the other |
| `reading mode: Continuous` | `Paged`, `Panels` or `Continuous`, for the open book |
| `read again` | from a book's page |
| `turn to page: 5`, `turn pages: 4`, `page is: 3 / 8` ✓, `page:`, `reader controls`, `leave reader` | in the reader; `/ 8` is any page of eight; `page:` is for `save as` |
| `page layout: Double pages` | in the open book; the app keeps it |
| `two pages are: alike` ✓ | side by side, both of a test comic: their words are in the same places, so neither is drawn too big or cut off |
| `reader controls are: closed` ✓ | `open` or `closed`: an open page has no words that `see` or `do not see` could go by |
| `turn until: label` | taps on, or with `way: back` back, until label is shown (`times:` 12 at most); for Continuous mode, where a tap goes by a screen |
| `swipe the page: left` | `left`, `right` or `up` over the middle of the page; `dp:` how far (120), `ms:` how long it takes (250), `askew:` how far aside for each step on (0) |
| `continue reading is: book` ✓, `continue reading is not: book` ✓ | the book Home's Continue reading card offers; `within: 15` looks again until then |
| `clear problems` | empties Settings > Advanced > Problems, so a test counts only its own faults |
| `no fault shortly before` | (the driver's `crash` module) waits until the app's last crash is over 2 minutes old: the app counts one shortly before another as failing again at once |
| `open bud`, `bud says: label` ✓, `bud does not say: label` ✓ | the status button's card; `within: 60` looks again until then |
