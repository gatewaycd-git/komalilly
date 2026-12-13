# What the tests cover

Every part of Komalilly that a person can see, and the test that uses it. The order is the one they get their tests in:
first what could cost somebody their books, their place in one, or a connection.

| Part | Tested now | Still without a test |
| --- | --- | --- |
| Files that change | `replaced-file`, `missing-file`, `moved-files`, `missing-folder` in Paged and Continuous mode, upright and sideways; `replaced-epub`, `card-library` (the card is taken out) | Panels mode |
| Downloads | `missing-downloads`, `moved-downloads`, `removed-downloads`, `updated-download` and `older-copy` (a newer file on the server), `cancelled-download`, `broken-download`, `wifi-download`, `card-downloads`; downloading a series is part of each | a full device, many at once, keeping the next ones |
| Server gone and back | `changed-while-away` | the bud in each of its states, going offline by itself, greyed-out books, reading on, coming back, progress sent later |
| Every page opens | | Home, Browse, search, series, book, collection, read list, each settings page, upright and sideways |
| Local libraries | adding one (part of other tests) | a folder of libraries, switching off, removing (the files stay), a folder chosen again |
| Servers | signing in (`fresh-start`) | a wrong password or address, two servers, sign out, remove with downloads kept or deleted |
| Reading | turning pages, modes; `kept-place`, `turned-device` | double pages, zoom, direction, color correction, going on to the next book, marking as read |
| EPUB | opening (`replaced-epub`) | both readers, contents, text size, the place kept |
| Details | a title changed on the server | editing a book and a series, on a server and on the device; covers |
| Browse | opening a library and a series | sorting, filters, the A–Z strip, selecting several, search |
| Settings | reading mode, download location | what each one changes, and that it is kept after a restart |
| Find details | | looking up, choosing, saving (Play build only) |

A line is done when its last column is empty.
