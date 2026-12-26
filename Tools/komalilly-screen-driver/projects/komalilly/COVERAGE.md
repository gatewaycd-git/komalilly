# What the tests cover

Every part of Komalilly that a person can see, and the test that uses it. The order is the one they get their tests in:
first what could cost somebody their books, their place in one, or a connection.

| Part | Tested now | Still without a test |
| --- | --- | --- |
| Files that change | `replaced-file`, `missing-file`, `moved-files`, `missing-folder` in Paged and Continuous mode, upright and sideways; `replaced-epub`, `card-library` (the card is taken out) | Panels mode |
| Downloads | `missing-downloads`, `moved-downloads`, `removed-downloads`, `updated-download`, `replaced-in-folder` and `older-copy` (a newer file on the server), `cancelled-download`, `broken-download`, `wifi-download`, `card-downloads` (also deleting with the card out), `broken-file` (a file that can't be read any more); downloading a series is part of each | a full device, many at once, keeping the next ones |
| Server gone and back | `changed-while-away`; `server-gone`: the bud says so, only downloaded books are listed, reading on, coming back, the place sent later; `started-without-server`: the app is started with the line cut, and with a server that takes the call and never answers: what is on the device is listed and can be read | a server that is slow, going offline and online by hand |
| Every page opens | `every-page`, upright and sideways: Home, Browse, a series, a book, each settings page; `lists-and-editing`: a read list | a collection |
| The app fails | `crash-page`: it starts again where it was, then on Home, then says so; the list of problems; `crash-in-file`: the same in a file opened from another app | a fault in the background |
| Local libraries | adding one (part of other tests), `removed-library` (the files stay), `hidden-library` (a server's), `server-folder` (choosing the folder of a new library on the server; it isn't added) | a folder of libraries, a folder chosen again |
| Servers | signing in (`fresh-start`), `wrong-sign-in`, `kept-sign-in` (only when agreed to), `home-network` (Android 17 asks before the app may reach it), `two-servers` (signed out, removed with its downloads), `kept-downloads` | signing in again with downloads of before |
| Reading | turning pages, modes; `kept-place`, `turned-device`, `swiped-pages`, `swiped-two-pages`, `reader-back`, `next-book`, `marked-read`, `opened-first` (a book only opened is offered under Continue reading, in each reader), `image-formats`, `heic-page` (a HEIC picture, as iPhones take them, between two JPEGs), `print-pages` (CMYK and 16-bit pictures), `cbr-books`, `cb7-books`, `cbz-books`, `pdf-books` (each kind of them, also with a password), `scanned-pdf` (black-and-white scans), `forget-passwords`; `open-with` (from Android's Files app) and `sent-files` (from an app that passes them on in awkward ways) | zoom, direction, color correction |
| EPUB | opening (`replaced-epub`), `epub-books` (its kinds, one with copy protection), `epub-readers` (both readers: contents, text size, the place kept, read incognito), `epub-pages` (the ッツ reader page by page) | the other settings of the two readers |
| Details | a title changed on the server; `lists-and-editing`: a book's title edited in the app and saved to the server | editing a series, a book on the device, several at once; covers |
| Browse | opening a library and a series; `awkward-names`: searching a local library, "cafe" finds "Café"; `browse-books`: 60 books, a letter of the A–Z strip, orders, search, a filter, choosing several and all, the place in the list kept; `lists-and-editing`: several books put in a read list | the filters one by one, saved ones; the Series tab as far as Books |
| Settings | reading mode, download location, `kept-settings` (kept after a restart) | what each one changes |
| Find details | `find-details` (Play build only, list `play-build`): a series of a local library looked up on AniList, one picked, saved and undone; `find-details-library`: a whole local library on AniList and MangaUpdates, Good and Maybe, saved and undone at once; `find-details-books`: ComicVine with a key, each book matched to its issue, saved and undone; `find-details-komga`: a Komga series, saved to the server and undone | series chosen by long-press, a book's own menu, covers, a Komga library run |

A line is done when its last column is empty.
