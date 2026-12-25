# Changes from Komelia

Everything Komalilly changed after departing from [Komelia](https://github.com/Snd-R/Komelia) at release 0.20.0
(commit `9216fd18`, tagged `komelia-0.20.0`; see [README.md](README.md), "About this fork"). Where a change has
automated tests, they are named. These are the changes made leading up to version 1.0.0; the changes after it are in
[CHANGELOG.md](CHANGELOG.md), version by version.

- **Desktop: full screen works, and can be found** (24 Dec; new `WindowsFullScreen.kt`, `FullScreenKeys.kt`;
  `AwtWindowState.kt`, `main.kt`, `BookWindowContent.kt`, `PlatformTitleBar.jvm.kt`, `AppBar.kt`, `ReaderContent.kt`,
  `ReaderHint.kt`, `ReaderKeys.kt`, `SettingsSideMenu.kt`, and both EPUB readers' pages; tests `FullScreenKeysTest`,
  `FullScreenTest`, `FullScreenWindowTest`). On Windows F11 made the window flicker without filling the screen: Java's
  own full screen and the app's change to the window's frame got in each other's way. The frame is now taken off and the
  window made as big as its screen, as browsers do it; then both are put back, a maximized window as a maximized one,
  on Linux too.
  F11 and Alt+Enter switch it on and off in every window, also while reading an EPUB, and count once when held down; F
  does in the comic reader with Gamer Mode. Escape leaves it everywhere: first it closes what is open (a menu, a dialog,
  the reader's controls), then full screen, and only then a book or the settings. There is a button in the
  top bar, which only had the way out, a switch in the comic reader's controls, and a button in the explanation the
  first comic opens with.
- **A download no longer fails over its cover** (24 Dec; new `ChosenCover.kt`; `BookKomgaImportAction.kt`,
  `SeriesKomgaImportAction.kt`; tests in `DownloadIntegrationTest`). Komga makes a book's cover anew when it reads the
  file again. In that moment the cover it had just named was gone, and the whole download ended in an error, its file
  thrown away. The app asks once more now, and a book whose cover can't be had is downloaded without it.
- **Desktop: an EPUB can be left at any moment, and says so when it can't be shown** (24 Dec; new `WebviewFailure.kt`;
  `Webview.jvm.kt`, `WebviewPanel.kt`, `EpubReaderViewModel.kt` and the C code in `komelia-infra/webview/native`).
  On Windows the app stopped answering when an EPUB was closed after full screen: the page's window stayed inside the
  app's, and nothing answered for it any more. It is taken out and closed now. The same for a book left while its page
  was still being made, and for one closed with the window's X, after which the next EPUB stayed empty. A computer
  without a working WebView2 ended the app; the reader now says what is missing, with a button to try again. So it does
  for a second EPUB opened beside another one, which stayed black: there can be one at a time. A call to a page that is
  closed is dropped; it could end the app. A file that is open in a window already comes to the front (`main.kt`,
  `BookWindowContent.kt`): two windows of one book turned each other's pages.
  On Linux the page was freed inside its own loop: a message still on its way from it ended the app, and the loop could
  go on for good, after which the next EPUB stayed empty. It is freed once the loop has ended and what was queued is
  through; its window leaves the app's before the app's goes, its size is set by its own thread, and an error of X no
  longer ends the app (`komelia_webview_webkit2gtk.c`). Proven in the package: left 48 times within a second and a half
  of opening, where the third time ended it before.
- **Desktop: Escape leaves every reader** (24 Dec; new `EscapeHandler.kt`; `ReaderContent.kt`, `ImageReaderScreen.kt`,
  `EpubScreen.kt`, `OpenFileScreen.kt`, `FullScreenKeys.kt`, and both EPUB readers' pages; tests `FullScreenTest`,
  `FullScreenKeysTest`): the comic reader, both EPUB readers, and a book that is still loading or couldn't be opened.
  Only Komga's EPUB reader knew it. One press does one of the steps above, however long it is held, and a book left
  twice in a row no longer leaves the page behind it too.
- **Changing the page layout keeps the page being read** (24 Dec; `PagedReaderState.kt`, tests `PageTurningTest`). D
  (outside Gamer Mode), or the layout in the reader's controls, went on from the first of two pages shown: from page 4
  once through all layouts ended at page 3. A layout changed at the very moment a page had loaded got the old place
  back, which was another page then: the loading, which goes on beside the reader, no longer sets it.
- **Gamer Mode's keys are explained once too** (24 Dec; `PageTurning.kt`, `ReaderHint.kt`, settings migration V55,
  `gamer_mode_hint_shown`; tests `PageTurningTest`, `DatabaseSetupTest`): the first time a comic is read with it, or at
  once in a book's own window that is open when it is switched on. Until now whoever had seen the usual explanation never
  saw it.
- **Desktop: downloaded and local PDFs open in the release build** (24 Dec; `desktop.pro`, in 1.0.638 too). What a
  library looks up by its name only is taken for unused when the release is shrunk: PDFBox lacked its logging, so it
  didn't start, and its handlers of passwords. The new Gradle task `releaseJarsTest` runs the tests of PDFs and archives
  on the release's own jars, at every push; all other tests run on the full code and couldn't see it.
  The packaged Java has the module `jdk.unsupported` too, which PDFBox looks for: it logged an error without it.
- **Desktop: black-and-white scans in PDFs are shown** (24 Dec; `jbig2-imageio` of the PDFBox project, Apache License
  2.0; `PdfPageRenderer`, tests `PdfBoxExtractorTest`, `DesktopPdfPageDrawerTest`). Scanning programs save such pages as
  JBIG2, which Java can't read by itself.
- **What Komga finds while the app copies its lists no longer ends the copy** (24 Dec; `KomgaCopySync.kt`, tests
  `KomgaCopySyncTest`, `KomgaCopyCheckTest`). A book whose series was found after the series had been asked for was
  refused by the database, and the first copy or the daily check ended in an error. Its series, and library, are now
  asked for; what is gone again by then is left out.
- **A damaged scan in a PDF says so on a computer** (24 Dec; `DamagedScanException`, `PdfPages`, tests also
  `PdfPagesTest`, `PageErrorKindTest`, `LocalScannedPdfTest`), also one that claims to be larger than there is memory
  for: the page was white, with nothing said. Read from Komga, that page is asked of Komga first. In a local library the
  book stays readable, without a cover if it's the first page.
- **What the review of Komelia's own code found** (24 December), each with a test that failed before:
  - **Changing the order of a collection or read list keeps what isn't on screen** (`NewOrder.kt`,
    `CollectionViewModel.kt`, `ReadListViewModel.kt`; `NewOrderTest`). Only what was loaded, and not hidden as
    unavailable, was sent as the whole list, so Komga dropped the rest. An answer that comes in during a drag no longer
    undoes it, and a read list that couldn't be loaded can be tried again.
  - **Editing several books or series changes only what was edited** (`FieldOfSeveral.kt`, the two bulk edit dialogs;
    `EditDialogsSendTest`). Tags, genres, publisher, status and more, and their locks, were emptied or unlocked in all
    of them when they weren't alike. The books' Tags tab warned of authors.
  - **Editing a user keeps the rights the dialog doesn't show** (`UserEditDialogViewModel.kt`): Kobo and KOReader
    syncing were taken away.
  - **The server's "remember me" key is renewed once** (`ServerSettingsViewModel.kt`; `LateAnswersTest`), not again with
    every later save, which signed everyone out each time.
  - **The cover picked is the cover sent** (`PosterTab.kt`): of several uploaded ones the last was always used.
  - **Editing Home's rows keeps them as they are** (`OperatorState.kt`, `CustomConditionStates.kt`, the
    `…FilterEditState.kt` files, `FilterEditViewModel.kt`; `HomeRowsKeptTest`, `HomeViewModelTest`). Opening the editor
    and leaving it turned "is not" into "is", "contains" into "begins with" and "no" into "yes", dropped conditions on
    the title and the order of series, deleted the rows turned off in Customize, and all rows when Home hadn't loaded.
    Rows turned off are listed too now, and say so.
  - **A CMYK or 16-bit page smaller than the window no longer ends the desktop app** (`vips_common_jni.c`,
    `SkiaBitmap.kt`; proven with real pictures, as the CI has no picture library). It was handed on as four bytes a pixel
    and had three. A picture that can't be read, or shown, is freed, on Android as it is drawn (`AndroidReaderImage.kt`,
    `ColorCorrectionViewModel.kt`), and Android 8 and 9 say so when there is no memory for one.
  - **A grey page with both an overall and a red, green or blue curve** is shown (`ColorCorrectionStep.kt`;
    `GreyPageCurvesTest`); the picture was closed before it was drawn.
  - **With the device's storage full, books can be read online** (`BookImageLoader.kt`; `PageThatCannotBeKeptTest`): a
    page that can't be kept is shown all the same.
  - **A Wi-Fi's sign-in page isn't kept as a page of the book** (`NotAPictureException.kt`): it was shown at every try after
    that. It is said what it is, and one kept before is asked for again.
  - **A blank or bare page in an EPUB no longer keeps the whole book from opening** in the text reader
    (`TtsuReaderState.kt`; `OddEpubsTest`), and Komga is told the right place in a chapter of several files: it was sent
    17% for the middle.
  - **Turning pages quickly leaves Komga on the last one** (`ReaderState.kt`; `SavedInOrderTest`): pages are sent one
    after the other, the newest first, also when the book is closed meanwhile.
  - **A blank page with "Crop borders" on is shown** (`CropBordersStep.kt`, `PanelsReaderState.kt`;
    `BlankPageCropTest`) instead of an error.
  - **Colour presets can be deleted** (`PresetsState.kt`; `ColorEditorTest`), and a look at Levels keeps the book's curve
    (`ColorCorrectionViewModel.kt`).
  - **A search the server can't answer says so** (`SearchViewModel.kt`; `LateAnswersTest`) instead of "No results", and
    the next one that works shows its results.
  - **A book's page that couldn't be loaded can be tried again** (`BookViewModel.kt`; `LateAnswersTest`).
- **What that review had only read, now proven** (24 Dec), each with its test:
  - **Choosing a library's folder on the server** lists the folders (`ServerFolderDialogTest`). Their kind was compared
    with this app's word "Directory", while Komga says "directory": the list was always empty. A server that is down or
    in trouble is said in the dialog, with Try again; nothing was said, and it stayed empty.
  - **Offline tasks** (downloads, deletes) go on after one that can't be read, such as a newer version's, and after the
    device was full (`QueuedTasksTest`, `TaskProcessorTest`). The first one of those stopped all others at every start.
    One that ran out of memory is told of and leaves the queue.
  - **Desktop: a cancelled download stays cancelled** (`DownloadQueueTest`). It began again at the app's next start. One
    asked for a second time while it ran couldn't be cancelled any more, and was forgotten when the app was closed.
- **Desktop: PDF books read from Komga load faster** (24 Dec; `DesktopPdfPageDrawer`, test `DesktopPdfPageDrawerTest`).
  Their pages are asked for as they are and drawn on the PC, as Android has done since 10 December; Komga had to draw
  each one first. With both on one PC, twelve pages took 2.4 s instead of 3.9 s. A page with a picture Java can't read
  (JPEG 2000) is left to Komga: PDFBox would leave it white and only log it.
- **Desktop: a scanned PDF page that can't be shown says so** (24 Dec; `PdfPageRenderer`, `UnsupportedScanException`, tests
  `PdfBoxExtractorTest`, `LocalScannedPdfTest`). A downloaded or local PDF's page that is nothing but a JPEG 2000 scan
  was white, with nothing said. A downloaded one now comes from Komga while it can be reached; otherwise the
  page says what it is and that the file isn't damaged. The book stays readable, without a cover if it's the first page.
- **Browse's search box is never too small to read** (24 Dec; `LibraryScreen.kt`, test `SearchBoxOrIconTest`). On a
  phone held sideways, a library's name could leave it room for ".." only. There it is the magnifier now, which opens
  the box below, as on a phone held upright.
- **A book downloaded on its own page stays readable when the server goes away** (24 Dec; `BookScreen.kt`,
  `OneshotScreen.kt`, `SeriesScreen.kt` and their view models, tests `LateAnswersTest`, `SeriesViewModelTest`). The page
  is built anew as the app changes over to the downloads, and it took the book as it was when the page was opened,
  before the download: "Not available right now", until it was opened again. It now asks for the book as it is by then,
  and keeps what it has when there is no answer. The pages of a one-shot and a series do the same.
- **Books found while you look are listed** (24 Dec; `SeriesBooksState.kt`, test `BrowseBooksTest`). Browse's books,
  opened while a new library on the device was still being read, stayed at the number there was by then, and a series'
  page didn't show a book added to its folder, until the page was opened again.
- **Dialogs keep still while you type** (24 Dec; `AppDialogs.kt` and its platform parts, `TabDialog.kt`,
  `NameColourDialog.kt`, test `RoomForTypingTest`). On Android the keyboard pushed the whole dialog up, and with every
  letter it jumped and slid back. Dialogs now fit themselves above the keyboard. On a phone held sideways, where that
  leaves room for one field, the title, tabs and buttons make way until the keyboard is gone. A list in the dialog
  that a letter makes shorter (Add to read list) leaves the dialog as high as it was until then. The dialog's window is
  as large as the screen: one as high as the dialog slid along whenever the dialog's height changed.
- **Choosing books in a read list, the last row can be read** (24 Dec; `BookLists.kt`, `BulkActions.kt`, test
  `RoomUnderTheBarTest`). On a phone held sideways, the bar with what can be done with them lay over the titles of the
  last row. The list now goes far enough up for them.
- **A read list or collection shows its new name after it is changed** (24 Dec; `ManagedKomgaEvents.kt`, test
  `LiveEventsAndCoversTest`). Komga 1.23 tells of the change a moment before it can be read, so the page now and then
  asked too early and kept the old name. It now asks half a second later. Komga 1.30 doesn't do that any more.
- **A tap on a letter of the A–Z strip goes to that letter** (24 Dec; `AlphabetJump.kt`, test `AlphabetStripTest`).
  On a phone held sideways it went to the letter above, or did nothing. After the screen was turned the strip was still
  measured by its old height.
- **"Name it yourself" goes to the field** (24 Dec; `NameColourPicker`, test `NameColourPickerTest`), for a library or a
  server. On a phone held sideways the field opened out of view above the button, which seemed to do nothing.
- **Offline filters** (24 Dec; `OfflineSearchTest`, `SeveralServersListsTest`): "is not PDF" and the like also list a file
  that couldn't be read, as Komga does; it was missing. With no library picked (a Home row's editor), the genres, tags,
  authors and so on to choose from are those of the libraries that are listed; they were those of everything on the
  device, a server that isn't shown included.
  - **Home's rows**: "equals" and "not equals" are no longer offered for titles (`HomeRowsKeptTest`): the client library
    can neither send nor store them, so such a row showed an error, and every change made in the editor was lost. Rows
    that can't be saved are told of, and the editor stays open. A group whose last condition is taken away shows it at
    once. Rows of books by their pages are in that order (`BookOrdersSentTest`): Komga was asked in words it ignores.
  - **The last page of a list, once empty** (its last book or series deleted), gives way to the one before it, in
    collections, read lists, Browse and series (`ListPagesTest`).
  - **A one-shot opened before the libraries are known** is shown once they are (`LateAnswersTest`); its error stayed.
  - **The desktop's recent downloads** say which one failed, and why (`FailedDownloadNoticeTest`); it seemed to go on.
  - **A font of your own without Latin letters in its name** stays chosen in the text reader (`UserFontNameTest`).
  - **Scrolling through pages**: a page given up while loading can't end in an error when its size is looked up.
- **Offline, search, filters and orders give the same answers as Komga** (`SearchOperatorUtils.kt`,
  `SeriesSearchHelper.kt`, the `Exposed…Repository` files, `PlainText.kt`; tests `OfflineSearchTest`, `PlainTextTest`,
  and `SameAnswersLiveTest`, which asks a real Komga and the downloaded copy of its books the same 60 questions).
  Among the downloaded books, a filter by tag ended in an error; an author, tag, genre or title with a capital letter
  was never found; "complete" and "shared with a label" gave the opposite; a "%" or "_" that was looked for meant
  "anything"; "older than" and "after number" left out the age and the number themselves; and a tag of two series was
  listed twice. "Élan" came after "Zot", wasn't among the E's of the A–Z strip and wasn't found by "elan": titles are
  compared without their accents now, as on Komga. A list also said the wrong way round whether it was the first or the
  last page.
- **A series can be marked as unread offline and in a local library** (`OfflineModule.kt`,
  `ProgressCompleteForSeriesAction.kt`, `ExposedOfflineTasksRepository.kt`; tests `LocalCallsTest`, `QueuedTasksTest`,
  and `SameReadingLiveTest`, which does every step of reading on a real Komga and on the downloaded copy and compares).
  It ended in an error, as the app never had that action at hand. Marking a series as read noted its text books as
  finished at page 0. `EveryCallLiveTest` makes every call the app knows to a real Komga.
- **Every setting is tested to be kept** (`SettingsSavedTest`, `SavedColoursAndFontsTest`): each one the app has is
  found by the test itself, changed, and read again after the app's database was opened anew; and changing one changes
  no other.
- **Browse without end keeps its place when something changes** (`SeriesBooksState.kt`, `LibrarySeriesTabState.kt`;
  tests `BrowseBooksTest`, `BrowseSeriesTest`): scrolled down in Browse › Books, any change on the server put only the
  last part of the list there, without all that came before it; a slow next part brought back the list from before a
  search, or mixed into the new one; and a book chosen while the next part loaded was no longer chosen after it. What
  is chosen is only what is listed: a series that had left the list stayed chosen unseen, and an action was done to it
  too; and once no chosen book was listed any more, an empty page stayed, for choosing nothing (device test
  `browse-books`).
- **"Hide Komga edit and library tools" hides Edit for several books or series too** (`BookBulkActions.kt`,
  `SeriesBulkActions.kt`; tests `MenuActionsTest`, on devices `lists-and-editing`): it hid it for one only.
- **The actions for the things chosen aren't under Android's buttons any more** (`BulkActions.kt`; tests
  `ActionsForSeveralTest`, on devices `browse-books`): with three buttons at the bottom they lay half under them. They
  are above the keyboard, too, when it is open; choosing the first one puts it away.
- **What the pages ask and send is tested** (`ListPagesTest`, `SettingsPagesTest`, `FilterChoicesTest`,
  `MenuActionsTest`, `EditDialogsTest`, `LiveEventsAndCoversTest`, `SeriesGoneFromKomgaTest`): search, read lists,
  collections, a book's and a one-shot's page, the settings pages, every filter, every entry of the menus, and that the
  edit dialogs send only what was changed.
- **The http:// / https:// button before an address sets what it shows** (`TextFields.kt`, both address fields; test
  `SchemeButtonTest`). From 5 December (`5ca7878a`, in 1.0.638 too) a tap on it changed only what was shown: with "Allow
  insecure connections" on, a tap on http:// showed https:// with a closed lock while the sign-in still went over
  http://, the password with it. The same on the Komf page and in Komf's settings.
- **Replacing a downloaded book on Android never leaves the device without one** (new `DownloadPlacing.kt`;
  `BookDownloadService`, `LocalFolderAccess`, `MissingDownloads.kt`; tests `DownloadPlacingTest`, `MissingDownloadsTest`,
  on devices `replaced-in-folder.yaml`). In a folder picked with Android's folder picker the old copy was deleted before
  the new one got its name, and when that failed the new one was deleted as well. Now the old copy is only moved aside
  ("Book.cbz.komalilly-old") and deleted once the new one is in its place; when that fails it gets its name back, also
  at the next look when the app was ended in between. The same where a folder can't replace a file in one step, and a
  download that is in its place is no longer deleted by a fault after that.
- **A downloaded book's file that can't be deleted is told of** (`BookDeleteFilesAction`, `TaskFailure.kt`,
  `DownloadsMover.kt`; tests `BookDeleteFilesActionTest`, `TaskFailureTest`). It stayed in the download folder and
  nothing said so. Now a notice names it, one for all the files deleted together, also when the folder can't be reached
  (the card is out); on a computer a file in use is tried again a few times first. After moving the downloads, Settings
  says how many old copies are still in the old location. A finished download that can't be saved has its own words too:
  it said that the server couldn't be reached (test `DownloadErrorsTest`).
- **The pages before and after a book are alike, and lead to its cover or to where it was left** (`BookCards.kt`,
  `ReaderState.kt`; tests in `BookCardsTest`, on devices `next-book.yaml`). The one before a book was text only; it has
  the previous book's cover now, as "Next up" has the next one's. Both have "Start from the cover" and, for a book left
  halfway, "Continue from page 12". Turning the page still goes to the next book's cover, or to the last page of the one
  before. Coming to the cover of a book that was begun or read keeps its place until a page is turned in it; going on to
  the next book used to set it to page 1. On a phone held sideways the cover is beside the words: the button was below
  the screen.
- **Continuous mode has the same card between two books** (`ContinuousReaderContent.kt`, `ContinuousReaderState.kt`; tests
  in `ContinuousCardsTest`, on devices `next-book-scrolled.yaml`), with the cover and both ways in, in place of
  "Previous:" and "Current:". It is "Next up" when come to from the book before, "Previous book" from the one after. It
  replaces the line of text for a book that opens by itself, too. Home goes to the first page, not to the card. A tap that
  would leave the card cut off stops with all of it on screen.
- **Reading on in Continuous mode keeps the places in the books** (same files). Scrolling on into a book left halfway set
  it to page 1, and back into the one before marked that as read. When the next book's newer version was asked for
  instead, the pages scrolled to in it were saved for the book just finished. Several books shorter than the window, and
  scrolled past at once, had their pages saved for the wrong book. The page a book opened on was one off after a book
  without pages. A jump back while a page of the next book was on the screen saved a page further on than the one jumped
  to (`PageReached.kt`, Komelia's).
- **A tap back in Continuous mode goes back by a screen** (`ContinuousReaderState.kt`). Pages whose size isn't known yet
  begin at a guess, and it was half a screen in another book than the one read: they grew after they were scrolled past,
  and the tap went pages too far on a wide screen. The guess is now the page's own size where it is known, then the
  nearest known page's. Sizes were looked at before the picture was open, so most stayed unknown for good; they are
  waited for now. The last page above a card was drawn only as far as the card's place.
- **"Next up" stays when the device is turned, and when it is turned to very fast** (`PagedReaderState.kt`,
  `PanelsReaderState.kt`; tests in `PageTurnLoadTest`). Only going to a page puts the card away now, not the loading of
  one, which a new window size starts again.
- **A failed download says why, in plain words, wherever you are** (`DownloadPlacing.kt`, `BookDownloadService.kt`,
  `DownloadWorker.kt`, `FailedDownloads.kt`; tests in `DownloadIntegrationTest`, `FailedDownloadsTest`,
  `KeepNextDownloaderTest`, on devices `card-downloads.yaml`). With the download folder gone (a card taken out) Android's
  notification showed technical text, a computer said that the server couldn't be reached, and the app told of it on
  the Downloads page only. Now there is a notice too, one for all the books that failed for the same reason. "Keep next
  downloaded" leaves such a book alone for an hour instead of failing again with each page. A full device is told of in
  notices too; it was taken for the server not answering.
- **The card after a book's last page stays when the page has loaded** (`PagedReaderState.kt`, `PanelsReaderState.kt`;
  test in `PageTurnLoadTest`). Turned to while the last page was still loading, "Next up" went away again.
- **One name for the plain http switch**: "Allow insecure connections", in Settings > Accounts & libraries as on the
  sign-in form (it said "Allow plain http for this server" there).
- **The privacy policy says more** (`PRIVACY_POLICY.MD`): a Komga API key and when it is kept, and the files written next
  to books (`.komalilly`, and `series.json` as Mylar writes it).
- **74 texts nothing uses any more are gone** (`strings.xml`), 37 of them from Komelia, also in Chinese.
- **The build server builds the release version too** (`.gitea/workflows/android-debug.yml`): shrunk and obfuscated as
  Google Play's is, which can fail where the debug build doesn't.
- **A link in a kept library no longer costs the files it leads to** (`LocalFolderAccess`, `KeptLibraries.kt`; tests in
  `LocalFolderAccessTest`, `KeptLibrariesTest`). When a removed server's kept downloads moved with the download location,
  the old folder was deleted through any link in it, with the user's files on the other side. Now the link itself is
  deleted, and nothing beyond it. A link leading back to a folder it is in keeps the library where it is.
- **Mylar's `series.json` is only changed when it can be read** (`LocalSidecars.kt`, `LocalSidecarWriter.kt`; tests in
  `LocalSidecarsTest`, `LocalSidecarWriterTest`). Editing a series replaced one that couldn't be, and what else was in
  it was lost. It stays as it is now (the edit is in Komalilly's own file). One that starts with a byte order mark is
  read.
- **A repair of the app's data that stops halfway loses nothing** (`DatabaseRepair.kt`; tests in `DatabaseRepairTest`).
  "Try again", or the next start, opened an empty app. The repaired database is now made beside the damaged one, and
  they change places only when it is whole; stopped at that, the next start finishes it.
- **A book marked unread on Komga while the app was closed stays unread** (`SyncReadProgressAction.kt`,
  `BookKomgaImportAction.kt`, `LocalFirstBookApi.kt`, `ProgressMirror.kt`, `DeviceProgressMirror.kt` (now in
  `komelia-domain/core`), offline V19; test `MarkedUnreadOnKomgaTest`, on devices `marked-unread-while-away.yaml`). The
  app sent back the progress it had from there or had already sent, an EPUB's even as read. It now keeps whether Komga
  has had a book's progress, and sends only what was read here since.
- **Forgotten passwords and sign-ins stay forgotten on a computer** (`AppKeyring.kt`, `LinuxSecretService.kt`,
  `ArchivePasswords.kt`, `ServerSessions.kt`; tests in `AppKeyringTest`). When the system's password store refused to
  delete one, it was back at the next start. Which one it is (never the password) is now noted in
  `forgotten-passwords.json` beside the databases: it isn't used again, and is deleted when the store allows it.
  On Linux the library locked all of the user's passwords before deleting one, so that the computer asked for their
  password again, and deleted nothing with that question closed; the app now deletes its own entry and nothing else
  happens. Tried on a real GNOME Keyring (`LinuxKeyringLiveTest`).
- **A card pulled out during a scan marks no book unreadable** (`LocalLibraryScanner.kt`; tests in
  `LocalLibraryScannerTest`). The books not read yet were, until a scan was asked for. The scan ends instead.
- **A folder chosen while the library is being scanned stays chosen** (`LocalLibraries.kt`, `saveScan` in
  `LocalLibraryRepository.kt`; tests in `LocalLibrariesTest`). The end of the scan put the old one back.
- **"Choose folder" refuses the download folder** (`LibraryFolderCheck.kt`; test in `LocalLibrariesTest`), as adding a
  library does, and names the library a folder overlaps with instead of its path.
- **Reading progress keeps its own dates and numbers** (`ExposedOfflineReadProgressRepository.kt`; tests in
  `MarkedUnreadOnKomgaTest`). It was saved as last changed when it was begun, and saving one account's took the other
  accounts' numbers of read books in that series away. Both are from Komelia.
- **Swiping turns the page as the finger goes** (new `PageSwipe.kt`; `ReaderContent.kt`, `PagedReaderContent.kt`,
  `PagedReaderState.kt`, `ScreenScaleState.kt`; test `PageSwipeTest`). A swipe that took longer than 0.6 seconds, was
  shorter than an eighth of the screen or more than 34 degrees askew did nothing, and gave no sign. Now the page goes
  with the finger and the next one comes in beside it. Let go 40 dp from where the finger went down (the same on every
  screen), or after a flick of 16 dp, it turns, else it goes back; there is no time limit, and 45 degrees askew is
  fine. On a device that stutters, where Android tells only the swipe's two ends, it turns too. A swipe Android takes
  for Back, or that a second finger joins, turns nothing. A page zoomed in on is moved first, as before. Panel by panel
  the page goes with the finger too, but nothing comes in beside it.
- **With two pages side by side a swipe goes on by one** (new `PagePairs.kt`, with Komelia's pairing from
  `PagedReaderState.kt`; `PageSwipe.kt`; tests `PagePairsTest`, `PageSwipeTest`): pages 2 and 3, then 3 and 4, so a
  picture over two pages is seen whole however the book is paired. The page that stays goes over to the other side. A
  tap or a key goes on by both, from there. On a wide screen with one page the next one comes in from the edge at once.
  A page that is there already no longer turns into "Downloading" while the one beside it is loaded.
- **Two pages side by side open like a printed book** (`PagePairs.kt`, `PagedReaderState.kt`, `PagedReaderContent.kt`;
  tests `PagePairsTest`, `PageSwipeTest`). After the cover, page 2 is alone on the right, with the left side empty where
  the inside of the cover would be; a swipe moves it over and page 3 comes in. It was paired with page 3, so every pair
  a tap showed was one page off from the printed one. In a book read right to left the sides are swapped. "Offset pages"
  still pairs them the other way, and "Double pages (no cover)" is as it was.
- **A page is drawn anew when its room on the screen changes** (`TilingReaderImage.kt`, `PagedReaderState.kt`; tests
  `ReaderImageSizeTest`, `PageTurnLoadTest`). A page alone was laid out in the whole width at half the zoom, and one of
  two in half the width at full zoom. The picture is as large either way, so it was kept, and then drawn at twice its
  size and cut off: seen on a phone held upright, where a page alone was swiped to the one beside it.
- **A changed reading direction counts for swipes at once** (`ReaderContent.kt`; test `PageSwipeTest`). Swipes went on
  the old way until the book was opened again or the screen turned.
- **"Reader controls by double tap or swipe up" leaves reading on alone** (`PageSwipe.kt`, `ReaderContent.kt`; tests in
  `PageSwipeTest`). With it on, scrolling on in continuous mode, or down a page taller than the screen, opened the
  controls each time. Now a swipe up opens them where it doesn't move the page; a double tap does everywhere. Where no
  page was under the finger, a drag also counted as a tap.
- **On a computer the comic reader shows how pages turn** (new `PageTurnSigns.kt`, `PageTurnWords.kt`, `ReaderHint.kt`,
  `PageTurning.kt`; `ReaderContent.kt` and the three readers; test `PageTurningTest`). Nothing on screen said that a
  click at the side turns the page. While the mouse moves, a round arrow is at each side where there is something to
  turn to; the one on the mouse's side is lit and says what a click does ("Next page", "Previous book", ...) and which
  key does the same. The mouse's pointer is a hand there, and the place in the book is shown below. All of it goes when
  the mouse rests for 2.5 seconds. A book read from right to left has the sides swapped. The first comic opened explains
  the three parts of the page once, and never again (`page_turn_hint_shown` in settings migration V54), also not after
  "Reset all". Phones, tablets and touch on a computer show none of this.
- **Gamer Mode, on a computer** (new `ReaderKeys.kt`, `SettingsSections.kt`; tests `PageTurningTest`,
  `DatabaseSetupTest`). An experimental feature, off by default: in the comic reader A and D turn the pages and the
  spacebar opens the controls. The arrow keys and M still do, and P changes the page layout, which D does without it.
  The help and the arrows name the keys that count. Settings migration V54 (`gamer_mode`).
- **A book of one page can be come back to from both its ends; the layout can be changed between two books**
  (`PagedReaderState.kt`, `PanelsReaderState.kt`; tests in `PageTurningTest`). From the page before or after a book of
  one page there was no way back to it. Changing the page layout, its offset or the scale (or the window's size) in the
  moment when no page is loaded ended in an error.
- **Without any library the app stays open, and Home and Browse lead to setting one up** (`NoLibraries.kt`,
  `HomeScreen.kt`, `LibraryScreen.kt`, `SettingsNavigationViewModel.kt`; tests `NoLibrariesTest`, `SignOutTest`; screen
  driver tests `no-libraries`, `no-local-library`). Signing out of the last server ended on the first start's page.
  Now the app goes on with what is on this device, even if that is nothing, and starts that way the next time. With no
  library, Home and Browse say so, with a button to Accounts & libraries; with every library switched off there, they
  say that instead. A server signed out of keeps its card there, with Sign in, also offline. Settings opened at a
  section on a phone opens it every time, not only the first (`MobileSettingsScreen.kt`).
- **Signing in while offline asks the server** (`LoginViewModel.kt`, `LoginScreen.kt`; tests in `LoginViewModelTest`).
  In offline mode the form asked this device's copy of the account, which takes any password. Now it leaves offline
  mode first, and goes back to it when the sign-in is refused or cancelled. Back then keeps the server used before,
  not the address that was tried.
- **A tap on a series always opens it** (`ServerAvailability.kt`; test `OpenSeriesTest`). The tap was handled by its
  card, so one replaced in that instant, as its list refreshed, took the tap with it.
- **The computer's app icon is in Komalilly's colours** (`desktopApp/src/main/resources/ic_launcher.png` and `.ico`,
  drawn by `work/icons/desktop_icon.py` from `komalilly_mark.xml`): the lily bud cut out of a Komalilly-green disc, as
  on the Welcome screen, for the Windows installer, taskbar and windows and every Linux package (the owner: the black
  and white bud was no good there).
- **Windows calls the app Komalilly** (`build.gradle.kts`, `description`): the program's description, which Windows
  shows as its name in "Open with" and Task Manager, was still Komelia's "Komga media client". The Linux packages have
  their own text.
- **"Open with" on the computer: a CBZ, CBR or EPUB opens in a window of its own; one copy of the app runs**
  (`main.kt`, `BookWindowContent.kt`, `SingleCopy.kt`, `DesktopIncomingFiles.kt`, `DesktopAppModule.kt`,
  `build.gradle.kts` file associations, `packaging/linux/komalilly.desktop` and `package.sh`; tests
  `DesktopIncomingFilesTest`, `SingleCopyTest`, now in CI with the desktop app's other tests; `work/openwith-check.py`
  on Windows). Double-clicked in the file manager (or "Open with"), a book opens in its own window, only that book,
  as on Android: its place is kept, the file is only read, and it is in no library. The main window stays as it was;
  started for a book, the app shows only the book's window and ends with it. The .msi and the Linux packages register
  CBZ, CBR and EPUB (not PDF, the owner's choice; a default app the user chose stays). A second start hands its book
  to the copy that runs (a start without one brings the main window forward), so two copies never share the
  databases; one that doesn't answer is said plainly. The hand-over comes before the log is set up, which a later
  start would otherwise have emptied.
- **Open with on the computer, mended after a code review** (`main.kt`, `SingleCopy.kt`, `ViewModelFactory.kt`,
  `EpubScreen.kt`; tests in `SingleCopyTest`). A fault in one window is shown at once (it waited for the last other
  window to be closed, maybe much later), and Restart opens the main window (with only a book's window open before, the
  app ended instead). The EPUB reader's full screen acts on the window it is in, not the first window the app opened.
  A book given with a path relative to the terminal's folder is found when another copy runs. A copy whose windows hang
  no longer answers that it took a book (the book never came, and nothing said so); the later start says it doesn't
  answer. The address a running copy leaves for later starts is removed when another copy takes the lead and when the
  app ends, so the secret and books' paths are never sent to whatever has an old port.
- **The keyboard is in the window's content, not its frame** (24 Dec; `BringForward.kt`, test `BringForwardTest`). A
  window asked for the keyboard by itself, and then its frame has it, where nothing listens: always in the main window
  brought forward by a second start of the app, and on a slow computer in some EPUBs just opened. Escape, F11 and the
  arrow keys did nothing until the window was clicked. The keyboard now goes where it was in the window last.
- **A book opened while the app closes** (`SingleCopy.kt`, `main.kt`; tests in `SingleCopyTest`). The copy that runs
  answered "taken" for a moment after its last window had closed, and ended with the book unopened; or the new start
  said that Komalilly was running already when nothing was. A copy on its way out takes nothing now, and the later start
  waits for it to be gone and shows the book itself.
- **Turning the device doesn't tell the reading mode again; the damaged-data page's status bar is readable**
  (`ReaderContent.kt`, `ReaderState.kt`, `DamagedDataView.kt`; screen driver tests `turned-device`, `damaged-data`).
  The short message with the reading mode ("Paged, left to right") showed as a book opened and again at every turn of
  the device (Komelia's): now once per opening. The page about damaged saved data is always dark, but its status bar
  icons followed the device's light theme, dark on dark: now light.
- **An EPUB read online keeps its reading place on the device, downloaded or not** (`ProgressMarkAction.kt`,
  `ProgressMarkProgressionAction.kt`; tests `ProgressMarkActionTest`, `ProgressMarkProgressionActionTest`). The
  device's own copy of a reading place (for reading offline later) failed at every page turn for an EPUB that isn't
  downloaded: only a download brings the book's list of positions. A comic EPUB now keeps its page, a text EPUB the
  reader's own point; to Komga a comic EPUB's place goes as a page only, so nothing less than before is sent. Found by
  the Windows installer's once-over (20 Dec).
- **Awkward file names in local libraries** (`LocalLibraryScanner.kt`, `UnreadableBook.kt`, `UnreadableBookScreen.kt`,
  `ReaderPageError.kt`, `FileNameEncoding.kt`; tests `AwkwardNamesTest` on Windows and on Linux in Docker
  (`packaging/test-linux.sh`, as an ordinary user), `PageErrorKindTest`, screen driver test `awkward-names`). Names
  that differ only in case, symbolic links (also one back to the library), paths past 300 characters, "é" written as
  one letter and the Mac way, Japanese and emoji names all scan and open. A file the computer's permissions shut out was
  noted as damaged: now it is said as such, tried again at each look, and opens once it may be read; a series folder
  shut after it was read is kept, with its books. On Linux started with a language setting that isn't UTF-8, Java
  could not read any name with an accent or Japanese: the app starts itself again with C.UTF-8, or says so plainly in
  the Problems list.
- **A folder the app may no longer read is said as such, and given back by choosing it again**
  (`LocalFolderAccess`, `LocalFolderWatch.kt`, `LocalLibraries.kt`, `OfflineModule.kt`, `ChooseFolderAgain.kt`,
  `StatusBud.kt`, `ServerMarks.kt`, `ReaderPageError.kt`, `BookScreenContent.kt`, `PermissionDialogs`; tests
  `LocalLibrariesTest` (chosen again: only the same folder, also for a folder of libraries), `LocalFolderWatchTest`,
  `PageErrorKindTest`, screen driver test `folder-access`). When Android had forgotten that the app may read a local
  library's folder (after a restore onto a new phone, say), the bud said the folder "isn't where it was · looking again",
  which looking again could never mend, and the reader said the file "may have been moved". Now the app tells a folder it
  may no longer read from one that is gone: the bud's card, the book's page and the reader say so, with **Choose it
  again**, which opens Android's folder picker at that folder. The same folder brings the library back as it was (same
  series, reading places and details, nothing scanned anew or removed; for a folder of libraries, every library in it);
  another folder is turned down, naming the one it needs, and changes nothing. Nothing is removed however long the leave
  is gone.
- **A sign-in page in front of the server is said as such** (`UnreadableAnswer.kt`, `ErrorKind.kt`,
  `ServerHeartbeat.kt`, `ServerConnection.kt`, `LoginViewModel.kt`, `PlainErrors.kt`; tests `ErrorKindTest`,
  `SignInPageInFrontLiveTest` against a real Komga behind Caddy (`work/komga-proxy`), screen driver test
  `sign-in-page`). A sign-in service in front of Komga (Authelia, Authentik and the like) that answers with a 401 page
  of its own was taken for Komga refusing the sign-in: "The username or password isn't right", or "Your sign-in ran
  out", which signing in again could never mend. One that sends to its own sign-in page was "not a Komga server". Both
  now say a sign-in page stands in front and the app can't sign in there; the server check counts it as a server out of
  reach (the downloads read on), not as one that answers. Komga on a sub-path behind a reverse proxy was tested too, its
  sign-in, downloads and progress: it works as it is.
- **A damaged saved-data file is said plainly at start and repaired** (`DamagedData.kt`, `DatabaseRepair.kt`,
  `KomeliaDatabase.kt`, `ExposedRepository.kt`, `DamagedDataView.kt`, `DamagedDataStart.kt` on Android and desktop,
  `MainActivity.kt`, desktop `main.kt`; tests `DatabaseRepairTest`, `DamagedDataViewTest`, `ErrorKindTest`, screen
  driver test `damaged-data`). One of the app's databases damaged (cut off, a fault in the storage) stopped every
  start: the crash page on Android, the error window on desktop. Now a page says which saved data is damaged and offers
  Repair: the damaged file is set aside in the folder `damaged` (kept, never deleted), a new one is made and every row
  that can still be read is copied into it, also the rows after a damaged part; then it says what came through whole,
  in part or not at all, and what to do about it (sign in again, add local libraries again). Damage found while the
  app is in use is said in plain words and noted, and the next start offers the repair (or "Not now"). Book files are
  never touched. The database of books opened from other apps is repaired without asking.
- **A full disk is said as such, leaves no half-written files, and the app writes again once there is room**
  (`ErrorKind.kt`, `PlainErrors.kt`, `LocalFolderAccess` on Android and desktop, `SturdyDataSource.kt`,
  `KomeliaDatabase.kt`; tests `DiskFullTest`, run by `packaging/test-small-disk.sh` in Docker on a 16 MB RAM disk,
  and `SturdyConnectionTest`). A download that filled the device was said as "can't reach the server", and the
  database's own "disk is full" as an unknown error; now both say the device's storage is full. A details file
  written beside the books on a full disk no longer leaves a half-written copy behind. And after SQLite's "disk is
  full" the app's database refused every write, even after room was made, until the app was started again: SQLite
  ends the transaction itself on that error, sqlite-jdbc didn't notice and from then on wrote each statement outside
  a transaction (so a retried write broke the table's unique key). Its connections now begin the next transaction
  themselves.
- **Reading progress goes up in the right order even when the device's clock is wrong** (`ServerClocks.kt`,
  `SyncReadProgressAction.kt`; tests `ServerClocksTest`, and three in `LiveKomgaTest` against a real Komga). Progress
  read offline was compared with Komga's by the device's own time: a phone a few hours ahead overwrote progress made
  later on another device, one behind threw away what was read offline, and a clock put back after a sync kept what
  was read since from ever being sent. Each server's time is now learnt from its answers and the device's times are
  set right by it; a last sync later than now means everything is looked at. The three tests fail without the fix.
  Also: `LocalLibrariesTest` waits for the start-up scan before renaming a folder (Windows refused it once).
- **A book or series with no picture gets a drawn cover** (`DrawnCover.kt`, `ThumbnailImage.kt`, test
  `DrawnCoverTest`): the Komalilly bud on the accent's soft colour, with the title under it where the cover is
  big enough and the title isn't already written on the card. An EPUB with text only, or a cover that couldn't be
  had (offline, server down), showed an empty grey or white card.
- **The sign-in page's local-libraries strip stays readable in a narrow window** (`LoginContent.kt`, test
  `NoServerStripTest`): where there isn't room beside the text, its button goes under it, instead of squeezing the
  text into a column a few words wide (seen on Ubuntu at the default window size).
- **The Linux native libraries build from scratch again, and a copy task no longer ends in an error**
  (`cmake/linux-x86_64.Dockerfile`, `build.gradle.kts`, `.gitignore`, the scripts in `packaging/`). The compiler's image
  had an old copy of a system header that no longer fits Debian 12's updates, so nothing compiled; the copy is removed.
  `windows-x86_64_copyJniLibs` copied the files and then said BUILD FAILED, because Gradle couldn't store the task for
  the next run. Git now ignores the copied native libraries, and the four scripts in `packaging/` can be started without
  `bash` in front.
- **Every package can be built from a clone** (`packaging/build-linux.sh`, `packaging/build-rar-windows.sh`,
  `packaging/docker/`, README "Building"). The Linux packages (.deb, .rpm, AppImage, .tar.gz, Flatpak) are built in
  Docker on Debian 12 with every download pinned to a checksum; the Windows CBR library has a script of its own; the
  README says step by step how to build each package, sign the APK without the key ever entering the repository (and the Google Play bundle with an
  upload key of its own), and
  check what was built. Shell scripts and Dockerfiles keep LF line endings on Windows checkouts too
  (`.gitattributes`). Until now the packages were made with scripts that lived only on the developer's computer.
- **A kept API key is kept on computers too** (`KeyringSecretsRepository`; test `KeyringApiKeyTest`, on Ubuntu 24.04).
  On Linux and Windows the key was never put in the password store, though the form said it was kept: Komelia left the
  desktop's key methods empty, so the key had to be typed in again at every start. It is now kept there like a password
  sign-in, under a name of its own, and signing out removes it.
- **Local libraries' names and colours are there from the start** (`LocalLibraries`; test `LocalLibrariesStartTest`).
  The first look at them could start before the app had finished making them and stop there (seen in the AppImage on
  Ubuntu): the library menu then lacked their names and colours until one of them changed.
- **Files next to the books are replaced even when Windows has them busy for a moment** (`LocalFolderAccess`, desktop;
  test `LocalBookDetailsTest`). Windows refuses to replace a file that the app, a virus scan or the search indexer has
  open at that instant; such a write (the Find details undo copy, a book's metadata file) failed with "Can't write in
  the series folder". It is now tried again for up to three quarters of a second, and a failed one leaves no half-written
  copy behind.
- **Find details picks the right ComicVine series far more often** (`DetailsSearch`, `Matching`, `SeriesNames`; tests
  `DynamicSearchRulesTest`, `MatchingRecordedTest`). Measured on 224 series whose right ComicVine entry is known, under
  715 names real libraries give them: right first went from 91.3% to 99.1%, with no wrong "Good match". The search now
  changes with the name: a folder name with " - " for a colon is also searched with the colon ("Y - The Last Man" finds
  "Y: The Last Man"); a year written at the end without brackets ("Batman 2016") is used as the year, but a number that
  is part of the name stays ("Spider-Man 2099"); when a year is known and nothing found has both the name and that
  year, it searches again with the year, as a name shared by many series crowds the newer ones out. A name without its
  subtitle only comes close, never counts as the same title; and having exactly as many books as a run has issues
  settles between runs of one name, except for translations. Later the same day: English-language reprint houses
  (Titan, Gemstone, Russ Cochran) count like the publishers of translations, a little lower beside an original of the
  same name; an edition with "The" before it ("… - The Collected Edition") is cut whole. A name that says it is a
  collected edition ("Collected Edition", "Omnibus", "Compendium", "Deluxe", "TPB"…) now looks for one: an entry whose
  own name says so too counts as the same title, gets points for it and shows "collected edition, as named" (the
  user: "if it's explicitly called a collected edition in the title it should look for that"); a name that doesn't
  say so is scored as before. The user's library: 29 of 33 real names right first (was 28). Right first 99.7% (713 of
  715); on 28 series of the user's own library with ComicVine links, 28 of 33 real names (the user asked for a deep dive, ComicVine first, with
  ComicVine's limits spared: every answer cached, at most 60 requests an hour).
- **Two real Komgas on one machine keep their own sign-ins, tested** (test `TwoKomgasLiveTest`). Cookies ignore the
  port and both Komgas name theirs alike, so on a NAS with two Komgas one sign-in could take the other's place. Signed in
  to both by password with "keep me signed in", each stays its own in use, after a restart, and when the other is signed
  out. Runs with two test servers given (`KOMGA_LIVE_HOST`, `KOMGA_LIVE2_HOST` and their accounts); nothing needed
  changing.
- **Tests against a real Komga, through a go-between that fails the way networks do** (`FaultProxy`; tests
  `LiveKomgaTest`, `HeartbeatLiveTest`, `HeartbeatCertificateTest`). The offline side's tests talk to a fake Komga that
  answers as their authors think Komga does; these talk to a real one. A real book downloads whole and reads offline; a
  file cut halfway, or one that stops coming, ends in an error and leaves nothing on disk; pages read offline reach the
  server. The status check, with the app's own client, sees a stopped server and a frozen one (connections open, nothing
  answered) as down in time and as up once back, and a certificate that expires while the app runs as the
  certificate. They run only with a test server given (`KOMGA_LIVE_HOST`, `_USER`, `_PASSWORD`); the download and API
  key tests passed on Komga 1.21.3, 1.26.0 and 1.30.3 (the user asked for integration tests where they'd fortify the app).
- **A download that can't reach the server at all ends in a download error** (`BookDownloadService.start`; test
  `LiveKomgaTest`). Its very first question to the server was outside the download's error handling: the failure
  escaped, and on the desktop it never reached the Problems list.
- **A refused certificate is told as such when the server's name has two addresses** (`isCertificateFailure`; tests
  `CertificateProblemTest`, `HeartbeatCertificateTest`). With a name that has an IPv6 and an IPv4 address and a server
  on only one (common with Docker and reverse proxies), the client reports the first address's refusal and keeps the
  second's certificate refusal as "suppressed": the app said the server couldn't be reached, not that its certificate
  had expired. The suppressed errors are now looked at too.
- **Upgrading an old database is tested from every earlier version, and one that couldn't be opened can** (`OldKomgaCache`;
  tests `DatabaseUpgradeTest`, `RealDatabasesTest`). For each version, a database is made as it was then, a few rows go in
  every table, and it is opened the way the app opens it on start: every later migration runs on real rows, and none may
  fail or lose them. Databases the app really wrote on the test devices are kept too (`db-fixtures`, covers made one
  byte) and opened the same way; one is added at each release. This found that a database from before offline mode
  (version 11 or older) with rows in upstream's old Komga cache could never be opened again: V12 drops those tables, and
  a parent table with rows still pointing at it can't be dropped. Their rows are now deleted just before V12 runs (it
  drops them the moment after); V12 itself is unchanged, as an applied migration must stay as it was (the user asked
  for upgrades to come first).
- **A title row without the bud no longer stops the app** (`BudTitleRow`; test `BudTitleRowTest`). Before the app knows
  of any server, and with nothing under way, the bud draws nothing; the title row took it as always there and the
  Windows app stopped on it. The bud now has a place of its own in the row, empty or not.
- **Opening a book puts it first in Keep reading** (`ReaderState.initialize`, `saveOpeningPlace`; tests
  `OpenedBookSavedTest`, `OpeningPlaceTest`). Every reader saved the place only when it moved, so a book only opened
  stayed where it was on Home until a page was turned. Now the picture reader (comics, PDFs) and both EPUB readers save
  the place on opening: a book being read at the page it is on, with the time of now, and a book not begun at its start. A
  finished book stays finished, opening a book of one page doesn't mark it read, and a book opened with "Read
  incognito" is saved no more than before.
- **The automatic build makes the CBR library itself** (`.gitea/ci/build-rar.sh`), from the sources in the repository, and
  keeps it until they change. The other native libraries still come ready-made. The tests with CBR books run there now, too;
  without the library they were left out.
- **The sign-in page offers local libraries only at the first start** (`LoginScreen`, device test
  `sign-in-from-settings`). Opened from inside the app (Add in Accounts & libraries, Sign in again, signed out there) it
  is about Komga only: the Add menu already offers a local library, and the strip under the form made it look like the
  Komga choice could be a folder (the user).
- **A refused secure connection says why, in a few words** (`CertificateChecks`, `readServerCertificate`,
  `ErrorKind.CERTIFICATE`; tests `CertificateProblemTest`, `CertificateServersTest` with real HTTPS servers made for the
  test, on the device `certificate-errors`). "The server's certificate expired on 2026-03-14", "…is for nas.example, not
  komga.home", "…is self-signed, and this device doesn't trust it", "…is from Home CA, which this device doesn't
  trust", "…is valid only from …. Is this device's date right?". The certificate is read once to say so (a handshake
  only, nothing sent). On the sign-in page, the start page, error pages ("Not a safe connection") and the bud's row
  for the server. A refused certificate was taken for a server that doesn't answer: the start went offline by itself
  and said the server couldn't be reached. "Allow insecure connections" stays what it was: plain http only, never a bad
  certificate (the user).
- **Signing in with an API key, on phones and computers** (`LoginContent.ApiKeySignIn`, `LoginViewModel.loginWithApiKey`,
  `ServerSession.clearApiKey`; tests `LoginViewModelTest`, `ServerSessionsTest`, `ApiKeySignInLiveTest` against a real
  Komga, on the device `api-key-sign-in`). The sign-in page has two tabs, Password and API key (the user): the key alone is
  enough, Komga says whose it is, and "Keep me signed in" then says that the key is what is kept. A key Komga refuses is said so in plain words and isn't kept; a pasted key loses
  its spaces. Signed in with a key, the app sends only the key: Komga also gives a key's sign-in a session cookie and goes
  on answering to it after the key is deleted, so deleting a key in Komga now signs the device out at once, and the form
  then asks for a key again. A password sign-in drops a key kept from before. Upstream had the key only in Komf's browser
  page.
- **The sign-in button says "Signing in…" while there is no answer** (`LoginViewModel.isSigningIn`). With a server that
  doesn't answer, nothing showed for a quarter of a minute. The page of a book that can't be opened also moves up for
  the keyboard, which lay over the password field.
- **The waiting bud is the launcher icon's after every kind of start** (`SplashIconCapture`). It takes over the icon
  Android shows while the app starts. Where Android shows none, as when the app starts itself again after a fault, the app
  drew a bud of its own with a longer stem; now it draws its launcher icon there the same way, each build its own. The
  transparent edge of a round icon no longer makes the bud paler.
- **Nothing like a password is kept unless you agree to it, and what is kept is encrypted** (`AgreeRow`, `ServerSession.keep`,
  `ArchivePasswords`, `SealedSecrets`, `KeystoreBox`; tests `ServerSessionsTest`, `ArchivePasswordsTest`,
  `SealedSecretsTest`, `LoginViewModelTest`, on the device `kept-sign-in`, `forget-passwords`). The sign-in page has a box
  "Keep me signed in on this device" and the page of a protected book "Remember this password"; neither is ticked in
  advance. Without the first you are signed out when the app is closed, and the next start says why it asks again; without
  the second the password is used until then, and the books it opened ask for it again at the next start. Both were kept without asking. The passwords of books remembered that way
  are forgotten once; sign-ins stay. On Android all of it, the ComicVine key too, was readable text in the app's own
  storage. It is encrypted now with a key in the Android Keystore, what was there before as well. When that key is lost
  the app asks again, and what can't be encrypted isn't written down. The privacy policy says all this.
- **Android 17 asks before an app may reach your home network, and the app deals with every answer** (`HomeNetwork.kt`;
  tests `HomeNetworkTest`, `LoginViewModelTest`, on the device `home-network`). It explains why, with "Not now" beside
  "Continue" (there was only "Confirm"), and asks only for a server that is on the home network by its address, or that
  couldn't be reached. Refused, it said that the server didn't answer; now it says that Android is in the way, with a
  button to Android's settings. The start-up page asked again after every try, in a dialog without a way out that lay
  over "Read my downloads"; there it is now one of the buttons.
- **The app keeps up with files that change** (`LocalFolderWatch`, `LocalLibraryScanner`, `MovedBooks`,
  `OpenBookWatch`, `MissingDownloads`, `MissedChanges`, `LocalFirstBookApi`; tests `LocalFolderWatchTest`,
  `MovedBooksTest`, `OpenBookWatchTest`, `ReplacedFileTest`, `ReplacedBookPagesTest`, `MissingDownloadsTest`,
  `MissedChangesTest`). Nothing on the device is ever deleted, moved or renamed for any of it.
  - Local libraries are checked by themselves: when the app comes back to the front and once a minute while it is on
    screen. Only the folders are listed; a book is read when its file is new or changed. Before, changes showed only
    after a restart or a scan asked for by hand.
  - A book renamed or moved inside a library stays the same book, with its reading place, details and cover. It was
    taken for a deleted one and a new one.
  - A folder that can't be found (a library's, or the downloads', on a card taken out for instance) shows on the bud
    like a server that can't be reached: noticed, then confirmed, and gone once the folder is back.
  - So do downloaded books whose files were deleted or moved. The bud's card lists them, to download again or take off
    the list, which deletes nothing. A file that couldn't be read is tried again after five minutes; the book was
    streamed for the rest of the session, even when it had been downloaded again.
  - A book whose file is replaced while it is being read goes on with the new file's pages, on the same page or the
    last one if it's shorter, and says so once. Pages kept for the old file are no longer shown for the new one. A book
    whose file is gone says so once (it did at every page turned), and its failed pages load again when it's back.
  - Changes made on Komga while the app was in the background or had no connection show when it comes back. Komga
    doesn't repeat its live events, so lists kept what they had until something else reloaded them. The app asks for
    the newest change of three lists and looks further only when there is one.
  - In Continuous mode a replaced file isn't taken for scrolling: ending up on a shorter book's last page marked it
    as read, and the next book showing below that page opened by itself (`ContinuousReaderState.isSettling`).
  - Continuous mode saves every page read. On a wide screen the first page or two after opening a book weren't: pages
    have a guessed, smaller size at first, so several fit on screen and counted as reached (Komelia's; `PageReached`,
    test `PageReachedTest`).
  - Leaving Continuous mode could end the app: its pages were freed twice, by two threads at the same time
    (`TilingReaderImage.close`; test in `ReaderImageCloseTest`).
  - Continuous mode keeps the spot on the page when the device is turned or the window changes size (Komelia's;
    `PlaceOnPage`, test `PlaceOnPageTest`).
  - A book replaced by a shorter one said "Page 5 of 3 · 167%". The page shown is never past the last one.
  - Short messages stay long enough to read them: two sentences were gone after 3 seconds, as two words were
    (`timeToRead`; test `TimeToReadTest`). Each is also written to the log.
  - Signing in to an address where there is no Komga says so; it spoke of an unexpected response.
- **The short messages at the bottom are the app's own** (`AppNotices.kt`; it was the library `compose-sonner`). The
  library's window covered the whole screen, unseen: as long as a message was up, a screen reader found nothing of the
  page behind it, and said only the message. The window is as large as the messages now, and they are read out when
  they come. They stay above the bar with Browse, Home and Settings. Up to three are shown at once; more wait.
- **The app no longer ends when a page is drawn while its picture is released** (seen on Android 8 as the device was
  turned). One thread released the pictures of a page that got another size while another drew them; now neither can
  happen in the middle of the other. The same on desktop.
- **CBR (RAR) comics** (new module `komelia-infra/rar`). `RarHeaders` lists what is in a RAR 1.5 to 7 file without
  unpacking any of it, also in a solid one, and says which can't be unpacked: protected with a password, or one part of
  several. `RarUnpacker` unpacks RAR 5 to 7 with libarchive (BSD), built with that reader only, and RAR 1.5 to 4 with
  unarr (LGPL), which also knows solid ones and the packing from before RAR 2.9 (2001). Both are in one library of about
  170 KB and read through the app's own file access. Tests with their sample files, and thousands of damaged ones.
  `unlockRar` opens one that is protected with a password, also with hidden names: it shows the file to both as it would
  be without, decrypting as it is read (AES from Java itself).
  CBR books are now read like CBZ: in local libraries (pages, cover, ComicInfo.xml) and downloaded from Komga, which was
  refused before (`LocalArchiveReader`, `DivinaArchiveExtractor` in place of the two `DivinaZipExtractor`). What is in
  the file counts, not its name: many a CBR is a ZIP. `RarBook` reads one page without what comes before it. A solid one
  must be unpacked from its beginning: that is done once, into the app's cache, with each page there as it comes
  (`SolidRars`: the last three books, at most 500 MB; made again when the system cleared them, and read without the
  cache when there is no room). One that can't be read says why: a password, or one part of several.
- **A book that can't be read says why, on a page of its own** (`UnreadableBookScreen`; test `UnreadableNeighbourTest`).
  Opening one ended the app ("Unsupported book format"). The page says in plain words what is the matter (a password, one
  part of several, no pictures, a file Komga couldn't open or doesn't know), with the technical side under "Details",
  and opens the book once it can be read. Such a book no longer keeps the ones before and after it from opening: going on
  to it from the reader leads to that page, and in Continuous mode a card in its place has a button for it.
- **A CBR protected with a password asks for it** on that page, and opens (`ProtectedRars`, `LocalLibraries.unlock`; test
  `ProtectedBooksTest`). The password is kept with the app's other secrets (`ArchivePasswords`, the last 50) and tried on
  other protected comics of the local libraries too, also on those found before. The pages of a protected solid one
  are only in the cache encrypted, with a key that is gone when the app ends; its cover is kept like any other.
- **CBZ, PDF and EPUB of every kind open, or say why not.** One ZIP reader for Android and desktop (`ZipBook`, in
  `komelia-infra/rar`; it replaces both `ZipExtractor`s): stored, deflated, Deflate64 and bzip2 pages, Zip64, names in
  an old encoding (two chapters with Japanese names used to show the same pages), and pages protected with a password,
  the old way or with AES (`ZipLocks`). Before, a protected CBZ was listed as readable and no page of it opened, and one
  packed with Zstandard could end the app. One packed in another way, or really a 7z or TAR, says so.
  A protected PDF asks for its password too (on Android that needs Android 15; before, it says so), and a PDF that was
  replaced by another file is read anew. On Android 8 one bad PDF made every later one fail until the app was closed (a
  fault of Android 8): there each is tried in a process of its own first (`PdfCheck`). An EPUB with copy protection (DRM)
  says that only its shop's app can open it; one whose chapters are noise without the file saying so (`LocalEpubMap`) is
  no longer shown as a book. The passwords that are remembered can be forgotten in Settings › Accounts & libraries
  (`BookPasswordsRow`); the books that need one ask for it again then.
  Tests: `ZipBookTest` (also with each byte of a file wrong in turn), `PdfBoxExtractorTest`, `LocalEpubMapTest`,
  `ProtectedBooksTest`.
- **The app gets over faults that no code caught** (`GlobalExceptionHandler`, `CrashActivity`, `Recovery`,
  `ErrorView`). Any of them ended the app and showed a page of technical text. One in the background is now noted and the
  app goes on, saying so. When the screen itself fails the app starts again by itself on the page that was open; failing
  again within two minutes, on Home; and only then it shows a page, which says in plain words what happened, with the
  technical text under "Details". Settings › Advanced › Problems (`FaultLog`, `FaultsScreen`) lists the last 20 of them
  with the time, the app's version and a button to copy one; they stay on the device, nothing is sent. Two threads
  don't write the list at once (`lockedOn`, a lock on desktop and Android; the web build, with one thread, has none).
  Tests: `RecoveryTest`, `FaultLogTest`, and on devices `crash-page`.
- **"Open with": comics, PDFs and EPUBs of other apps open in Komalilly** (Android: `OpenFileActivity`, `IncomingFiles`,
  `OpenedFiles`, `OpenFileScreen`). Files, a browser or a mail app can have a CBZ, CBR, PDF or EPUB opened here, with no
  server, sign-in or library needed, and also when the app isn't running. Back returns to the other app. The place in it
  is remembered: what is in a file tells it apart (`IncomingFile.fingerprint`), so it may be moved or renamed. Nothing of
  it is in the app's lists, on Home or in a library, as those files are kept in a database of their own
  (`opened-files.sqlite`), made when the first one is opened. The file is only ever read, and read where it is; one that
  the other app can only pass on from beginning to end is copied to the app's cache while it is read. What kind it is
  its content tells (`incomingKind`), whatever the other app calls it. A password is asked for as in the libraries, and a
  file that is gone, may not be read, doesn't fit or is no book says so. Tests: `OpenedFilesTest`, `IncomingKindTest`,
  and on devices `open-with` and `sent-files`.
- **A book on the device opens without its server also while deleted books are hidden** (`RoutingBookApi.getDeletedBooks`;
  test `LocalRoutingTest`). Opening one of a local library asked the server which of the series' books are deleted, and
  failed when it didn't answer.
- **The two EPUB readers keep to what one expects** (`TtsuReaderState`, `readerForBook`, both readers' pages): the ッツ
  reader keeps the place when a book is left within seconds of moving in it (it was saved after 3 seconds of rest only,
  and the first jump to a chapter not at all), records nothing for a book read incognito, and closes its table of
  contents when a chapter is chosen. Books whose pages have a fixed layout open in the Komga reader where the device can
  run it: the ッツ one left only their words. With a WebView too old for the Komga reader, the ッツ one is offered. The
  buttons of the Komga reader, and the arrow beside "Read", have names for screen readers. Tests: `EpubBrowserCheckTest`,
  and on devices `epub-readers` and `epub-books`.
- **A server that doesn't answer keeps its libraries in the library menu** (`RoutingLibraryApi`, `knownLibraries`): when the
  app started without it and a local library was looked through, only the local ones stayed in the list, and the downloads
  of the server couldn't be reached from there. A list that can't be read again no longer ends the app either.
- **The card of a local library has room for its text on a narrow screen** (`CardHead`): on a phone held sideways its tag
  left a few letters a line.
- **A folder picked for the downloads is taken also when Settings is left at once** (`OfflineDownloadsState`): the change
  ended with the page, and nothing said so. Changed again during a move, the books go on to the last one
  (`DownloadsMover`); that second move was left out.
- **The ring of a download goes away when the book is there** (`BookItemCard`): it could stay at 100 % when the list was
  loaded again in the moment the download ended.
- **The reader's Back and settings buttons have names** for screen readers (`BottomSheetSettingsOverlay`).
- **A screen driver for testing on devices** (`Tools/komalilly-screen-driver`, new). Short YAML files say what to do and what
  to check; a Python program does it over `adb` on any number of devices or emulators at once and writes all results
  in one form. It finds things by their words, not by position, so one test runs on phones and tablets.
  `watch-out.py` shows a run live, all on one screen with keys like `top`. What doesn't pass goes on a to-do list that
  the tool ticks off itself, also in a run that is going on: a fix is told to it, and the devices do the test again. It
  knows how long each step mostly takes, looks into one that is late, and starts worn-out emulators again. It knows no app:
  what is about Komalilly is in `projects/komalilly`, and other apps can have a project of their own.
  Each computer says in its own `devices.yaml` (not in the repository) which devices it has, what is there to test with and
  what must never run where; `run.py --setup` makes the file and says what is missing. A test says what it needs, and a
  device that doesn't have that leaves it out. A project can put a `devices.yaml` of its own on top; `--exclude-devices`
  leaves a device out of one run.
  Android's "… isn't responding" window is seen to, and an emulator that jammed is started again before anything else is
  tried on it. A run says which of its devices weren't connected. `--report-html` and `--report-json` write a report.
  `watch-out.py` is a live view of the run: tests and devices that are added or taken out show up in it, and every box,
  also the to-do list, goes with the chosen device. Lists say what to run after which change (`quick`, `pages`,
  `browsing`, `reader`, `downloads`, `servers`, `everything`).
  `--pause` lets each device end the test it is in and then rest; `--resume` goes on with the rest, also when the run was
  ended meanwhile.
  Tests started while a run is going on join it, with devices of their own if need be, and can be taken out again. New
  kinds of steps are plugged in as modules (`modules`); one that is broken only costs the tests that use it. A test can take away and give
  back a memory card, the line to the server (cut, slow or silent) and Wi-Fi.
- **The keyboard no longer covers the field that is typed in** (`LoginContent`, `TabDialog`). On a small screen the
  password field of the sign-in page stayed behind the keyboard, and so could a field in the edit dialogs. They are now
  scrolled up above it.
- **A download that is broken off isn't called failed** (`DownloadWorker`, `DownloadsTracker`, `DownloadsScreen`,
  `PlainErrors`). When the connection breaks, the book stays under "Downloading and waiting" in Downloads, with
  "Interrupted · tries again by itself"; only one that isn't tried any more is listed as failed. Notices, dialogs and the
  download log say "Can't reach the server" without speaking of a page. The buttons to cancel a download and to try it
  again have names for screen readers. A refused sign-in says that the username or password isn't right
  instead of "Invalid credentials".
- **Reading an older downloaded copy no longer confuses the server** (`placeForServer`, `LocalFirstBookApi`,
  `SyncReadProgressAction`; tests in `ReadProgressSyncTest`). With a shorter file on the server, the copy's page 3 of 8
  marked a book of 3 pages as read, and pages after it were refused; progress made offline was refused too, and kept the
  sync from ever being done. The place now goes as far as the server's file does, and the book is read once the copy was
  read to its end.
- **A download can't be lost while it is being saved** (`BookDownloadService`, `BookKomgaImportAction`,
  `SeriesDeleteAction`, `BookDeleteAction`, `LibraryDeleteAction`; tests in `SeveralServersTroubleTest`). Signing out, a
  sync or switching the list of Komga's books off removes series with nothing downloaded. Just as a series' first
  download was being saved, that took the series away, and the finished file was deleted. Now the book is saved together
  with its series, and what removes a series looks for downloads in the same step.
- **The log names what keeps the offline database busy** (`KomeliaDatabase`). One connection writes to it; one held for
  more than 10 seconds is logged with the code that took it.
- **The bud's ring ripples once a problem is confirmed** (`StatusBud`, `MissedAnswers`, `ServerConnection`,
  `ServerConnections.unsureServers`, `ServerMarks`; tests `StatusBudTimingTest`, `ServerMarksTest`,
  `MissedAnswersTest`). The rule: a problem noticed makes the bud breathe; one confirmed also gives the outline the
  server's colour and sends soft ripples out from it, whatever the problem is (can't reach, sign in, slow). All well
  and offline mode stand still. Colour alone was easy to miss when a server's colour is close to the app's green.
  Found by bringing about every status on an emulator and checking the button and its card:
  - During the short miss the ring waits out, the card said all is well; it says the server is being asked again.
  - Try again on a server still down closed the card and nothing else happened. The bud breathes while it asks, and
    after 4 s the message says again that it can't be reached.
  - A server in the background counted as down after one missed answer, and coloured the ring at once. Its first miss
    now counts as undecided too, until it still doesn't answer 15 s later.
  - A server in the background that was down was asked less and less often, up to every 5 minutes, so the bud went on
    saying it can't be reached long after it was back. It's asked at least once a minute.
- **A folder in Documents is recognised however it was picked** (`plainDocumentId`, `LocalFolderGuard.isProtected`,
  `DownloadsMover`; tests `DocumentIdsTest`, `LocalFolderGuardTest`, `DownloadsMoverTest`). Android (8 and 9 for
  certain) has two addresses for it, "home:Comics" and "primary:Documents/Comics", and they were taken for two places.
  So a library around another one wasn't refused, the path was shown as on an SD card, and the check before deleting a
  file compared addresses rather than places. Moving the downloads to the folder they were in under its other address
  would have written each book over itself and then removed it as the old copy.
- **Pages from Komga come much faster, PDF books' most of all** (`PdfPages`, `AndroidPdfPageDrawer`,
  `PagedReaderState`, `ContinuousReaderState`, `ReaderState`; tests `PdfPagesTest`, `PageTurnLoadTest`).
  - Android: a PDF book's page is asked of Komga as it is and drawn on the device. Komga took about 1.6 s to draw one
    on a home server, and needed a lot of memory for it; handing it over takes 0.1 to 0.3 s, drawing it on the TCL
    tablet about 0.4 s. A page that can't be drawn on the device is asked for again as a picture, and so are that
    book's other pages until the app is started again.
  - The page on screen is drawn first, then the ones ahead, one at a time. They were all drawn at once, so on opening a
    book its page took more than twice as long (1.5 s instead of 0.7 s).
  - Streaming fetches 4 pages ahead and draws 2 of them (on mobile data 2, as before).
  - Opening a book looks up the book, its pages, its neighbours and its series at once, not one after the other.
  - On the TCL tablet: the last of eight quick turns is on screen after 0.7 s instead of 4.4 s.
- **Covers load much faster, and opening Browse no longer freezes** (`CoverDecoding`, `CoilAwareDecoder`, test
  `CoverDecodingTest`). Every cover on the screen used to be decoded at once by vips, which kept all of the app's
  background threads busy; the screen waits for those same threads to load its texts and icons, so opening Browse often
  froze for most of a second. Covers now take turns, at most half the cores and never more than four at once. On
  Android they're decoded by Android's own decoder (`ImageDecoder`, on Android 8 `BitmapFactory`), about ten times as
  fast for a cover as vips; a picture it can't read is still decoded by vips. A cover of another shape than its card is cut evenly on both sides instead of
  where vips found the most detail. On the TCL tablet, a screen of 25 covers is there 0.8 s after the tap instead of
  1.9 s.
- **Home's Customize keeps its width under a short library name** (`BudTitleRow`, `SortFilterButton`, test
  `BudTitleRowTest`). It took the exact width of the library button and the bud above it, so with a short name
  ("Iris") the word broke in two ("Customi / ze") and the button grew to two lines. It's now never narrower than its
  text, and these buttons' text always stays on one line.
- **The bud is always on the top bar, in a round button** (`StatusBud`, test `StatusBudTimingTest`). It looks like
  the app's other round buttons (Download, Find details). The server marks moved into its card; the button itself says
  something is wrong with its ring: thicker and in the server's colour (one part per server, up to three), with a faint
  wash of that colour inside. A new issue sends one soft ping out from the button
  (when it breathes and ripples: see above). Tapped with nothing wrong, its card says "Networking is fine"; in offline
  mode "Offline · showing your downloads" with Go online; with only local libraries "Local libraries only · no
  network needed". The bud is drawn optically centred in its circle.
- **A slow server shows on the bud** (`SlowAnswers`, `ServerHeartbeat`, `ServerConnection`, `ServerMarks`). A server
  whose checks take 3 s or more twice in a row counts as slow until one comes back within 1.5 s; one that doesn't
  answer is down, not slow. On the button that's only its colour on the ring, breathing (no icon and no ping, the
  user's rule: the button shows colour and breathing; icons are for the card). Tapped, the card has its hourglass mark
  and "Poppy is answering slowly · Pages and covers may take longer to come", with Check again. Every signed-in server
  is measured: the one shown by its heartbeat, the others by their once-a-minute checks.
- **A short miss only makes the bud breathe** (`StatusBud.lastedTrouble`). A server being asked again colours the ring
  only after 15 s; until then just the bud breathes, so a phone just unlocked, whose network takes a few seconds to
  come back, doesn't look like something is really wrong (the user). Down, sign in and slow show at once: they have
  waited already. Tests: `StatusBudTimingTest`.
- **Find details: an entry with exactly as many issues as your books ranks higher** (`MatchScorer`). Among entries of
  the same name, the fuller run still wins otherwise. Test: `CountRankingTest` (made-up names); the recorded real
  searches rank as before.
- **Streamed books load 2 pages ahead** (`ReaderState.preloadAhead`), not 1, so a quick second tap finds its page
  there; downloaded books still load 4. The setting's description says so.
- **Find details: a library run can save covers too** (`FindDetailsRunViewModel`, `FindDetailsRun`). "Their covers
  too" when starting a run (off by default); Undo puts the old covers back, as for one series. A cover the site can't
  give is left out and said after the save; the rest of that series is still saved. A run kept from before has none.
- **The reader's zoom can't fail before the screen has a size** (`ScreenScaleState`). A page that finished loading
  before the screen was measured, or a page of no size, made the zoom sums 0 / 0, and the error they caused would have
  ended the app; the limits now wait for a real size. Found by the page-turn test, which runs the reader without a
  screen.
- **Turning a page no longer starts the downloads over** (`PagedReaderState`, `PanelsReaderState`). Reading a book
  streamed from a server, every page turn stopped every page still downloading, the page turned to among them, which
  then started again from nothing: each tap made while a page was loading reset the wait, so a couple of quick taps on
  a slow server meant waiting for whole pages again and again. A turn now ends only the work of showing the old page;
  downloads still wanted carry on, and only those of pages outside the new range (a jump with the slider) are
  stopped. The pages ahead are also asked for before the one behind, since only two are asked of a server at a time.
  Measured on the phone emulator: before, pages 7 to 9 were asked for two or three times each during five quick
  turns and none arrived; after, each page is asked for once. Test: `PageTurnLoadTest`.
- **Settings is a tab like Home and Browse on phones and tablets** (`MainScreen`, `MobileSettingsScreen`,
  `screensAfterSignIn`, `Navigator.topmost`; test `ScreensAfterSignInTest`). The bottom bar's Settings used to open over
  the whole app, with a back arrow as the only way out, a smaller title and a line under it. It now opens inside the
  app with the bottom bar still there, Home's title and margin, no arrow and no line; its pages open on top with their
  own back arrow, as a series does over Home. Opened from elsewhere (a notice that opens one section), it is still a
  page over the app with its arrow. A sign-in that goes back to Accounts & libraries lands in the tab. The pages that
  open the sign-in screen or a book from Settings now find the app's outer screen however deep they are (one step up
  was no longer it in a tablet's two panes, which would have nested the app inside itself). Appearance and the other
  pages are unchanged.
- **Appearance: the pinned preview sits on a band, and the rows line up** (`AppearanceSettingsContent`). On a phone
  the preview, pinned and drawn smaller, floated in the middle of the page with the settings passing under it cut off
  on both sides ("Reader", "Text siz…"); it now sits on a band of the page's colour across the whole width, with a
  line under it, so the settings slide under one edge. The badge list used 8 dp edges where every other row uses
  14 dp, so its Solid / See-through / Off buttons stuck out past the edge the other controls end on, and its hint was
  indented 16 dp; both are on the 14 dp line now, with the badge's slot narrower (36 dp) so "Right, 2nd from the top"
  stays on one line. Wrapped chip rows ("System" under the typefaces, "Extra round" under the corners) lost the extra
  6 dp between rows that made them look like separate settings. (13 Dec) On a tablet held upright that band was also
  drawn over the list of sections beside the page and cut off the right end of its cards; a settings page is now
  clipped to its own area (`SettingsScreenContainer`).
- **Home's and Browse's titles are a size up on wide screens** (`HomeContent`, `LibraryScreen`): where the header
  is one row (840 dp and wider: a tablet on its side, a desktop window), the title is 28 sp instead of 24, so it holds
  its own across the width. The row keeps its height, so the bud stays in its place; phones are unchanged.
- **The bud is at the right end of every title row, in the same place on every screen** (`BudTitleRow`, tests
  `BudTitleRowTest`): Home, Browse, search, Settings and its pages, series, book, one-shot, collection and read list
  pages, after the library pill or the ⋮ menu, the page's margin from the edge and at the same height (every title
  row has the same 6 dp above it). Its outline is as heavy as the library pill's (1.5 dp), and the bud in it is drawn
  heavier (`komalilly_mark_bold`, 24 dp), so its breathing is plain to see. On a phone, Home's Customize ends right
  under it, and is as wide as the pill and the bud together when the chips still fit beside that. A title too long
  for its row stops with "…". With nothing wrong, the card says all is well in one of a few ways, picked each time it
  opens, and not only about the network, so it can later say more than the servers' state.
- **Appearance's sample badges are pictures, not buttons** (`QuickReadBadgeSample`): the sample read badge, in the
  badge list (also when set to Off) and on the preview covers, could be tapped and rippled. On real covers a badge set
  to Off isn't drawn at all, so it can't be tapped. The preview's sample covers have a card of their own, so a book
  without a cover no longer leaves the badges floating above their labels.
- **A field you change in an edit dialog is locked** (`LockableFields`, `LockableDateField`, links, alternative
  titles), as on Komga's web page, so the next Refresh metadata keeps your edit; it was locked only by its icon.
- **Pulling down in Browse rescans the local libraries shown** (all of them on All libraries; `LibraryViewModel`,
  `ViewModelFactory.rescanLocal`), so folders added on the device appear without going to Accounts & libraries.
- **Accounts on this device marks the account of the server on screen "Shown now"**; "Signed in now" read as if
  the other servers' accounts weren't signed in.
- **Pictures in an EPUB open unblurred in the ッツ reader** (`TtsuReaderSettings.hideSpoilerImage`, now off). ttu,
  made for Japanese readers, blurred every picture after the contents under the Japanese word for "spoiler" until
  tapped: a picture book or a fixed-layout EPUB was all blur (seen on the TCL). The blur is still in the reader's
  settings (Blur image), and its label is now "Spoiler".
- **The Komga EPUB reader no longer shows "Page of" in a fixed-layout book** (`EpubReader.vue`): such a book has no
  pages inside a chapter, so only the chapter is named there now.
- **"1 / 3 books"** on a series' Books tab (`BooksContent`): with a total shown, from Komga or a Mylar series.json,
  the word goes by the total; it said "1 / 3 book".
- **Going offline by itself as it starts is said in the bud's words** (`LoginViewModel`, `ServerHeartbeat`,
  `StatusMessage`). The old notice ("Server unreachable, working offline", with an ✕) is now the bud's message: the
  server's coloured mark and "Can't reach Heather · showing your downloads", gone by itself after a few seconds;
  no Details, as the Offline bar below has Go online.
- **A slow server is waited for in combined collections and read lists** (`RoutingListsApi`). Each server had 8 s;
  at a 1.5 s round trip a big library's answer took longer and the server was left out without a word. Servers
  that are down are left out before asking, so now one that answers gets as long as a connection waits (30 s).
- **A server signed out of is never connected to again by work already under way** (`ServerConnections`; test
  `aServerReadAsSignedInJustBeforeTheSignOutIsNotConnectedToAgain`). A download or list that had looked up its
  book's server just before the sign-out still read it as signed in, and quietly opened a new connection to it,
  which nothing closed: the signed-out server went on being asked, and its library copied, until the app was closed.
  Whether a server is signed in is now checked at the moment a connection is made, and again once it is added.
  Found by CI (run 232).
- **Signing out at the very moment a download begins, or while the server's list is being copied, leaves nothing behind**
  (`BookDownloadService`, `ServerConnections`, `ServerConnection`; test `signingOutJustAsADownloadBeginsLeavesOnlyItsOwnBook`).
  The download looked up the sign-in a moment after it got its server's connection; signed out in between, it took the
  server for one never signed in to, and the series' other books stayed listed until the next start. A download that
  fails halfway now tidies up as well, and a connection that is ended has the forgetting run once more when its last
  write is through. Found by CI run 242; signing out at 120 different moments brought it about once, at 200 no more.
- **Signing out of a server while one of its books downloads leaves only its downloads** (`BookDownloadService`,
  `SavedServers.forgetIfSignedOutSince`; test `aDownloadFinishingAfterTheLogOutLeavesOnlyItsOwnBook`). A download
  that finished after the sign-out wrote its series' other books back as "not downloaded", after the sign-out had
  forgotten them; a download that began signed in and ends signed out now has the forgetting run again. Found by CI
  (run 227). A Windows-only test race (reading a progress file while it is being replaced) is fixed too.
- **The release build's log names the right part of the app** (85 loggers in 84 files). Each logger took its name
  from the class of an empty lambda (`KotlinLogging.logger {}`); the shrunk build merges those lambdas, so many
  log lines named one wrong file. Each logger now has its name written out, the same one the debug build showed
  (package and file).
- **Typing an address with http:// in one go keeps every character** (`TextFields`: both address fields).
  The field took the typed scheme off its text at once, and its value came back from the screen a frame late, so
  the text was rewritten under the keyboard and keys on their way were lost ("http://192..." gave "12...").
  The field now keeps its own text: a scheme typed or pasted at the start stays in it (the scheme button hides
  meanwhile) and moves into the button when the field is left; the scheme typed is the one used; only a scheme at
  the start is taken off, not one later in the address.
- **Colour correction stays above the navigation bar** (`ColorCorrectionScreen`). On Android 8 and 12, with the
  three-button bar, the bottom of the curve and its end point were under the buttons and could not be dragged.
- **Accounts & libraries fits a phone on its side** (`SettingsScreenContainer`). The Add button and its note,
  pinned under the page, took most of the height left by the header, so on a phone in landscape almost none of the
  servers and libraries showed. On a short window they now come at the end of the page and scroll with it.
- **Selecting books never offers to delete a local library's** (`BookBulkActions`, `SeriesBulkActions`,
  `OneshotActionsMenu`, `TaskHandler`; tested in `LocalLibrariesTest`). Selecting a local library's books or series
  (a long press) offered Delete downloaded, and offline so did a local one-shot's menu: the files were safe (deleting
  files already refused anything in a local library), but the books, their reading progress in the app and their
  series left Komalilly until the next scan. Now only real downloads are offered and deleted; a selection mixing both
  deletes the downloads and its confirmation says how many local ones stay. Deleting a book, series or library as a
  download is also refused by the task itself when it is in a local library.
- **A local library's books say why they can't be deleted** (`LocalFilesInfoButton`, `BookScreenContent`,
  `SeriesDownloadControls`). Where a download's delete button is, a local library's book and series pages have an
  (i): Komalilly never deletes your files, so to take a book or series out you delete or move it with a file manager
  (the next rescan shows it as gone), and a whole library can be switched off or removed in Accounts & libraries with
  its files left where they are.
- **Folders say what they are, in their own .komalilly folder** (`FolderMarkers`, `LocalSidecars`,
  `DownloadSidecars`, `LocalLibraries`, `ServerRemoval`, `KeptLibraries`, `BookDeleteFilesAction`,
  `AddLocalLibraryFlow`, `AccountsLibrariesScreen`, `LocalLibraryGroupCards`; tested in `FolderMarkersTest`,
  `ServerRemovalTest`, `KeptLibrariesTest`, `LocalLibrariesTest`). The download folder gets `downloads.json`, each
  server's folder `server.json` (its address, name, colour, and whether it was kept after removal) and each library's
  folder `library.json` (its name and the server it came from); they are written again when a folder is downloaded
  into after being emptied. A local library you add gets `library.json` with the name and colour you give it, a
  folder of libraries `folder.json`. Picking one of these folders to add fills in its name and colour: a server's
  folder becomes a folder of libraries, a library's or a series' folder a single library, and the download folder
  offers its servers. Remove > Keep now makes the kept folder a folder of libraries in the server's name and colour,
  as picking it would. The add sheet tells you, for a folder new to the app only, that Komalilly never changes,
  moves or deletes your books or folders, and what it keeps in the hidden .komalilly folders (and the Mylar
  `series.json` it writes beside the books of a series you edit, which Komga and Mylar read). Deleting the last
  download removes these files too, and only these: a folder holding anything else stays. Signing out of the last
  server no longer loops back to the first screen: its card offers Remove, with no stand-in card left after.
- **The tests run in about half the time** (`build.gradle.kts`, `logback-test.xml` in the database tests). Each
  module's test classes run side by side in up to eight JVMs (half the processors) (`-Pkomalilly.testForks=N` to change it; 1 runs them one
  after another as before); every test already makes its own folders and fake servers. The database tests no longer
  print every SQL statement (information, warnings and errors still show). Locally 210 s became 86 s. The longest test class (`SeveralServersTest`, 42 s) is split into four that share `SeveralServersFixture`, and the fake Komga ends a live-event stream of a server it switched off (one that opened just then waited for good, and the test of a flaky network now and then counted two listeners).
- **Deleting a download never takes your own files or folders with it** (`BookDeleteFilesAction` (Android),
  `KeptLibraries`; tested in `KeptLibrariesTest`). With a download folder picked on Android, deleting a book then
  walked the whole download folder and treated every entry as a folder: a file "lists" as empty, so any loose file of
  yours in the download folder, or in a server's or library's folder in it, was deleted, and so was any empty folder
  of yours there (an upstream bug). Now only the deleted book's own series, library and server folders are looked at,
  never above the picked folder and never a "(kept)" folder, and a folder goes only when it is proven empty (a listing
  that fails no longer counts as empty, since a delete there takes a folder with everything in it). The app's own
  metadata files (`.komalilly`) are the only files it removes by itself. Moving a kept folder with the download
  location fills only a folder it has just made, and deletes the old one only after checking again that everything in
  it, your own files included, has a copy of the same size; otherwise both stay.
- **A local library added on a fresh install opens it, not a waiting screen** (`LoginScreen`). "Add a local
  library" on the first screen turns offline mode on, which makes the sign-in screen's view model again; only the
  first one was ever started, so the new one stayed on "Waiting for the server" for good ("No answer from  after
  50 seconds", no address). Each view model is started now, and the app opens on the libraries added. Found
  re-adding a moved download folder after reinstalling (it comes back with its server's name, its books and their
  reading progress).
- **Kept downloads move with the download location, which can't be in or around a local library**
  (`KeptLibraries`, `DownloadsMover`, `LocalFolderAccess.copyFile`/`deleteFolder`, `OfflineDownloadsState`,
  `OfflineDownloadsContent`; tested in `KeptLibrariesTest`). A removed server's downloads kept as local libraries
  ("<name> (kept)" folders) are still part of the downloads: changing the download location (with Move downloads on)
  moves them too, file by file and checked, under a free "(kept)" name, with the same books (reading progress and
  covers stay); only then is the old folder deleted, and when anything fails the copy goes and the library stays
  readable where it was. Folders you add are never moved. The download location can't be a local library, inside
  one, or hold one (downloads would be listed twice, or mix with it): picking such a folder changes nothing and says
  why under the buttons; if the libraries can't be read to check, it says that and changes nothing.
- **Books in the app's own storage are said to go with the app** (`LocalFolderAccess.goesWithTheApp`,
  `ServerRemoval`, `RemoveServerDialog`, `LocalLibraryCards`, `OfflineDownloadsContent.android`; tested in
  `RemoveServerDialogTest` and `LocalFolderAccessTest`). On Android the default download folder is the app's private
  storage, which uninstalling (or clearing its storage) deletes. Removing a signed-out server whose downloads are
  there, keeping them, says so, and that choosing a download folder of your own moves them there; a kept library
  still there says it on its card. Paths there read "App storage › …", the download location reads "This app's own
  storage: deleted with the app" or "Internal storage › Documents › …" (was "Internal" or "primary:Documents/…"),
  and "Reset to internal" is "Use app storage". Nothing is pressed on anyone: it is said where it matters.
- **Signing in and out stays on Accounts & libraries, and is called Sign in / Sign out everywhere** (`LoginScreen`,
  `SettingsNavigationViewModel`, `SettingsScreen`, strings; tested in `ScreensAfterSignInTest`). Signing out of the
  server shown, with another still signed in, used to land on Home; Sign in on a signed-out card and Add another
  Komga server (signed in, or Back) did too. All now come back to Accounts & libraries, with Settings under it. The
  app said both "Log in / Log out" and "Sign in / Signed out"; it now says Sign in and Sign out throughout.
- **A server logged out of stays listed, and can be removed** (`AccountsLibrariesScreen`, `RemoveServerDialog`,
  `AccountsLibrariesViewModel`, `ServerRemoval`, `LocalLibraries`, `LocalFolderAccess`; tested in `ServerRemovalTest`
  and `RemoveServerDialogTest`). Logging out of one of several servers used to take its card out of Accounts &
  libraries; it now stays, marked Signed out, with its name and colour, its downloads' libraries, a Sign in button
  (the form with its address filled in) and, where Sign out was, Remove. Remove asks what happens to the books
  downloaded from it: kept as local libraries (chosen first) or deleted. Kept, the server's download folder is renamed
  "<name> (kept)", so signing in there again later downloads into a folder of its own and nothing is listed twice, and
  each of its libraries' folders becomes a local library with the library's name, read in place. Nothing changes when
  its downloads aren't in one folder or the folder can't be renamed; if a library can't be added after that, the
  dialog says where the books are. What goes wrong is said in the dialog, which stays. Removing a local library made
  this way never gives up the app's access to the download folder it lies in.
- **Logging out of a server forgets all of it but its downloads, which stay readable** (`KomgaCopyDropAction`,
  `SavedServers`, `ServerConnections`, `OtherServerApis`, `OfflineOtherServers`, `OfflineTogether`, `ServerAccounts`,
  `ServerLibraries`; tested in `SignedOutServerTest` and `KomgaCopyTest`). With several servers, logging out of one
  left the device's copy of its whole list behind, hid its downloads until signing in again (the log-out message
  promises they stay), and counted its books and libraries as the shown server's: a series of it could be asked of the
  wrong server, and "every library" of the shown one reached its library ids. Now logging out forgets everything of
  that server except what was downloaded (a partly downloaded series keeps only its downloaded books), and the next
  sign-in copies its list afresh; if that is cut short, it is finished at the next start. Its downloads stay in Home
  and Browse, online and offline, with its name and colour, read from the device; nothing of it is asked of any server,
  and what needs it (downloading more of it) says to sign in to it again.
- **Home with nothing to show says so; edit dialogs' tabs fit a short screen** (`HomeShelves`, `TabDialog`). Signed in
  only to servers with no books, Home showed its buttons and nothing else; once it has loaded it now says there's
  nothing yet and that Customize picks the shelves (not while loading, so it never flashes up at start-up, and not
  when a shelf couldn't load, which says so itself). The tabbed edit dialogs (book, series, library…) on a short,
  wide screen such as a phone on its side drew their tabs over the title; the tabs now scroll instead.
- **Signing in to or out of a server refreshes Home and Browse** (`DataSourceKey`, `SavedServers`, `HomeScreen`;
  tested in `DataSourceGenerationsTest`). With several servers, signing out of one left Home showing its books as
  streaming and Browse its series until the app restarted, and signing in again left Browse at 0 series. Pages now
  load again when the set of servers signed in to changes, as they already did when the data source switched; Home
  is keyed on that too. Counting starts once the saved servers have been read, so start-up loads each page once.
- **Android lint on the library modules, its errors fixed** (`com.android.lint` on the 15 multiplatform library
  modules, where most of the code is; the app module had it already): 136 findings, 38 of them errors, all fixed.
  Thirty `derivedStateOf` made fresh on every redraw are plain values now (cards, menus, dialogs, text fields; most
  read plain parameters, so a remembered one would have kept stale values). Home and the sign-in page follow offline
  mode and the server address instead of reading them once, so their view model is always made again when either
  changes; the library-group chip on Collections and Read lists goes as soon as it is cleared. The app declares
  ACCESS_NETWORK_STATE itself (Wi-Fi only asks whether the network is metered; it came only from WorkManager), and
  that check logs and carries on if the permission is ever missing. The warnings and hints too: 50 number states are
  `mutableIntStateOf` and kin (no boxing), the tab indicator moves in the drawing phase, two Android KTX helpers;
  four false positives are marked with why. Compose's conventions for published libraries (where `modifier` sits,
  Modifier helpers as extensions) are switched off in `komelia-ui/lint.xml`, with why. `./gradlew libraryLint` runs
  it on all 15 modules and stops on an error; CI runs it after detekt.
- **The bud says how the servers are doing, in place of the bars at the bottom** (`StatusBud`, `ServerMarks`,
  `MainScreen`, `MainScreenViewModel`, `HomeContent`; tested in `ServerMarksTest`): on phones the amber "Server not
  responding · retrying" bar, the red "Can't reach the server" bar and the amber bar naming servers that don't answer
  are gone. Beside the lily bud on the top bar there is now a small mark for each server with something going on, in
  that server's colour, its icon saying what: asking again (sync), wants a sign-in (key), can't be reached (cloud with
  a slash; drawn from Material Symbols Rounded, filled, each on a thin dark edge of its own shape, `MarkIcons.kt`); up
  to three stacked, a fourth and more as "+N". Beside a title the marks follow the bud; beside the ⋮ menu they come
  before it. The bud opens out and folds away (widening and fading) rather than popping in, so whatever sits beside it
  slides over; it folds away only after 1.5 s with nothing going on, so a server's state being worked out again for an
  instant doesn't make it fold and open straight back up. On a page just put up it starts folded and opens out once
  the page has settled (0.35 s), rather than already being there as the page fades in (these timings are held by
  `StatusBudTimingTest`). While it has marks, the bud and its marks
  sit on a soft pill tinted with the first server's colour, so they catch the eye without shouting (none for a refresh
  alone). A mark still being worked out breathes brighter than it rests (a lighter copy of its colour swells over it),
  never dimmer; decided marks stay still. The bud breathes while anything is under way and stands
  still once all that's left is decided. Tapping the bud opens a card naming each server with what can be done (Try
  now, Sign in, Try again, Go offline…); tapping it again closes it. When a server is decided unreachable a message
  rises above the navigation with its coloured mark and Details (opens the card), and goes by itself after five
  seconds; several at once share one message. The "Offline · Go online" bar stays. The bud sits beside the title
  on the top-level screens (Home, Browse, Settings) and just before the ⋮ menu on the pages under them (series, book,
  one-shot, collection, read list, a Settings page, at the end of Search's box); with nothing to say it isn't there
  and takes no room. On the desktop it is the top bar's, at its right end, in place of the "Reconnecting…" chip and
  the red "Waiting for the server" button (`AppBar`), and the message rises at the bottom of the window. Settings,
  which on phones opens over the main screen, gets the same bud and message through the app's root
  (`RootBudStatus`, `MainView`); a message already shown isn't shown again on the way in.
- **A library on the device read back with one missing exclusion** (`ExposedOfflineLibraryRepository`; tested in
  `KomgaCopyCheckTest`): a library with no excluded folders came out of the database with a list holding one missing
  value instead of an empty list, which broke anything that writes the library out. It reads back with none now.
- **The app opens at once with what it showed the last time** (`RememberedStart`, `RememberedSignInCheck`,
  `KomgaAuthenticationState`, `LoginViewModel`, `HomeViewModel`, `HomeContent`, `MainScreenViewModel`,
  `ServerHeartbeatState`; tested in `RememberedStartTest`, `HomeViewModelTest`, `LoginViewModelTest`): every start
  waited for the server before anything showed (a spinner, then an empty Home; on a slow link 10 s and more). Each
  sign-in that goes through now keeps the account and libraries, and Home keeps the rows it showed, in a small file in
  the app's own folder. The next start opens straight away with them (the covers are in the image cache) and asks the
  server in the background: Home is brought up to date in place, with a small lily bud breathing beside its title
  meanwhile. A server that doesn't answer leaves Home as it is, no error page: the server check switches to the
  downloads as before, and the app goes back online by itself when the server answers, as the start-up switch did. A
  refused sign-in gets the bud's key mark, with Sign in on its card. Signing out forgets that server's file entry. Not used offline.
- **The start carries on the splash's bud instead of spinners** (`StartupWaitingContent`, `BreathingMark`,
  `SplashBud`, `SplashIconCapture`, `MainActivity`, `MainView`; tested in `StartupWaitStageTest`,
  `LoginViewModelTest`): as Android's splash closes (Android 12 and later) the app keeps the splash's own icon picture,
  and draws those very pixels in their very place, in the app's colour, held at full for half a second and then
  breathing (4.2 s a breath, fading only; counted by frames drawn, so a pause in drawing doesn't make it jump), while the app sets itself up (was a spinner, and a blank moment after it): one bud, same size and place on
  every device and icon shape. Before Android 12, and on the desktop, the app draws its own bud
  (`komalilly_splash_mark`). If the picture can't be kept, the splash still goes within half a second. Opening with what was kept, the bud stays
  until Home is drawn, and Home's first frame already has the kept rows (`RememberedStart.homeAlreadyRead`; tested in
  `HomeViewModelTest`): no spinner, blank screen or empty Home in between. After naming a new server the bud stands while the
  app's pages are set up (it was blank), and the bud by Home's title breathes whenever Home loads, the first time
  too (Home showed its title and no rows, with nothing saying they were on the way).
- Covers of a server not known to answer (at start, before the first server check, or once it stopped answering)
  come from the cache at once; the server is asked only for one never saved. Asking first, a server that didn't
  answer at all kept every card blank for about a minute, until the app had switched to the downloads, so Home opened
  from what was kept had no covers (`ServerAnswering`, `SavedCoverFallback`; tested in `SavedCoverFallbackTest`).
- A page that comes after the big bud fades in over it as the bud fades out, a quarter of a second (it replaced the
  bud in one frame): the welcome page on the first open, and Home after the start or after naming a new server.
  Coming any other way (Back from the form) the page shows at once (`FadeInFromBud.kt`, `BudOnScreen`).
- Changing a field of the sign-in form takes away the last attempt's error ("Invalid credentials" stayed up through
  the next attempt, after the mistake was already fixed); `LoginViewModel.fieldChanged`, tested in
  `LoginViewModelTest`. With nothing kept yet to open with, the same bud
  waits for the server on the same breath, with "Hold on…", "Almost there…" and "Taking longer than usual…" under it
  (the words first fade in as the bud breathes in after its first low point; before a change they fade out to
  nothing as it breathes out, change unseen, and fade in again). At about 35 s it says it can't reach the server, with what to try,
  Try again (starts over), Read downloaded books and Details; the server is still asked meanwhile. With "Remove
  animations" on, the bud stands still.
- **The ッツ EPUB reader keeps the position label off the text** (`TtsuReaderSettings`): its top and bottom margin
  was 0, so on a 7-inch held upright the label ("593 / 2993 19.81%") could sit on the last line. The default is now
  24: paged view pads the text by it, and continuous view turns a page by that much less, so a covered line shows
  again. Settings leave out values equal to the default, so every install that never changed the margin gets it.
  Checked on the phone emulator at 7-inch width with a local EPUB (the setting shows 24 on an existing install).
- **Restoring the sign-in after Android killed the app works on a slow link** (`KomgaAuthenticationState`): the
  user and libraries had 3 s to load, which always ran out at round trips over about 0.7 s, so the sign-in form came
  up instead of the page you left. It's now 8 s, like the other servers' limits, a failure is logged, and leaving
  the screen while it loads is no longer taken for a failure. Checked on the phone emulator at a 1 s round trip
  (back on Home) and with the server blocked (gives up after 8 s, then the usual sign-in attempt).
- **Small fixes from the UI check** (all screen sizes, checked on the emulators):
  - Accounts & libraries asks every server again as it opens (`AccountsLibrariesViewModel`): a server that had come
    back showed "Not answering" for up to 3 minutes, until the next slow check.
  - Go online's "Server still unreachable" is written under the Go online button for 8 seconds instead of a toast
    that covered the Offline bar and the button itself (`MainScreenViewModel`, `MainScreen`, `AppBar`,
    `GoOnlineButton`).
  - The series page keeps the Continue button's place while it is worked out (`SeriesViewModel`, `SeriesScreen`,
    `SeriesContent`, `SeriesReadButton`): on a slow server Download and Find details jumped sideways when it came
    (wide screens; on phones they're at the end of the row already).
  - Sizes in Downloads and Storage are in B, KiB, MiB, GiB or TiB as fits (`ReadableSize`, `DownloadsScreen`,
    `StorageScreen`; tested in `ReadableSizeTest`): a few hundred KiB showed as "0.2 MiB", 30 GiB as "30720.0 MiB".
  - Downloads & offline (`SettingsSections`, `OfflineSettingsScreen`, `OfflineDownloadsContent`,
    `OfflineDownloadsState`): the Options rows are in a card like every other Settings page's rows, the storage
    location ("Internal") is under its title like other rows' descriptions, and "Reset to internal" is greyed out
    while the downloads are in the app's own folder already.
  - Accounts on this device (`OfflineSettingsContent`): servers by the name you gave them (address under it), the
    account in use marked "Signed in now", the two delete buttons labelled apart for TalkBack ("Delete this
    server's data", "Delete this account"), and both confirmations say what goes: the account's read progress here
    (downloaded books stay), or everything from that server on this device; nothing changes on the server.
  - A-Z strip, phone sideways (`AlphabetJump`): with every other letter a dot, the letters were squeezed into
    their slot and cut top and bottom (B read as R, L as I); each now keeps its full height.
  - Appearance > Badges (`AppearanceSettingsContent`): the Downloaded row shows the numbered badge series carry;
    with only the plain one it was taken for a second Count badge that ignored Count's See-through look.
- **Live updates no longer stop for good on a dead connection** (`RemoteApi`, `ServerConnection`): Komga sends its
  task queue on the live-events stream every 10 s, but a stream on a connection the network dropped without a word
  never ended, so new books, covers and read progress from elsewhere stopped arriving until the app was restarted.
  Live events silent for 60 s now count as a dead stream and are opened again, for the server shown and the others.
  The server shown's stream is also opened again when it ends or fails to open with a network error (only an HTTP
  error was tried again; anything else ended live events for good). Checked on the phone emulator by dropping only
  the stream's connection with the firewall: before, no events for good; after, opened again 70 s later.
- **A dead kept-alive connection no longer makes a fine server look down** (`ServerHeartbeat`, `ServerConnection`,
  `AppModule`, `AndroidAppModule`, `DesktopAppModule`, `OfflineModule`): a connection the network dropped without a
  word (a router, a Wi-Fi change, the emulator's network) looks fine, and a server check on it hung for its whole
  time limit, so the app said "not responding" and could switch to the downloads while the server answered in
  milliseconds. Now a check that gets no answer in time closes the idle kept-alive connections and asks once more
  (3 s limit) on a new one; that answer counts. Every failed check is logged with how long it took and why. A server
  that's really down takes up to 3 s longer per check to count as down. Tests: `ServerHeartbeatTest` (1 new, 2
  updated). Checked on the phone emulator by dropping the app's open connections with the firewall while the server
  ran: before, "showing downloads" for ~12 s; after, no bar, answered on the second ask.
- **A short blip no longer switches to the downloads** (`HeartbeatTracker`, `ServerHeartbeat`, `ServerConnection`):
  "unreachable for 15 s" (the setting) now counts from the first missed check, not from the last answer, which added
  the time the server was still fine (up to ~10 s: a 6 s network cut switched over), and needs two missed checks in a
  row (one slow check counted as down). A short blip shows only the amber "retrying" bar. Live updates that end are
  logged with how long they ran and why, and catching up after they come back happens at most once every 5 minutes
  (it ran on every reconnect). Tests: `HeartbeatTrackerTest` (2 new, others updated). Checked on the phone emulator
  with network cuts: three 6 s cuts stayed amber; a 40 s cut switched after ~20 s and came back within 4 s.
- **A local library just added shows up at once** (`LocalLibrariesViewModel`): the list is refreshed one at a time,
  so a refresh begun before the library was added can no longer end last and put the old list back (seen on Android
  12: added, scanned, and missing until the page was opened again). Checked on Android 12.
- **Library counts on Accounts & libraries come back** (`AccountsLibrariesViewModel`): they're counted again when a
  server comes back, goes down or needs a sign-in, and on Try again (counts made while it was down were the downloads
  only and stayed so); a failed count is tried once more after 10 seconds instead of staying blank. "1 book
  downloaded" for one.
- **The Appearance preview can't spin for ever** (`AppSettingsViewModel`, `PreviewBook`): after 15 seconds without
  an answer it shows the sample preview. Its requests no longer swallow the page being left, so they stop then.
- **Download and sync logs say what went wrong in plain words** (`OfflineLogsContent`, `ErrorKind`, `PlainErrors`,
  `DownloadWorker`, `DesktopDownloadManager`, import actions): each entry shows its title, a plain reason ("This isn't
  on the server any more.") and the technical text behind Details; titles are plainer; "Delete all" is greyed out
  when there's nothing to delete. Tests: `ErrorKindTest` (new cases).
- **No more landing on the first-run welcome page with everything still on the device** (`LoginScreen`,
  `LoginViewModel`, `LoginContent`, `WelcomeContent`): a server whose sign-in has run out now opens the sign-in form
  filled in, saying "Your sign-in to (name) has run out. Sign in again to go on.", at start and after Back from adding
  a server. The welcome page and the form offer "Open local libraries" when there are any (before, they could only be
  reached by adding one again). Back from adding a server started offline returns to reading offline. Each sign-in
  page has its own key: Voyager's default (the class name) let a new one take over an earlier one's saved state, so
  adding a server could open the welcome page instead of the form. The could-not-sign-in message is now set before
  the error, so the welcome page no longer shows for a moment first (it also made a test fail now and then). Tests:
  `LoginViewModelTest` (3 new).
- **Back leaves a reader again after the device turns** (`MainView`): Home's catch-all Back handler (it keeps the app
  open) was added after the screens' own, so after the device turned it took Back from the reader, and neither
  reader could be left with Back (comic reader from Android 13, both EPUB readers on every version). It's now added
  before them. Checked on five emulators (phone, 7-inch, tablet, Android 12, Android 8).
- **The ッツ EPUB reader goes by the book's progress when the saved text isn't found** (`TtsuReaderState`): the text
  saved with the place not found in its chapter put the reader at the chapter's start (seen once as 0% after a
  turn); it now opens at the saved percentage. The 0% couldn't be brought about again on this build.
- **One Home shelf that can't load no longer takes all of Home down** (`HomeViewModel`, `HomeShelves`): each shelf
  loads on its own. One that fails stays in its place saying "This shelf couldn't be loaded." with Try again beside
  it, or keeps what it showed before ("couldn't be brought up to date"); the others are shown as usual. Home's error
  page is kept for every shelf failing, when the server itself is in trouble. Tests: `HomeViewModelTest`.
- **Tests for the busiest screens' view models** (`komelia-ui/src/jvmTest/kotlin/snd/komelia/ui/vm/`): Home (13),
  the main screen (15), Browse's library page (9), the series page (13) and sign-in (10), on stand-ins for Komga
  and the settings (`Store.kt`, `TestData.kt`). Each was checked to fail when the behaviour it covers is broken. The
  shared `suspending` helper in `Fakes.kt` now hands an error back the way a real call does.
- **A series deleted on the server closed whatever series page was open** (`MainScreenViewModel`): any series page
  went to its library when any series was deleted (Komelia's, a slip in the condition); now only the series deleted
  does. A deletion that came before the main screen was ready also stopped the listener for good, so later deleted
  books, series and libraries stayed open; it is now skipped, and one that fails is logged and the next still handled.
  Tests: `MainScreenViewModelTest`.
- **Komf not answering no longer turns a series page into an error page** (`SeriesViewModel`): MangaBaka's tags are
  extras; when they can't be loaded the notice says so and the page stays. Test: `SeriesViewModelTest`.
- **Store listing of Komalilly's own** (`fastlane/metadata/android/en-US`, which F-Droid reads): title, short and full
  description written for the F-Droid build (no Find details), its stained-glass icon, and 8 phone, 8 seven-inch and
  8 ten-inch screenshots in place of Komelia's. The screenshots show public-domain comics on a demo server, and only
  series whose names no company owns today (no Blue Beetle, G.I. Joe, The Spirit and the like, though those issues are
  public domain). The home page has a "A look inside" section with four of them (reader on tablet and phone, Home,
  Accounts & libraries).
  The F-Droid texts name CBR, protected books and Open with Komalilly. **The Play listing** is in `packaging/play/`:
  its texts (plain text with bullets, as Play shows no HTML lists, and Find details, which only the Play build has),
  a 512 px icon (the middle of the watercolor launcher picture, as a launcher shows it), a 1024 × 500 feature graphic,
  8 screenshots each for phone, 7-inch and 10-inch (`graphics/screenshots`, Find details among them),
  and `console-answers.md`, a draft of the answers to Play's Data safety and App content forms.
- **A home page for komalilly.app** (`website/`): static, no scripts, in the dashboard's colours, light or dark; its
  privacy page is made from `PRIVACY_POLICY.MD` by `website/build.py`, so the two can't differ.
- **A privacy policy of Komalilly's own** (`PRIVACY_POLICY.MD`, replacing Komelia's): what goes to your Komga servers,
  plain http, what Find details sends to AniList, MangaUpdates and ComicVine (not in the F-Droid build), what stays on
  the device and that nothing is backed up or reported. Named: justatheory.me llc.
- **Release builds are signed with Komalilly's own key** when Gradle is given the signing settings file
  (`komalilly.signing`; the key and its passwords stay outside the repo). Settings that are missing, incomplete or name
  a key file that isn't there stop the build with a plain message; without them the APK is unsigned, as before. The
  certificate's fingerprint is in README.md, "Android app".
- **A book can't run anything or reach the internet.** An EPUB's own scripts ran in both readers, could call the
  reader's functions and load whatever they liked, as pictures, frames and links could too: on Android what the app
  refused was fetched by the browser itself (Komelia's). The reader page now has a content security policy (only its
  own script runs, only the book's server and the app's internal host are asked for anything), what could run is taken
  out of the chapters, and on Android the browser isn't let out and the page is never left for another; a link to a
  website opens in the browser when tapped (`BookScriptsTest`). Not in the web app, which makes the page another way.
- **A local EPUB's own pictures show in the ttsu reader**; their address was refused with the rest.
- **Android's backup and phone-to-phone copy take nothing from the app**: sign-ins, keys, server addresses and what is
  read stay on the device (backup was on).
- **Newer libraries with known weaknesses fixed:** Svelte, Vue and vue-i18n in the EPUB readers (five packages of the
  ttsu reader that nothing used are gone), Jackson (through Flyway).
- **The shrunk Android release build** is made for arm64-v8a and x86_64 only (a few 32-bit libraries would have let it be
  installed where it can't run; `-Psnd.android.abi=arm64-v8a` for one), without SQLite for other systems, and keeps the
  classes the log's setup names.
- **A baseline profile makes the app quicker from its first start** (`baseline-prof.txt`, put in place by
  `profileinstaller` where the app store doesn't): the code of Home, Browse, a series and the image, PDF and EPUB
  readers is compiled ahead instead of interpreted at first. Recorded by `komelia-app/baselineprofile` (Android's
  profile recorder walks the app on a device signed in to the test server; `record.sh` takes the profile only when every
  part was reached) from the `benchmark` build type: a release build that isn't shrunk, signed with the debug key.
- **A sign-in with http after a failed try with https was lost** at the next start, and the copy of the library list
  wasn't made: the cookie was kept with the https address (`ServerSessionsTest`).
- **Sort & filter on a series page asked the wrong place** for its tags and authors when the series is on another server
  than the one shown, or in a local library; also Browse's books, and the authors searched for in Browse's filters.
  Offline and in local libraries a tag several books have was listed several times, and a library's books offered the
  tags of all libraries (`SeveralServersRoutingTest`, `LocalRoutingTest`).
- **An older Komga is said once per server**, by its name, not at every start (app V53), and "Use Komga's newer
  lookups" off for one server no longer breaks the filters of a Komga 2.0 beside it: each server is asked the other way
  when it says it doesn't have the first (`LookupsIntegrationTest`, `DatabaseSetupTest`).
- **A downloaded book opens when its server has just gone away** and isn't known to be down yet (up to a minute for a
  server that isn't the main one); "isn't downloaded" was said (`SeveralServersTroubleTest`).
- **The app starts where Android's WebView is missing or turned off**; it crashed, and loaded WebView at every start.
- **EPUB on a device whose WebView is too old, missing or turned off** says so and what to do; the page stayed blank, or
  the app crashed (`EpubBrowserCheckTest`).
- **Picking a folder on older Androids** (seen on 8): the picker shows the device's storage, which it hid.
- **An EPUB whose page Android ends** (short of memory) says so and can be opened again; the whole app ended with it.
- **Continuous reading:** a tap forward at the very end went back a page (Komelia's; `ContinuousPanTest`).
- **Back leaves color correction**, saving as its arrow does; it did nothing. On Android 8 to 12 also after a curve was
  touched.
- **Leaving color correction before its page has loaded, or when it doesn't load, no longer deletes the book's saved
  curves and levels** (Komelia's, by the arrow; `ColorCorrectionSaveTest`); a page that didn't load can be tried again.
- **Browse's A–Z strip asks Komga once** for how many series start with each letter, not 27 times; letter by letter only
  where that isn't answered (`LetterCountsTest`, `LettersTest`, `HiddenLibrariesTest`, `SeveralServersRoutingTest`).
- **The system's bars come back** when an EPUB is left while it loads or after its page ended; they stayed hidden.
- **Back leaves a book that is still loading or failed to open**; it did nothing.
- **Back leaves the reader on Android 8 to 12** (found on 8): there it is a key, which Compose took to move the focus.
- **The manifest no longer names the removed self-updater's receiver.**
- **Reader, light themes:** "Finished", "There's no next book" and the like were dark on the reader's black background
  (`ReaderTextColorTest`).
- **Bugs found by the code audit**, each reproduced by a test first: offline, "previous book" opened the last book of the
  series (Komelia's) and a book's format read "READY" (Komelia's; `BookSiblingsOfflineTest`); of two messages at the
  same moment one was lost (`AppNotificationsTest`); a reader page's image was freed while it was still being resized,
  on closing it and on changing colours or cropping, and the latter decoded the page again and lost track of the first
  image (`ReaderImageCloseTest`); closing the reader didn't stop the pages being loaded (`ReaderStopTest`); a download
  without a whole path could write its details file into the folder the app was started from.
- **Offline data, faster with large libraries:** indexes on books by series and by date and series by library (offline
  V18), kept read connections, totals counted over only the tables a filter uses, On deck looking only at begun series,
  downloads counted instead of read (`OfflineSpeedTest`).
- **Fewer and smaller requests:** Home reloads once changes settle instead of every five seconds during a scan
  (`SettledTest`); the Continue reading card asks for the books it shows, not the whole series (`ContinueReadingTest`);
  the sync looks at the newest item before asking for a page of a hundred (`KomgaCopyCatchUpTest`); typing on replaces
  a running search, which waited for the old one, and series and books are asked for at once (`SearchBarTest`); on
  Android servers aren't asked how they are while the app isn't on screen (`ServerHeartbeatTest`,
  `SeveralServersTroubleTest`). Logs: no line per request (`-Dkomalilly.log.requests=true` for those), Android at INFO.
- **CI compiles the web version.**
- **Linux: the app starts on systems with an older GLib or libstdc++** (Ubuntu 24.04, Debian 12 and 13): the system's
  GLib, loaded
  with WebKitGTK, was mixed with the app's newer one and libvips didn't load. The newer of the two is now used alone
  (`LinuxLibrary`; GCC 14's libstdc++ comes along the same way). Covers, pages and unpacked libraries are kept in the
  account's own cache folder instead of `/tmp`,
  which all accounts share (the EPUB reader's WebKit extension too: the app tells the native code where it is, which
  had `/tmp/komelia` built in). Without a password store (GNOME Keyring, KWallet) the app didn't start: it does now,
  keeps
  sign-ins until it is closed and says so on the sign-in form; the same when the store refuses (`AppKeyring`).
  `packaging/linux/package.sh` builds .deb, .rpm, AppImage, a plain .tar.gz (unpack and run, with a README.txt) and
  what flatpak-builder needs.
  Tests: `LinuxLibraryTest`, `AppKeyringTest`.
- **Desktop: without its drawing library the app says why instead of ending silently.** On a Linux system without
  the OpenGL library (libGL; the .tar.gz and AppImage don't install it, the .deb and .rpm do) the app ended before any
  window, with nothing said. The drawing library is now loaded first; when it can't be, a small system dialog (and the
  terminal) says in plain words what is missing and what to install, with the technical text under Details, and it
  goes on the Problems list. The .tar.gz README names libGL. (`DrawingLibraryCheck`; test `DrawingLibraryCheckTest`.)
- **Find details: a "Good match" on ComicVine stays one with AniList and MangaUpdates switched on.** A source's own
  order breaks ties between close results (a few points for its first answers). It was counted in the list of all
  sources, where ComicVine's answers come last, so its first answer lost those points and with them its clear lead:
  a series ComicVine alone called a "Good match" was only "Maybe" with all three on. Each source's answers are now
  counted on their own. (`MatchScorer.rank`; test `SourceOrderTest`, fails without it.)
- **Desktop: the sidebar lists libraries under their server or folder**, in the library menu's order; a click on a
  server or folder folds it. A label beside a server's name says when it isn't answering (a click asks again) or needs
  a sign-in (a click opens it), for every server, also one without libraries here. The menu button is the square
  sidebar icon (or Ctrl+B): the sidebar slides in and out, open at first, then as it was left (app V52). While it is
  hidden and a server needs attention the icon has a red badge; it flashes three times, in the server's colour,
  when that begins. "Add library"
  is on each server you're an admin of, under the mouse. While a server isn't answering, its libraries with no book on
  the device are greyed, here and in the library menu. Tests: `SidebarTest`, `NothingHereTest`.
- **CI: a newer push cancels the older run**, whose changes it has.
- **Welcome page: one filled button.** With servers still signed in ("Use your other servers"), "Connect to a server"
  is outlined.
- **The three Android builds are apps of their own**, so they can be installed side by side: standalone
  `app.komalilly` (as before), F-Droid `app.komalilly.meadow`, Play `app.komalilly.garden`. All are called
  Komalilly; the launcher icon tells them apart: the black lily bud, the same bud in stained glass, and in watercolor
  (`src/<build>/res`). Themed icons show the plain bud for all three.
- **Desktop: its own data, apart from Komelia's.** Data moved from `%APPDATA%\Komelia` to `%APPDATA%\Komalilly`
  (`DesktopFolders`, also `-Dkomalilly.data.dir` for test runs), the log to `komalilly.log`, the temporary files to
  `%TEMP%\komalilly`, the saved sign-ins to the credential service name "komalilly". The first start copies what is
  there (`KomeliaDataCopy`): both databases as complete copies even while the old app is open, fonts and helper files,
  and the sign-ins; only data Komalilly made, not the original Komelia's. The old folder is left as it is; downloaded
  books stay in it and are still used. Cut off halfway, it is done again at the next start; a full disk, a locked or
  damaged database or a folder without access is said in plain words with Try again, Start without it and Close.
  "Restart" after a failed start really starts again (it waited forever). Windows are named Komalilly, the installer's
  vendor too, and CI compiles the desktop app. Tests: `KomeliaDataCopyTest`, `CopyKomeliaSignInsTest`.
- **Desktop: clicking the open Settings section crashed the app** ("Key ...:transition was used multiple times"), and
  so did going back to one quickly: the fade between sections drew the same page twice. Sections now change without
  a fade, as on tablets (Komf's too), and the open one isn't opened again. Test: `OpenSectionTest`.
- **One details layout for series, books and one-shots**, from Komga or a local library alike (Settings >
  Appearance > Style > "Series and book details", app V48): the same groups in the same order everywhere — short
  facts (status, released, books, language, reading direction, age; for a book its number, pages and release date,
  plus any "unavailable" warning), reading progress, people (each person once with all their roles), genres (filled)
  and tags (outlined), then publisher, links, ISBN and file (file only with "Show file details"). Empty groups are
  left out; anything that filtered Browse before still does when tapped. Two looks: **Slim** (default; facts and
  people as one-line pills you swipe, the rest as chips and a list) and **Swipe rows** (every group a row of tiles you
  swipe, each under a small heading). A third look, Colour band, was removed; V49 sets existing installs to Slim once.
  Where it comes from is a tag above the
  title, the name level with the cover's top; on a book page a third pill after them, in the same look with the series
  icon and the series' name, goes back to its series (it replaces the big series button). The menu (⋮) and edit
  pencil are in the top bar's right corner. Browse opened from a series or book (a library pill, or a tap on a genre,
  tag or person; one-shot pages now open it on top too) has a back arrow before its title that returns there; Browse
  from the bottom bar has none. Each source pill has its own tap: the library pill opens that library; the server's,
  folder's or "This device" pill opens Browse on all libraries with a removable filter chip naming it ("Cornflower",
  "Magnolia"), showing only their libraries (the ones shown in the app; a library switched off in Settings isn't
  among them). That filter belongs to that Browse page only: Browse from the bottom bar (also tapped while such a
  page is open) is the one that follows Home, with no filter. The filter holds on every tab: Series, Books, Collections
  and Read lists, each with the chip; removing it on one tab, or "Clear all" or the filters' Reset, clears it on all. The
  description has taller lines and more room around it. On a series page the details are behind a **Details** tab beside
  **Books** (Books first, the same chips as Browse's Series | Books). Replaces the series page's chips and "Publisher /
  Genres / Writers"
  rows and the book page's "Release date:" rows and info column (`BookInfoContent.kt` removed). Test:
  `DatabaseSetupTest.detailsLayoutStartsAsSlimAndSurvivesARestart`.
- **Series and book pages fitted to phones** (wider screens unchanged): the top bar's title stays hidden while the
  big name is on screen and fades in once it scrolls up under the bar; the name is a step smaller (at most 3 lines)
  beside a cover about a third of the screen wide; the pills are smaller and wrap under the name; Read stretches
  across the row with Download and Find details at its end; the description shows 4 lines with a small "More…" at
  the right; the detail tiles are about a fifth smaller. On wider screens the description folds where the cover ends,
  with the same "More…". One-shot pages have the same top part
  (it is the book page's, `BookPageTop`) on every screen size.
- **Find details keeps ComicVine's issue count off collected volumes**: when a series' books look like collected
  editions (named "Volume 2", "TPB 3"…, or long), ComicVine's count of single issues isn't offered as the series'
  total book count (Blade Runner 2019's 12 issues in 3 volumes read "3 of 12"). Volume counts from AniList and
  MangaUpdates are still offered. Test: `FieldChoiceTest` (an issue count isn't offered as the total of collected
  volumes).
- **Read, Download and Find details in one row** on series, book and one-shot pages: Download (and a book's Delete
  downloaded) and Find details are small round icon buttons beside Read. A series' Download icon opens its menu, which
  now starts with "x of y downloaded". Find details opens the same window as the menu entry and, like it, explains
  itself when not set up. Under the row, the book Read opens: "**Up next** / **Reading** / **Again**" and its title.
- **A–Z strip in Browse** (Settings > Library & browsing > "A–Z strip in Browse", on by default): letters down the
  right edge of Browse > Series and Browse > Books jump to the first series or book starting with that letter (tap, or
  drag along the strip); letters with nothing are dimmed, "#" holds digits and signs, and "#" goes back to the very
  top. While it's on, Browse only offers orders letters fit: Series by title (A–Z / Z–A), Books by title or by number
  (books grouped by series name; the letters then jump by series). Switching it on moves any other order to Title
  A–Z; date orders stay on Home's shelves, and series pages and Home's Customize keep every order. Switching it off
  brings all orders back and hides the strip on both tabs. Positions come from counting per first letter (series:
  sort title; books: title, or their series' sort title for the number order) with the same library, filters and
  search (Books: only books listed, so offline only downloaded ones); a jump loads everything up to that point in one
  request (endless scroll) or opens its page. Hidden while selecting books.
  - **Strip style** (under the switch, only while it's on): **Pill** (default): the letters bunched in the middle on
    a rounded track, grey, the touched one in an accent circle; or **Letter thumb**: one tab on the edge showing the
    letter on screen, the letters appearing while it's dragged. Both show a big letter bubble beside the finger
    (app V40).
  - **Split by letter**: a chip beside the sort chip on both tabs (remembered per tab, off by default; only while the
    strip shows). On, each letter (or, in Books' number order, each series' letter) gets a heading that stays pinned
    while scrolling, and each letter starts a new row; jumps land on the heading. Off, one continuous grid.
  - **Nothing moves as it loads** (the user, 22 Dec): the strip comes together with the covers, grey until its letters
    are counted; it used to come afterwards, and the covers made room for it then. They also stay put when books are
    selected. The Split by letter chip keeps the room of its tick while off: with the tick it grew, and on a phone
    moved to a row of its own. If the letters can't be counted there is no strip, and they are counted again with the next
    load. Test: `ChipsRowTest`.
- **Series Count badge counts books left to read**: books never opened plus books in progress (it used to count
  only never-opened books). Settings > Appearance > Badge options > "Count shows total books" (off) makes it count all
  of the series' books instead (app V39, with the A–Z switch).
- **Even rows on series pages**: while one book carries the "Up next" / "Reading" label, every card keeps that
  line's space, so the rows of book covers stay evenly spaced.
- **Metadata files next to downloads**: every downloaded Komga book gets the same files local libraries use, in its
  series folder: `.komalilly/<book file>.json` (all of Komga's details for the book, your reading progress, and the
  Komga server and ids) and `.komalilly/series.json` (the series' details). Every field is marked as set, so a download
  folder added as a local library later (after a reinstall, say) shows Komga's titles, numbers, authors and summaries
  and picks up where you were, instead of names made from file names. The files are written after each download,
  kept current from the app's own changes and Komga's live events (a few seconds later, once per burst), caught up
  30 seconds after start-up (older downloads too), only rewritten when their content changes, written in the new
  place when downloads are moved, and removed with their books (the folder with the series' last book).
- **Accounts & libraries** (Settings, under Content; replaces Account and Local libraries; since several servers, a
  card per server): one page with the Komga account as a card (server, email, a "Komga" tag) listing each of the
  server's libraries with its series and book
  counts and a **switch**: switched off, a library is hidden in this app only (library menu, Home, Browse, Search, On
  deck and the new and updated shelves; downloads from it stay, nothing changes on the server). Admins get Komga's own
  library menu per library and "Scan library files". "Account" opens the account page (password, sign-in activity,
  Offline mode, lookups) and "Log out" signs out. Local libraries follow as cards with a "This device"
  tag, two to a row on wide screens. "+ Add" opens a sheet: a Komga server or a local library.
- **Komga copy for "All libraries"**: the app keeps a details-only copy of every Komga series and
  book on the device (no covers, no page lists), in the same offline tables as downloads, so "All libraries" can
  sort, search and page across Komga and local libraries together, and offline every series is listed with books
  that aren't downloaded greyed out. Offline migration V13 adds the switch "Keep a copy of the Komga
  library list" in Settings > Downloads & offline (on by default) and a table for the copy's sync dates. While the
  copy is kept, deleting downloads (a book, a series or a library, online or offline) removes only the files and
  page lists and keeps the books listed with their details and progress; turning the switch off drops every series
  with nothing downloaded (and libraries left empty), never a download. The 6-hourly refresh of downloaded series no
  longer asks Komga about series with nothing downloaded.
  The copy is made after signing in (and when the switch is turned on): every library, series and book the account
  can see, read a page of 500 at a time, as details only (no covers, page lists or per-book requests; an EPUB's
  progress is kept without its place in the text), with progress shown under the switch. Downloads are left alone,
  and reading progress newer than Komga's isn't overwritten. A library of 307 series and 830 books copied in about 10
  seconds on an emulator.
  After that it is caught up on every start-up and on going online, and by pull-to-refresh on Home and Browse: the
  libraries, then the series and books Komga changed and the books whose reading progress changed since the last
  catch-up (an hour of overlap for clock differences), newest first, stopping at the first older one, so an
  unchanged library costs four small requests. Downloaded books get Komga's newer progress too. Komga doesn't date
  metadata-only edits or deletions; live events and the daily check below cover those.
  While the app is open and online, Komga's own live events (passed on by the app's existing connection, apart from
  the app's offline events) keep the copy current: books, series and libraries added, changed (metadata edits
  included) or deleted, and reading progress made or cleared elsewhere. Events are gathered for a second and each
  item is fetched once; more than 50 changed books or series at once (a scan) becomes one catch-up instead. A
  deletion on Komga never deletes a download: downloaded books stay, marked as gone from the server.
  Once a day (on the first sync after 24 hours) the whole list is read again, as the first copy was: every detail is
  refreshed (edits made while the app was closed, progress marked unread on Komga) and libraries, series and books
  Komga no longer has leave the copy, by the same rules as live deletions. Nothing is removed unless the whole list
  was read and added up (a scan running meanwhile shifts the pages); the check then runs again at the next sync.
  Local libraries are never touched. The same library took about 10 seconds.
  **"All libraries" reads from the device** (online) when there are local libraries and the copy is kept: Home
  shelves, Browse Series and Books, counts, filters, search, sorting and paging cover Komga's series and books (every
  one, downloaded or not) and local ones in one list, each with its own reading progress (local libraries keep theirs
  under the device's user). Lists naming only Komga libraries or series, collections and read lists still read Komga;
  without local libraries, or with the copy off, everything reads Komga as before. Covers and opening a Komga series
  or book still go to Komga. Changes to the copy (catch-up, live events, the daily check) tell Home and Browse to
  reload. On-device lists now sort titles ignoring case, as Komga does, cover only the signed-in server and this
  device (not other servers' downloads), and On deck honours the library filter. Offline, a Komga series with nothing
  downloaded is greyed out ("Not available offline"); local series never are.
  Searching books on the device matches a book's own title as well as its series' (before, only the series'), and
  Browse > Books (which asks for "books that can be read here") is mixed like the other lists. Searches read from the
  device match text anywhere in a title ("Vol 3" finds "Ascender Vol 3" but not "Volume 3"), not Komga's
  word-by-word full-text search.
  Tested end to end against the fake Komga server, which now also streams Komga's live events over HTTP: an event
  travels through the app's own connection (RemoteApi, as the app builds it) to the copy, the app's own offline
  events never do, and the whole story (copy made, local library added, an edit arriving live, "All libraries"
  showing both, offline listing every Komga series) runs in one test.
- **Local libraries**: folders on this device are libraries next to the Komga ones, read in place. The offline database
  has a fixed "this device" server and user and a `LOCAL_LIBRARY`
  table (offline migration V12). Local libraries are left out of moving downloads, the Downloads and Storage lists and
  the offline sign-in list, and the app refuses to delete any file inside a local library folder (deleting a download
  also prunes its emptied folders, so this check sits where files are deleted). A file layer reads library folders in
  place (plain files on desktop; on Android the picked folder, one query per folder listing), and the folder picker
  can open anywhere instead of Documents. A scanner turns a library folder into series and books (each folder
  directly inside is a series, each CBZ/ZIP, PDF or EPUB file in it a book; book files lying in the library folder
  itself make one more series named after the library, as in Komga, which follows a rename; images there, deeper
  folders and hidden ones are ignored): pages in natural order (2 before 10), ComicInfo.xml read when present, a cover
  from the first
  page, rescans that only read changed files and keep edited fields, and missing files shown as unavailable until
  they come back. It never writes to the folder. Local EPUBs get the reading map Komga normally builds on the server
  (manifest, contents from the EPUB 3 nav or EPUB 2 NCX, positions every 1024 bytes or one per fixed-layout page),
  made from the book's own files; their links use the reader's internal host, so no server is needed. A folder of images
  inside a series folder is a book too (Series/Book/001.jpg; JPEG, PNG, WebP, AVIF, HEIC, JPEG XL, TIFF, GIF, BMP): its
  page list stores each image's own location, so pages open directly, and the readers are unchanged (one more page
  source next to the CBZ one, which refuses any page outside its book's folder).
  Edits and reading progress are kept in metadata files beside the books, so they survive an uninstall:
  `Series/.komalilly/<book>.json` (a book's edited fields and progress), `Series/.komalilly/series.json` (the series'
  edited fields), and Mylar's `Series/series.json`, which Komga also reads and which fills in a series that has no
  Komalilly file. Only edited ("locked") fields are taken from a file; scans apply files that are new or changed.
  The app writes these files itself when a local book or series is edited or its reading progress changes (progress
  at most every 2 seconds per book, the last change always kept), as a temporary file swapped in, and merges series
  edits into Mylar's series.json keeping its other fields. It only ever writes in `.komalilly` and that series.json.
  Libraries are added, renamed, rescanned and removed through one service (folders that overlap another library or
  the download folder are refused); scans run in the background when the app starts and on request, with live
  progress and a "can't reach this folder" state. Removing a library only removes it from the app: file deletion is
  refused both when it's queued and when it runs, and the folder is forgotten last. Covers come from the app's own
  image decoder (every format the readers show), saved as small JPEGs.
  Everything about a local library, series or book is read from the device as this device's own user, whatever
  the app otherwise reads (the server, or the downloads while offline): the library list holds both kinds, lists
  that name only local libraries are read locally, and local reading progress stays separate from Komga accounts.
  With no local libraries, nothing extra is looked up.
  **Settings > Accounts & libraries** lists them (where they are, series and books, last scan, live scan progress,
  "can't reach this folder" with Choose folder again), with Rescan, Rename, Remove and "+ Add local library": the
  system folder picker (anywhere), then a sheet with the folder, its name, how many series folders it has and what
  the app does with it. The welcome screen has "Add a local library" and the sign-in screen a "No server?" strip:
  both open the app on this device's libraries without any server.
  The library menu on Home and Browse groups the libraries under **Local** and **Komga** headings when there are both
  kinds (no headings with only one), and Komga's library actions (scan, analyze...) aren't offered for a local
  library. Experimental (Settings > Advanced, off by default): "Add local library in the library menu" ends the
  menu with "+ Add local library", which adds the library and switches to it.
  **Editing local series and books** uses the same Edit dialogs as Komga (Covers, and Sharing for series, are left
  out for now): the offline edit actions, empty upstream, now apply each field and lock like Komga does, and the
  edits go to the metadata files. Local items have their own switch, Settings > Library & browsing > "Hide edit
  tools for local libraries" (off by default, no admin role or server needed); Komga's is now called "Hide Komga
  edit and library tools" (on by default). Download actions (download, delete downloaded, keep next) aren't offered
  for local books and series, nor are Komga's analyze, refresh, read lists and collections.
- (13 Dec) Buttons that are only an icon (the three dots, Edit, Back, the arrows and so on, about 60 of them) have a name
  for screen readers (`button_*` in strings.xml); before, TalkBack could only say "button".
- (13 Dec) **BMP pages are shown.** In a local library they were left out of the book without a word. The picture
  library can't read BMP, so a plain one is turned into PPM in memory (`BmpPicture`; the file isn't touched), for
  local, downloaded and streamed books alike. A rare kind (compressed, 16 bits) keeps its place in the book and says
  that it can't be shown. Comics added before get the missing pages with a scan that is asked for.
- **Offline library filters fixed (upstream bug)**: offline, "any of" conditions started from TRUE (`TRUE OR x`),
  and the recently added/updated series lists built their library filter as a separate condition that was dropped,
  so Home's series shelves ignored the chosen library. Both fixed (books and series).
- **Themes** (Settings > Appearance): Light (default), Dark, Black (OLED) or System (in that order on the switch), with
  13 palettes (Komalilly by
  default on new installs, the soft green of a lily bud with its blush as the second accent; installs from before
  keep their palette; Marigold, Bluebell, Ember, Rose, Plum, Indigo Night, Lagoon, Moss, Sakura, Paper, Storm, Mono)
  plus Custom colours
  (any accent, a Neutral / Warm / Cool / Tinted background, and the text colour on accents: Automatic, White or
  Black, with a warning when the pick is hard to read). One accent colours buttons, selection, badges and
  progress; "Second accent" gives reading badges and progress their own colour. Every colour is derived from the
  accent in OKLCH and contrast-checked, and status colours (warning, error, success) stay the same in every palette. A
  test
  (`ThemeContrastTest`) checks every text/background pair of every palette in Light, Dark and Black.
- **Theme controls on the Appearance screen itself**: Mode is a four-way switch (System, Light, Dark, Black) and
  the palettes are a row of swatches, instead of a sheet and a sub-page; the rainbow swatch is your own colours
  (opens Custom colours). Switching on "Second accent" opens a second row of swatches to pick it: the palette's own
  second colour first, then any other palette's colour, then a rainbow swatch for a colour of your own, on any
  palette. The descriptions under these rows are gone.
  The reader keeps a black background unless "Reader follows the theme" is on. The Appearance screen opens with a
  live preview made from your own library: the series you're reading, its books as a shrunk copy of Browse's grid,
  and the page you're on in the reader. The preview book is the last one you opened in a reader, even without
  turning a page (else the last one you read, else the first book of the alphabetically first series). Card layout (was
  Card width) is in Appearance > Style (under Text size): the preview's
  cover row is Browse's grid at that width, as many covers per row as fit this screen ("N covers per row in Browse
  on this screen"), shrunk to the preview's width in a box of fixed height, so picking a count changes the number and
  size
  of the covers without moving the rest of the preview. In two columns (landscape
  tablets) the preview may take nearly the whole height, so the reader strip is no longer squeezed out.
  Card layout counts covers per row ("N per row"): one pill, like Theme's, with a segment for each count that fits
  this screen with covers 90 to 420 dp wide, a few large covers on the left and many small ones on the right (a
  slider until 21 November). The grids work the count out from
  their own width (Browse's A-Z strip makes its grid a little narrower), so a count never drops a cover. When the
  screen changes (rotation, another device) the count's place in the range is kept: covers stay about the same size and a
  wider screen shows more (7 per row in tablet landscape is 4 in portrait). The switch under it, "Keep the number of
  covers per row" (off), keeps the count instead, lowered only when the screen can't fit it (never more covers than
  chosen); turning it off goes back to the position. Until a count is first picked, the width older versions
  saved decides, shrunk on narrow windows as before, so an existing setting looks the same (migration V42,
  `CardSize.kt`, `CardSizing.kt`, `CardSizeTest`).
- **Palette strength** (Settings > Appearance): Subtle (the default, as before), Stronger or Strongest sets how far
  a palette colours the backgrounds and cards, not only the accent. Stronger doubles the lean and tints Marigold
  and Bluebell; Strongest also leans every palette toward its own colour (Moss greenish, Rose pinkish). Black
  keeps a true black background; its cards take the colour. `ThemeContrastTest` covers all three.
- **Style** (Settings > Appearance): Text size is joined by **Heading typeface** (Bricolage Grotesque, Fraunces,
  Literata, then System, the device's own, always last; Literata is the default for new installs, existing ones keep
  their pick; Literata and Fraunces are bundled too, SIL Open Font License, shown on the License page) and
  **Corners** (Square, Soft, Round, Extra round), which sets how round covers, cards, chips, dialogs, sheets and
  buttons are across the app. Round is the default and the look as before. Fixed corner radii in the screens now
  go through `cornerShape()`, and the screens use the fork's `Button` wrappers (`ThemedButtons.kt`), because
  Material has no app-wide button shape.
- **Reset all to system defaults** (the last row of Settings > Advanced): after a warning, every setting goes back to
  how a new
  install starts, Home's rows included (`SettingsReset.kt`). Accounts, servers, libraries (and which are switched on),
  Allow plain HTTP, downloads and where they're stored, reading progress, keys and per-book colour corrections stay.
  Replaces "Reset colours to default" in Appearance. Test: `DatabaseSetupTest.resetAll...`.
- **Badges** (Settings > Appearance > Style > "Badge options", "Badge position" before): Split, All on the left or All
  on the right, then the
  four cover badges (Read: the open-book button on books; Count: unread books on series; Downloaded; Downloading) as
  one list to drag (Split / Left / Right is a three-way switch like Theme's), handle on the left as in Customize Home;
  each move is saved while the finger is still down, so the "where it lands" lines and the preview follow the drag,
  each with a line saying where it lands and one
  three-way button for its look (filled circle Solid, half circle See-through, crossed-out eye Off; the names are
  read out by screen readers), so every badge is one row on a phone too. In one corner the list is the stack, top
  first; with Split it alternates left, right, left,
  right, and a badge keeps its corner when a cover lacks one before it. Split and one corner remember their own
  orders (defaults: Downloaded, Read, Downloading, Count; and Read, Count, Downloaded, Downloading). The pinned
  preview's badge examples follow every change. The earlier single "Badges" look carries over to all four (app V38).
- **Settings changed together are all kept** (`SettingsStateWrapper.kt`): each change saves the whole settings row,
  so two changes started at once (Card width saves its width and its count together) both began from
  the same old settings and the second undid the first. Changes now go one at a time (`SettingsStateWrapperTest`).
- **Nothing offline or local crashes the app for being unbuilt**: Komelia left 20 offline actions as `TODO()`
  (analyze, refresh metadata, scan, covers, adding a library or user), which crash the whole app when reached. They
  now fail like any other error, read lists have no next or previous book offline instead of crashing the reader,
  and collections and read lists show "not available offline" (`OfflineStubsTest`). The Komga library menu (scan,
  analyze, edit, delete, delete downloads) no longer shows for local libraries, in the desktop's side menu either;
  their own tools are on their card in Accounts & libraries.
- **No network requests inside database transactions**: the offline progress sync, every downloaded book's import
  (pages list, EPUB reading data, cover, progress) and every series' cover used to ask Komga while holding a
  database transaction, which held up the rest of the app (other downloads, offline lists) until the last answer
  or timeout. Komga is asked first; the transaction only saves.
- **Every sign-in syncs**: syncs used to run one after another, and a sign-in made while one was still running
  (the same user again) was folded into it, so progress read offline in between waited for the next sign-in. Going
  offline now stops a running sync and each sign-in starts a fresh one
  (`ReadProgressSyncTest.signingInAgainWhileASyncIsRunningSyncsAgain`).
- **Failed background tasks are shown**: "Download" on a series lists its books in a background task; when that
  failed (the server went down just then) it was only written to the offline log, so tapping Download did nothing
  visible. Background tasks the user asked for (series downloads, deletes) now report failures like any other
  error (`TaskFailure`, `DownloadQueueTest.aSeriesDownloadThatCannotListItsBooksIsReported`).
- **The 6-hourly sync asks once per series**: it used to fetch every downloaded series' books one request at a time,
  then the series' list again for books added since. One list per series now does both; a book missing from it is
  gone from Komga (kept, marked gone, as before), and an empty list for a series Komga still has changes nothing
  (`SyncIntegrationTest.theSyncAsksAboutASeriesBooksOnceNotPerBook`).
- **Upstream #186, reader crash into a shorter next book**: the paged and panel readers looked for the old book's page
  in the next book while it was being switched (the book changed before the page did), and crashed when the next
  book was shorter. The page now changes first, as for the previous book, and a missing page opens the first one.
- **Upstream #113, a new folder for every download**: library, series and book names with characters folders can't
  have (`\ / : * ? " < > |`) have them replaced by "_" before a folder is looked for or made, as Android does when
  it makes one. "Comics: English" on an SD card got a new "(1)" folder per download, and on Windows the name came
  out mangled. Downloads already made keep their paths (`DownloadFolderNameTest`).
- **Upstream #137, a long tag list crashed the filters**: "Show more" on a few hundred tags (common with Komf) made
  the menu measure every chip side by side, wider than Compose can represent. The tag rows now have a width limit,
  the menu's own (`TagsRowTest`, the first test that draws a piece of screen; it reproduced the exact crash).
- **Upstream #174, users limited to some libraries couldn't download**: saving the user offline listed every library
  they may see, but only libraries downloaded from are stored offline, so the database refused the rest ("FOREIGN
  KEY constraint failed") and the download failed. Only stored libraries are listed now; offline doesn't filter by
  them anyway (`RestrictedUserDownloadTest`, which reproduced the exact error).
- **Upstream #124, progress out of step between online and offline**: offline progress already goes up at sign-in
  (unless Komga's is newer). The other way, progress read online went to Komga only, so going offline showed the
  device's older page until Komga's news of the change arrived, which it never did with the Komga copy switched off
  or a connection lost right after reading. Now each page Komga accepts for a book kept on the device is also kept
  there, as the signed-in user (`ProgressMirror`, `LocalFirstBookApiTest`; on the tablet emulator a downloaded book
  went from page 4 to 7 on the device while read online).
- **Upstream #178, a pinch threw the continuous reader back through the book**: every finger's movement went into
  one speed tracker, so a pinch (two fingers moving apart) read as one finger jumping across the screen, and the
  fling after it scrolled far, often backwards. One finger is followed now, each gesture is measured afresh, and a
  gesture that had two fingers down doesn't fling (`GestureVelocity`, `GestureVelocityTest`).
- **Moving downloads to a new folder**: books in a folder whose name merely starts like the new one ("Komelia2" when
  moving to "Komelia") were taken for already moved and left behind; the check now needs the new folder itself
  (`DownloadsMoverTest.aFolderWhoseNameStartsLikeTheNewOneStillMoves`). Moved books also get the safe file names
  downloads get. **Keep next books downloaded** skips books Komga marks unavailable before picking the next ones,
  so the next readable book is kept instead of one fewer.
- **Crash sweep**: the continuous reader no longer stops when no page is on screen for a moment; a MangaBaka series
  without a primary title no longer crashes its page; "Regenerate thumbnails" and bulk "Komf identify" show a
  failure instead of closing the app; with the server down, the fallback shows the signed-in account's downloads
  (not whichever account on that server was stored first); AniList's "Tag size limit" box has its own label.
- **Live updates ask only about your own reading**: Komga announces every user's page turns, and the Komga copy
  fetched the book again for each one, so on a shared server every open app made a request per page anyone turned.
  Only the signed-in user's progress is fetched now (`KomgaCopyLiveUpdatesTest.anotherUsersPageTurnAsksKomgaNothing`).
- **The right offline account on a shared server**: "Go offline", going offline by itself at start-up and the
  server-down fallback all used whichever account of the server was stored first. They now use the account signed
  in (or last used offline, or last typed at sign-in) through one rule, `accountOf` (`ServerAccountTest`). The
  sign-in screen's "Unexpected response for url" message shows the address instead of an internal object name.
- **Go online from Settings asks the server first**: the Go online buttons in Settings (Offline accounts and
  Downloads & offline) switched offline mode off and opened the sign-in screen even with the server still down. They
  now take the same steps as the main screen's Go online (`GoOnline`): with no answer the app stays offline and says
  so. Deleting an offline server or account there shows a failure instead of closing the app.
- **Readers restructured, three crashes fixed on the way**: the continuous reader's set-up, visible-page updates and
  page-size guess, the tiling of large pages, both EPUB readers' set-up and the ttsu reader's chapter building and
  bookmarks, and saving EPUB progress on the device are split into named steps (same behaviour). Fixed while doing
  it: the continuous reader stopped when only a "previous/next book" card was on screen (a second spot of the same
  crash as above); the ttsu reader crashed opening a book whose saved progress names a chapter its list doesn't
  match (progress from another reader); saving EPUB progress on the device crashed on a position without location
  data (`ProgressMarkProgressionActionTest`).
- **Series tags kept on the device are the real tags**: saving a series' details on the device wrote its genres
  into its tags, so every downloaded, copied or local series showed its genres as tags (offline tag filters too)
  and lost its own tags (`LocalEditingTest.genresAndTagsAreSavedApart`). A series' tags are corrected the next time
  it is saved (the daily Komga-copy check, a rescan, an edit). Also restructured, same behaviour: moving downloads,
  the device's book lists and On deck, saving series details.
- **Selecting books with endless scrolling keeps the selection**: while selecting books in Browse > Books or a
  series, the books selected further up were deselected when the next page came in; the selection is now kept
  across everything shown (`SeriesBooksState`, restructured on the way). Tests keep their temporary folders in each
  module's `build/test-temp` (emptied every run) instead of the system temp folder, where Windows left ~10,000
  undeletable test folders behind.
- **Linter baseline empty**: the last long functions are split into named steps (series filters, Komf identify
  events, MangaBaka tag tree, colour curves with `CurveTest` pinning their lookup tables to the old output, the
  histogram's draw order, the desktop title bar, the Komf extension's dialogs). A few that read best whole keep a
  commented `@Suppress` (a copy of Compose's border drawing, the image loader's dispatcher, the theme builder's
  tuned numbers, the test server's routing table). Fixed on the way: on desktop the lower part of a title-bar
  button that doesn't start at the top counted as window-drag area; the picked histogram channel drew lighter
  for blue (0.6) than for the others (0.7).
- **Offline mode is a switch in Account**: the Account page (Settings > Accounts & libraries) has an "Offline mode"
  switch (on: read only what's on the device; off: the checked Go online, which springs back with a notice when the
  server doesn't answer; greyed out while the account has nothing on the device). It replaces the Offline accounts
  page and its Go offline / Go online button. What that page also did, signing in offline as another stored account
  and deleting a server's or an account's data, is "Accounts on this device" in Downloads & offline, shown only when
  another account or server is stored.
- **Phones on their side get a side rail**: in a short window (a phone in landscape) Browse, Home and Settings sit
  down the left edge instead of along the bottom, where they took a fifth of the height. Browse's header in a wide
  row gives the search box its full width; before, it shared the space with the Series | Books chips and left the
  half it couldn't use empty at the end of the row (tablet landscape).
- **Removing a folder of libraries can't delete books**: on Android, removing a folder of libraries (first build,
  f722af31) deleted some of its book files. The guard that refuses deleting inside a local library didn't recognise
  files inside a library that is itself a folder within the picked folder (their addresses continue with an encoded
  "%2F", not "/"). Now three checks: the guard understands encoded separators, it also covers folders of libraries,
  and a local library's book never asks for its file to be deleted at all. A scan that can't list the folder of
  libraries (or finds it empty) changes nothing, and a library is only removed when its own folder is really gone;
  each library inside says when its folder can't be reached. Giving back folder access is logged.
- **"How local libraries work" rewritten**: a full guide written for people at home with files but not technical:
  adding a library, both ways a folder can be set up (one library, or a library per folder, each with an example
  folder tree), books and pages, rescans and missing books, that files are never changed and where edits and
  progress are kept, what happens when a folder can't be reached, supported files, and what can't be added.
- **Accounts & libraries**: "What's Komga?" and "How local libraries work" sit under the page's introduction (as on
  the welcome screen); the Add button and the note under it stay pinned at the bottom while the cards scroll
  (SettingsScreenContainer takes a pinned bottomBar on phones, the tablet pane and desktop); Remove is red on
  every local library card, like Log out.
- **The add-library sheet scrolls**: on a phone on its side the "Add and scan" button was below the edge of the
  sheet and couldn't be reached.
- **A folder of local libraries**: after picking a folder, the add sheet offers "One library" (each folder inside is
  a series, as before) or "A library per folder" (each folder inside is a library with its own series folders),
  and picks the one the folder's layout suggests, listing the libraries it found. Book files lying in the folder
  itself make one more library, named after it. At each scan (app start or Rescan) a new folder becomes a library
  and a library whose folder is gone is removed; its metadata files stay with the folder, so a renamed folder comes
  back with its edits and progress. Settings › Accounts & libraries shows the folder as one card like the Komga
  card: a line per library with its on/off switch and a rename button, then Rescan and Remove for the whole folder
  (Choose folder again when it can't be reached; the libraries are matched by folder name and keep their switches).
  New offline migration V14 (LOCAL_LIBRARY_GROUP, LOCAL_LIBRARY.group_id / root_files_only). Local library cards
  say "1 book", not "1 books".
- **Tablets on their side keep the tablet layout**: a "short window" (side rail, small cover with the details
  below) is now under 480 dp tall, Material's limit for short windows. It was under 600 dp, the width limit, which
  also caught many tablets in landscape (a 1200 px tall screen at 240 dpi is 500 dp) and gave them the phone
  layout. The web app now also notices height changes when the browser window is resized.
- **Appearance in two columns on 1200 dp tablets**: Settings > Appearance puts the preview beside the settings
  from a pane 800 dp wide (was 860). A 1200 dp wide tablet on its side leaves 827 dp beside the Settings list, so it
  got the single phone-style column.
- **Offline counts and header**: offline (or with the server down) a series with an unavailable book counts
  without it too ("4 of 4 downloaded"; the device's data couldn't see that book because offline lists hold only
  downloads); the Accounts card says "306 series, 0 books downloaded" instead of "306 series, 0 books"; Home's
  Customize sits beside the library button as an icon when Everything | On device isn't shown (it stood alone on
  a second row).
- **Download: confirm first, then notifications**: "Download …?" comes first and the system's question about
  download notifications only once confirmed (it came before, and was asked even when the download was cancelled).
  One shared dialog for the book page, the series page and the book, series and bulk menus.
- **Your theme from the first frame** (Android): a copy of the theme settings is kept where it can be read at once,
  so the loading screen no longer flashes the default colours while the settings database opens.
- **"Allow insecure connections"** (was "Allow plain HTTP"): no description line on the sign-in form (the red
  http:// says it); Settings' description loses "only use this at home". An https:// address on a server that only
  speaks http:// now says "This server doesn't offer a secure (https://) connection. Turn on Allow insecure
  connections to use http://." instead of "Can't reach the server". Failed sign-ins are logged with their cause.
  Flipping the switch on no longer flashes "Insecure connections are off" under the address for a frame (the
  switch counted as on only once saved, after the address had already changed to http://).
- **Back on the sign-in form**: the phone's Back returns to the welcome page (it did nothing), and so does the
  on-screen Back after a failed sign-in (the error kept the form up).
- **Address scheme follows "Allow plain HTTP"** (sign-in form): switched off, the address shows https:// with a
  closed lock; switched on, it changes to http:// in red with an open lock, as unencrypted. An empty field used to
  show http:// whatever the switch said. The scheme can still be tapped to pick the other one.
- **First sign-in starts with empty fields**: a fresh install showed upstream's samples ("localhost:25600",
  "admin@example.org") in the sign-in form as if typed, to be deleted first; the fields start empty now (the
  address field still hints "localhost:25600"). An address and username really used stay filled in after Log out.
- **First scan of a new local library**: each series and each book is written in one go (with its details).
  Written in steps, Home loading during the scan could meet a book without its details and show "Attempt to invoke
  virtual method 'float java.lang.Number.floatValue()' on a null object reference" (seen on a clean install).
- **Local libraries switch on and off** (Settings > Accounts & libraries): each local library's card has the same
  switch as a Komga library. Off hides it everywhere in the app (library menu, Home, Browse, Search, On deck)
  without removing it; the folder, its files and reading progress stay. Home and Browse now reload when a library is
  switched on or off (or unavailable books shown or hidden) even if they weren't on screen at the time; before, they
  kept the old lists until pulled to refresh (Komga libraries too).
- **How local libraries work** (welcome screen, next to "What's Komga?"): a page that says in plain words what a
  local library is and how its folders become series: each folder directly inside the library folder is one series
  named after it; files put straight into the library folder itself are gathered into a series of their own, named
  after the library; a folder of images in a series folder is one book; deeper folders are skipped. A small example
  folder tree shows each case. Also: files are never copied, moved or deleted; edits and progress live in series.json
  and a hidden .komalilly folder; supported files (CBZ, ZIP, PDF, EPUB, and image folders: JPG, PNG, WebP, AVIF,
  HEIC, JPEG XL, TIFF, GIF, BMP), and that 7Z is skipped.
- **Server dropping and coming back, and no server at all**: Home stays at the top when the server comes back
  (the Continue reading card, Keep reading and On deck returned above the top of the screen and looked missing);
  a series page with none of its books downloaded says "None of this series is downloaded to this device"
  instead of "No books"; a fresh install no longer offers "Use offline" with nothing downloaded (it led to an
  empty account picker); started with only local libraries, the "Offline · Go online" bar is gone (there is no
  server to go online to; one is added in Settings > Accounts & libraries).
- **Signing in and reading downloads without a server**: after Log out the sign-in form keeps the server
  address and username (only the password is typed again; both were cleared). "Use offline" / "Read downloads
  offline" with one account on the device goes straight to its downloads; the account picker shows only when
  there are several. The picker says what it is for ("Read your downloads"), keeps addresses on one line, and
  its buttons read "Read offline" and "Back to sign-in" (they were "login" and "Back to online"); "root" is
  "Everything on this device". The Log out question says the downloads stay.
- **Settings tidied for phones**: the Appearance preview never squeezes below its smallest whole size (on a phone
  on its side its parts were drawn on top of each other; there it now scrolls away with the page); every switch
  keeps a gap from its description (long ones ran into it); labels are in sentence case like the rest of the app
  ("My account", "Log out", "Title ascending", "Sign-in activity", "EPUB reader"; they were Title Case), and a few
  lowercase descriptions start with a capital.
- **Reading and Server settings in the same style**: Settings > Reading and every Server page (General, Users,
  Media analysis, Sign-in activity, Announcements) use the card groups of the other sections. The EPUB reader
  is a choice of two (each saying what it does) instead of a drop-down; "Clear image cache" says what it clears;
  Server management's actions are rows with plain descriptions; users, problem books and sign-ins are rows in one
  card (page buttons only when there is more than one page). Shared rows: `HubSwitchRow`, `HubChoiceRow`,
  `HubActionRow`, `HubPanel` in `SettingsHub.kt`. The self-updater's leftover settings accessors are gone (the
  columns stay, no migration).
- **Introduces itself as Komalilly**: servers see the name "Komalilly" (Komga's Sign-in activity showed
  "Snd-R/Komelia (https://github.com/Snd-R/Komelia)"); `APP_USER_AGENT` in `UserAgent.kt`.
- **ONNX Runtime left for a later version**: Settings > Reading shows its group greyed out with a note that it is under
  review for a future version; nothing in it can be pressed (`OnnxRuntimeLaterSection`). A panel model downloaded before
  keeps its Panels reading mode, and an ONNX Runtime already set up on desktop keeps its menu in the reader.
- **Komf left for a later version**: a server's settings (on its card in Accounts & libraries) show Komf greyed out with
  a note that it is under review for a future version; it can't be opened (Komf needs its own separate server), and
  Settings search doesn't find it. The Komf screens are still in the code.
- **Which Komelia it came from**: Settings > Advanced > "Based on Komelia by Snd-R" shows the release the fork was
  made from (version 0.20.0, commit 9216fd18) and opens that release's code on GitHub.
- **Collection and read list pages fit a phone**: their header is two rows (back, "Collection" / "Read list" above
  the name, the menu and edit buttons; then the count and the page size). In one row the page size was pushed off
  a phone's screen and the edit button squeezed to a sliver. Browse in a narrower row (phone on its side, tablet
  portrait) with Collections or Read lists turns search and filters into the phone's two icons; the tab chips
  were cut off ("Collectio…"). The Read lists tab counted "1 collection"; deleting a read list showed "%1$s" for
  its name. A book or series added to a read list or collection shows it on its page straight away (it appeared
  only after reopening the page), and series in a collection count without hidden unavailable books.
- **Dialogs keep off the screen's edges**: every dialog has a 16 dp margin (they ran edge to edge on a phone, the
  buttons touching the side), and confirmation dialogs line up title, text, checkbox and buttons. A menu closes when
  one of
  its dialogs opens (the book, series, one-shot, read list and library menus stayed open behind them).
- **Deleting a downloaded book asks first** on the book and one-shot pages (one tap removed the file; the card
  menus and series already asked), and the download question names the book's title, not its file name.
- **Readable page errors with Try again**: a comic page that fails to load shows a page-sized card saying what
  went wrong in plain words (can't reach the server; Komga can't find the file; the login wasn't accepted; the
  server is down and the book isn't downloaded; the downloaded copy can't be read), the technical message in small
  print and a Try again button. It was the exception's name and message in red on black, and a failed page stayed
  failed until the book was reopened (failures were cached). Paged, panel and continuous modes.
- **No crash at a book boundary when the server drops**: the continuous reader looks up the book after the next one
  as it crosses into it; when that lookup failed (server gone mid-read) the app crashed. It now carries on into
  the book with a notice that the one after can't be found yet.
- **Series and book pages fit a phone on its side**: in a short window the cover is smaller and the writers,
  tags and other details go below the summary; the full-height cover filled the screen and the details column
  beside it was so narrow that names broke every few letters ("Jaso / n Aaron"). Detail chips keep their text on
  one line everywhere. The series menu says "Mark as read / Mark as unread" like the book menu (now translatable).
- **Swipe to turn pages** (Settings > Reading > "Swipe to turn pages", on by default): in the comic reader's paged
  and panel modes a quick sideways swipe turns the page (following the reading direction). A zoomed-in page pans
  first and turns only once it is at its edge; a pinch never turns. The swipe is watched without taking events
  from the page's own pan and zoom. Continuous mode scrolls as before; both EPUB readers already swipe.
  **Reader controls by double tap or swipe up** (Settings > Reading, off): a tap in the middle
  no longer opens the reader controls; a double tap or a long swipe up does. App migration V34.
- **Interface corners** (Settings > Appearance, the switch under Corners, off by default): shows a second corners
  choice under it. "Corners" becomes "Cover corners" and only changes covers; "Interface corners" changes cards, chips,
  dialogs, sheets and buttons. Off, the one Corners setting changes both.
  Outlines drawn around a cover (the "Up next"/"Reading" accent, the Appearance preview's reading outline, Komf's
  selected result) follow the cover corners, so they always hug the cover.
- **The Appearance preview stays in view**: once the page scrolls past it, the preview is pinned at the top and the
  settings scroll under it, so every change shows as it is made (also on Custom colours). While pinned it floats
  on a shadow and may take up to 65% of the visible height, its reader strip giving up height (down to 96 dp) to
  fit. Upright phones and 7-inch tablets, where even that doesn't fit, keep the strip at 96 dp and draw the pinned
  preview smaller as a whole (same proportions) to cover half the screen; it scrolls away instead only where that
  would make it too small to read (under 60%). In two columns (tablets and phones on their side) nothing passes
  under it: full size, scrolling away where it can't fit. A fixed size estimate had gone stale and squeezed the
  strip to a sliver on a 7-inch tablet and a phone; the preview's size is now measured. Its page picture, fetched
  from the server each time, stayed black if the server was down when Appearance opened; it is now tried again while
  the preview is shown (after 5 s, doubling up to a minute) and appears soon after the server is back.
- **Ready for Komga 2.0** (Settings > Account > "Use Komga's newer lookups", on by default; now Accounts & libraries >
  Account): the lists behind filters and edit suggestions (genres, tags, publishers, languages, age ratings, sharing
  labels, release years,
  author names and roles) come from Komga's `/api/v2` lookups, which exist since Komga 1.26.0. Komga 2.0 removes
  the `/api/v1` ones that the client library (and upstream Komelia) still calls. The switch's label says "Only turn
  off if your Komga server is older than 1.26.0"; if such a server is met with the switch on, the app falls back to the
  old lookups and says so once per server. Tested against a stand-in Komga
  (`LookupsIntegrationTest`).
- **Plain HTTP is off by default** ("Allow insecure connections", first called "Allow plain HTTP", under the address on
  the login screen; since several
  servers also on the card of a server reached over http): unencrypted `http://` addresses are refused, so passwords,
  cookies and books don't cross the network
  readable by anyone on it. The check sits on the app's HTTP clients (`PlainHttpGuard`), so it covers the server,
  covers, pages, downloads and Komf alike; this device's own addresses (localhost, 127.x) are always allowed, and
  the web app follows its page's scheme. Upgrading with an `http://` server or Komf already set turns the switch on
  (app migration V32), so nobody is locked out. Turning it off while signed in to an `http://` server asks first and
  logs out. `PlainHttpGuardTest` covers it.
- **Reorganised Settings**: grouped by what you're doing instead of how the code is split: Appearance (with the live
  preview), Library & browsing (show unavailable books, show file details), Reading (comics and EPUB on one
  screen), Downloads & offline (replaces Offline Mode's tabs and the separate Downloads/Storage entries), Account and
  Server (both now Accounts & libraries, each server's settings on its card) and Advanced (experimental
  features, logs, about). Each section shows its current state ("Wi-Fi only · prefer downloads"). Tablets and desktop
  keep the list on
  the left and the open section on the right. Settings > Advanced > Experimental > "Enable search in Settings" (off by
  default) adds a search box on top of the same list (it had quick toggles and an ungrouped list at first). (An earlier
  navigation-rail layout was removed.)
  The list's headers are App, Content (Accounts & libraries, Find details) and Advanced.
- **Downloading badge on series cards**: while a book of a series is downloading, its card shows a white badge with
  a download arrow and that book's progress as a ring, next to the downloaded count; the arrow alone while its books
  are waiting (for Wi-Fi or their turn).
- **Library button on Home and Browse**: Browse has a real "Browse" title like Home, and both headers carry the same
  outlined library button (library icon, name, arrow) on the right; phones, and any header narrower than 840 dp (a
  7-inch tablet upright, a desktop window with the sidebar open), put it beside the title, with the chips below (on
  Browse the search and filter icons share the chips' row): in one row the title shrank to ".." and the search box
  was too narrow to show its text. Both buttons open the same menu: the libraries,
  then the chosen library's actions (scan, analyze, Find details, Add library for admins; offline its downloads). The
  button shows even with a single library, so the two screens always look alike; only with no library is it gone.
  By default Home and Browse show the same library, and choosing one on either screen changes both; Settings >
  Advanced > Experimental > "Separate library selectors for Home and Browse" lets each keep its own. The choice is
  remembered across restarts, and Home's shelves and Continue reading card follow Home's library. The swipe-in
  libraries drawer is gone on phones and tablets.
- **Settings on a 7-inch tablet**: Settings splits into a list and an open section only from 720 dp wide; at 600 dp
  (a 7-inch tablet upright) the right pane broke words in two ("Comi / cs").
- **Search button off the bottom bar** (Settings > Advanced > Experimental > "Search button on the bottom bar", off by
  default): Browse already has a search box, so the bar is Browse, Home and Settings; the switch brings Search back.
- **Edit and library tools hidden** (on by default; Settings > Library & browsing > "Hide Komga edit and library tools"):
  the edit buttons, Analyze / Refresh metadata on series, book and one-shot pages, and the library actions (scan,
  analyze, refresh metadata, empty trash) and Add library on the library button are hidden for a calmer reading app; turn the
  switch off to manage the library from the app (admins).
- **File details hidden**: a book page's size, format and file path only show with Settings > Library & browsing >
  "Show file
  details" (off by default); ISBN and the rest of the metadata stay.
- **Text size** (Settings > Appearance): Automatic makes text a little bigger on tablets (about 8% on medium widths,
  12% on wide ones; phones and desktop unchanged), or pick Small, Medium or Large.
- **EPUB readers follow the theme**: the Komga EPUB reader's toolbars and menus, and the ッツ (ttsu) reader's header
  bar, menus, settings page, dialogs, option buttons and tooltips, use the app's light/dark mode, accent and surfaces
  (both readers ask the app through `getAppTheme`; ttsu waits up to half a second for it before showing, and keeps
  its own colours with an older app). Their own reading themes for the page itself are unchanged. The ttsu changes
  are in its Svelte/Tailwind sources (BSD 3-Clause; each changed file says so at the top). (The reader bundles are
  built with `./gradlew buildEpubReaders`, which now keeps the bundled license file; build the APK in a separate
  Gradle run afterwards, or it can package the previous bundle.)
- **Unavailable books hidden**: books and series Komga marks deleted (files gone, shown as "Unavailable" until the
  server's trash is emptied) are left out of every list by default; Settings > Library & browsing > "Show unavailable
  books"
  brings them back.
  While they are hidden, series counts leave them out too ("4 books", "4 of 4 downloaded", the cards' count
  badges); Komga's own count includes them, so a series with one unavailable book said 5 over a list of 4.
- **Prefer downloaded files when online** (on by default; Settings > Downloads & offline): downloaded books are read
  from local
  storage instead of being streamed, falling back to the server if the local copy can't be read (with a one-time
  notice).
- **Book source indicator**: in the reader controls and on the book page's Read button, a tablet icon means the
  book opens from the copy on this device, a cloud means it streams from the server. The tablet also marks
  downloaded books on covers (states, not actions: nothing looks like a download button). Series covers show how many of
  their books are downloaded: the same tablet, with the count on its screen. While a book or a page loads, the
  reader shows the same icon (tablet: "Loading…", cloud: "Downloading…"; also on the "Processing…" placeholder),
  and no icon until it knows where the book comes from, so a downloaded book never flashes the cloud.
- **Local PDF rendering** for downloaded books: Android's built-in PdfRenderer and Apache PDFBox on desktop.
- **Server heartbeat**: offers offline mode when the server stops responding for a configurable time and goes offline
  automatically at startup when the server is unreachable. It never asks to go back online by itself.
- **Go online button**: while offline, a one-tap "Go online" button (top bar on desktop, a slim bar above the bottom
  navigation on phones and tablets) checks the server first and stays offline with a notice if it still isn't
  answering. It also shows when the server is reachable again.
- **Quick return after waking up**: when the app went offline by itself because the server didn't answer at start-up
  (typically Android restarted it while Wi-Fi was still reconnecting after the device woke), it now goes back online
  by itself as soon as the server answers, with a short "The server is back" notice. Offline mode you chose yourself
  (Go offline, offline accounts) still stays until you go back online. And whenever the app comes back in front, it
  checks the server at once and then every 3 seconds for half a minute, instead of waiting up to 30 seconds. On the
  tablet emulator (offline over a minute, screen off, network back, screen on) it was online again within 2 seconds.
- **Browse**: the bottom bar's Libraries button is now Browse, which follows Home's library (or has its own, see
  "Library button on Home and Browse"), with a fixed
  Series | Books switch at the top (Books lists the books of the library, or of all libraries, with a book counter
  like the Series counter, sorted by series and then issue number so each series stays together; offline it lists
  only downloaded books, and so do series pages). Long-press a series or
  book to select several and download them (or mark read, etc.) from the bar at the bottom. Browse reopens on
  whichever of Series or Books you chose last. The library's actions (scan, refresh metadata, ...) are only in the
  library menu, not in the Browse toolbars. (The
  library was first picked from a drawer, then from the name at the top of Browse; the library button replaced both.)
- **Endless scrolling in Browse** (on by default; Settings > Library & browsing > "Endless scrolling"): Series and
  Books load more as you scroll, instead of page numbers (and the page size choice is gone there). Turned off, Browse
  shows page numbers and the page size choice again. Series pages, collections and search keep their pages.
- **Calmer error pages**: an icon, a short title ("Can't reach the server" / "Something went wrong"), the details,
  and Try again / Go back buttons, matching the "Waiting for the server" page. The offline timeout setting says
  what happens at the timeout: "Switch to downloads after..." or "Ask about going offline after...".
- **Volume keys navigation explained**: the setting now says what it does (volume down = next page or scroll on,
  volume up = previous; the buttons stop changing the volume while reading comics).
- **Server unreachable timer defaults to 15 seconds** (was 30): the app switches to downloads (or asks) sooner when
  the server stops answering. Installs still on 30 move to 15 once (offline migration V11); 30 s and longer can
  still be picked in Settings > Downloads & offline.
- **One "Sort & filter" button** on series pages: the book list shows the count plus a single Sort & filter button
  (with a dot when filters are on) instead of a filter icon, page size menu and layout toggles; page size
  and Grid/List moved into the filter sheet, which slides up from the bottom like Browse's Filters sheet (it was a
  dialog in the middle of the screen).
- **Browse: search in the open, filters behind one button**: Browse's header has a search box (on phones a
  magnifier that opens a search row) and a "Filters" button, in the same style as Home's Customize, with the
  number of filters applied. Filters opens a sheet (Reset, and "Show 12 series" with a live count). Under the
  header: the result count, a Sort chip, one removable chip per applied filter and "Clear all". The search follows
  you between Series and Books; Books can now be searched at all (it had no search). Also fixes an upstream bug:
  the books filter compared itself with the series filter's defaults, so it always counted as changed.
- **Books sorts and filters closer to Series**: Browse > Books (and the book list on series pages) can sort by
  number, title, date added, release date or most recently read, like Series' title/date orders. Only the number
  orders keep each series together on Browse > Books; the others are one list across series. Browse > Books also
  gets the Release year and One-shots filters (Komga's book search and the offline database both support them; the
  year list comes from the library's series, since Komga has no book release-year lookup). Series-only filters
  (genres, publisher, language, age rating, publication status, complete) stay on Series: Komga's book search
  doesn't know them. Also fixed: Browse > Books listed unavailable (deleted) books even with "Show unavailable
  books" off; `HideDeletedTest` now covers that list too.
- **Downloads skip unavailable books**: downloading a whole series no longer queues the books Komga marks deleted
  ("Unavailable": their files are gone, so the download could only fail). The same goes for "Keep next books
  downloaded" and for Download on a multi-book selection. `DownloadIntegrationTest` downloads a series with one
  unavailable book against the stand-in Komga and checks that book's file is never requested.
- **Up next on series pages**: the book the Continue button opens gets an outline in the accent colour, labelled
  "Reading" (in progress) or "Up next"
  (first unread),
  so you can see where you are at a glance (finished books keep their ✓; covers are never faded for being read,
  since grey means "not available right now").
- **Downloads screen**: each entry shows its cover, live progress, and the size once done, grouped
  under its series.
- **Reader**: the page label shows the total ("12 / 28"), and the settings button is a plain icon instead of a
  filled circle that looked like a white blob.
- **Search results as a cover grid**: the same cards (and badges) as Browse, sized by the card width setting,
  instead of tall rows that fit about five results per screen.
- **One set of cover badges**: downloaded = white badge top left (red when the copy is outdated); top right = an
  open-book button that opens the reader right away; under the title "New" (unread) or "Read"; in
  progress = a thin bar along the bottom; series show a count in a rounded pill (accent colours since the themes, and
  each badge's place and look can be chosen). Replaces the folded corner, the blue pin and the square counter.
- **Series page: read first**: a big "Continue #3" / "Start #1" / "Read #1 again" button opens the book you're
  reading (the most recently read unfinished one; otherwise the first unread one) (hidden when that book can't be read
  here, e.g. offline and not downloaded). The download choices (Download series, Download unread, Delete downloaded
  series) moved into one menu, with
  "x of y downloaded" in it.
- **Back button on series, book, collection and read list pages** (phones/tablets): a back arrow next to the title
  returns to the
  Browse, Home or Search page you came from, at the same scroll position. Search no longer re-runs the
  search or pops up the keyboard when you come back to its results.
- **Server down = downloads**: when the server stops answering while online, the app switches to your
  downloaded books on its own, using the same rules as offline mode (not-downloaded books greyed out, nothing
  leads to an error page). The red bar reads "Server unreachable · showing downloads", and everything switches
  back as soon as the server answers; read progress made meanwhile syncs then. This follows the "Go offline
  automatically" switch (Settings > Downloads & offline, on by default): turned off, the app instead asks whether to go
  offline after the retry phase, and the red bar keeps a "Go offline" button. While it already shows the
  downloads, no "Go offline" button is offered.
- **Friendlier startup when the server is down** (with "Go offline automatically" off): instead of red error text
  and three equal buttons, a calm page - "Can't reach your server", what it means in plain words, a main
  **Read downloaded books** button, **Try again**, and a small "Use another server or account" link.
- **Offline, book lists hold only downloads**: in offline mode (and while showing downloads because the server is down)
  Home, Browse > Books, series pages, search and On deck list only downloaded books; series pages count them and still
  say "x of y downloaded". Series with nothing downloaded are listed greyed out (see the Komga copy).
- **Greyed out while retrying**: from the first failed server check (the amber "retrying" bar), not only after
  the timeout, books and series that need the server grey out ("Not available right now") and can't be opened,
  and Download buttons are hidden; downloaded books stay usable. Everything comes back when the server answers.
- **Reconnecting hint**: as soon as a server check fails, a quiet amber "Server not responding · retrying" bar
  (a "Reconnecting…" chip on desktop) explains the wait and what happens next, instead of pages just spinning
  until the timeout; it disappears if the server answers, or turns into the red server-down bar.
- **Waiting for the server** (when "Go offline automatically" is off): after the retry phase the app asks
  "Can't reach the server" with Go offline / Keep waiting. Keep waiting leaves a red "Waiting for the server…"
  bar whose "Go offline…" brings that dialog back. Pages that need the server show a calm "Waiting for the
  server…" placeholder instead of an error (no raw "Failed to connect" pop-ups) and reload by themselves when it
  answers; settings, navigation and downloaded books keep working. The dialog never interrupts the settings or
  a downloaded book you're reading: a short notice says the server is unreachable and the dialog waits until you
  leave (it does show while reading a streamed book, which needs the server).
- **No dead ends while the server is down**: opening a book that isn't downloaded while the server can't be
  reached shows "Can't open this book" (OK goes back, Go offline switches to your downloads) instead of a raw
  connection error, and pages that need the server say "Can't reach the server" in plain words (the login screen too,
  when it can't connect at startup). Book and
  series cards go further: while the server is unreachable, books that aren't downloaded are greyed out like in
  offline mode, and tapping one (or a series with nothing downloaded) shows "Not available right now" and stays
  on the current page instead of opening a page that can't load. The same holds while the app shows downloads
  because the server is down (the message then no longer offers "Go offline") and in offline mode ("Not available
  offline · Go online to open it"): only what's on this device opens, downloaded books and series with downloads,
  and everything in a local library.
- **No raw connection errors**: a page load that can't reach the server wakes the app's server check at once, so
  the amber "Server not responding" bar appears instead of "Failed to connect to …" messages piling up before the
  next regular check. Other errors still show.
- **Smarter preloading** (on by default; Settings > Reading): downloaded books preload 4 pages ahead for
  instant page turns, while streamed books keep the minimal 1 page ahead to go easy on the server.
- **Large-file hint**: the book page of a streamed book of 500 MiB or more suggests downloading it first for
  smoother reading.
- **Gentler streaming**: at most two page requests in flight, with one retry on server errors, to avoid overloading
  memory-constrained Komga servers.
- **More robust downloads**: downloads go to a temporary file and only replace an existing copy once complete and
  size-checked; Android downloads wait for a network connection and retry network failures
  (one notification per book, cleared once the retry succeeds).
- **Downloads screen** (Settings > Downloads & offline): everything downloading, waiting (e.g. for Wi-Fi), failed or done
  this session, with cancel, retry for failed or cancelled downloads, and clear.
- **Download location picker** (Android): opens in Documents, explains which folders Android won't allow, and
  cancelling it no longer leaves "Change location" unresponsive.
- **Storage overview** (Settings > Downloads & offline): space used by downloads in total and per series, with **Free
  up space**
  to delete the downloaded books you've already read (they stay on the server), per series or all at once.
- **No self-updates**: upstream's updater (the startup check, Settings > Updates, downloading and installing new
  APKs from the official Komelia releases) is removed, along with the `REQUEST_INSTALL_PACKAGES` permission it needed,
  so the app no longer appears under Android's "Install unknown apps". Updates come from the store the app was
  installed from (F-Droid, Google Play). The download helper stays for the upscaling models; the old update settings
  stay in the database, unused.
- **License in the app**: Settings > Advanced > About shows the Apache License 2.0 in full and credits Komelia by
  Snd-R with a link to it.
- **Open-source licenses** (Settings > Advanced > About): every piece of other people's software the app ships,
  each with its full license text:
  - the native image and system libraries (libvips, GLib, libheif and the rest), with their versions and a link to
    the exact source commit, as the LGPL asks; hand-kept in
    `komelia-ui/src/commonMain/composeResources/files/licenses/notices.json` with the license files beside it, taken
    from the `third_party` submodules (the pins are unchanged since upstream 0.20.0, which built the shipped binaries);
  - the Kotlin and Android libraries, generated by the AboutLibraries Gradle plugin: `aboutlibraries.json` (Android)
    and `aboutlibraries-desktop.json` (desktop). After changing dependencies run
    `./gradlew :komelia-app:androidApp:exportLibraryDefinitionsRelease :komelia-app:desktopApp:exportLibraryDefinitions`;
  - the two EPUB readers and the npm packages actually inside each bundle, written by their build
    (`komelia-epub-reader/bundled-licenses.mjs`, a small Vite plugin);
  - the bundled typefaces (moved here from the License page).
  MIT and BSD libraries whose generated text is only a template get their own license file with the real copyright
  line. `OpenSourceLicensesTest` fails when a listed file is missing or a library has only a template text.
- **Experimental settings** (Settings > Advanced): features being tried out, off by default. Their switches
  show once "Enable experimental features" (Settings > Advanced, off; app V50, on where one is already in use) is on;
  turning it off turns them all off.
- **Keep next books downloaded** (experimental, off by default; Settings > Advanced): a per-series switch on the series
  page keeps the next unfinished books (2 by
  default, 1-5 chosen per series on its page) downloaded automatically as you read, refreshed when you
  turn it on, when the app connects and when reading progress changes. Nothing is deleted automatically.
- **Wi-Fi-only downloads** (Android, on by default): downloads wait for Wi-Fi instead of using mobile data; turn it
  off under Settings > Downloads & offline. Library and series
  folders include the Komga id (e.g. `Series Name [0S0FQR6A2ZWK9]`) so different series with the same name never
  overwrite each other's files; re-downloading a book stored under the old layout moves it to the new folder.
- **Outdated download check** (optional, off by default): when opening a downloaded book that is older than the
  server's version, offers to download the update or open the downloaded copy, also when the reader moves on to
  the next book.
- **Unavailable books shown offline**: when a book is downloaded, the other books of its series are stored too (cover,
  metadata and read progress, no file). Where such a book is shown it has a grey overlay over the cover and a "Not
  available offline" caption and can't be
  opened; next/previous book skips them. (Offline book lists leave them out since; see "Offline, book lists hold only
  downloads".) Deleting a download keeps the
  book listed as unavailable while the series has other downloads; deleting a series' last download removes the
  series from offline mode entirely (no empty series left behind). Series downloaded before this existed are
  filled in automatically the next time the app syncs online, and a partly downloaded series refreshes its list
  whenever its page is opened online.
- **Series download buttons**: the series page shows how many books are downloaded ("2 of 12 downloaded") with
  **Download series**, **Download unread** (only the books you haven't finished) and
  **Delete downloaded series**, as buttons at first, now in the Download icon's menu; the series actions menu uses the
  same names. Also shown under the MangaBaka-style series header.
- **Show/hide password** toggle (eye icon) on the Komga login screen.
- **Login screen in the welcome page's style**: the Komalilly mark, a "Sign in to Komga" heading and a line of
  explanation, then the form in one rounded card (server address with the plain HTTP hint right under it, the
  "Allow plain HTTP" switch in a tinted box, username, password, a full-width "Log in" button). "Back" (to the
  welcome page) and "Read downloads offline" are links under the card; on wide screens the heading sits beside it.
- **Nicer dropdowns everywhere** (filters, Settings, library and user editing): fields are rounded (following the
  Corners setting) and outlined; menus are rounded cards and the current choice is highlighted with a tick. Filter
  fields show their choices as small chips with "+N" for the rest (excluded tags struck through in red) instead of
  a cut-off comma list, and a filter that is in use gets the accent outline. Three or more years in a row show as
  one range ("2012 – 2014"). Menus where several things can be picked end with Clear and Done, and the Filters
  sheet's heading has "Reset all (N)" while filters are on (it replaces the Reset button at the bottom). The sort
  menu above Browse uses the same highlighted rows.
- **Next up card**: the end-of-book page in the paged and panel readers shows the next book's cover, whether it's
  on the device (tablet icon) or streamed (cloud), and a one-tap **Continue** button.
- **Welcome screen**: with no saved login (first launch, or after logging out of the last account) the app opens on
  a short welcome page with **Connect to a server**, **Use offline** (when books are downloaded) and a "What's Komga?"
  link, instead of going straight to the login form.
- **New Home**: a Continue reading card on top with your most recent unfinished book, whether it's on
  this device or streams, its page, Continue and Book details, and the next three books of its series. Below it each
  Home filter is a shelf you scroll sideways at your card width; See all opens it as a full grid with a back arrow.
  The opened shelf's header keeps every button at full size (the title shortens instead; tablet portrait puts the
  chips and Customize on a second row) and no longer repeats the shelf's name above the grid.
  Step 2: an **Everything / On this device** switch next to the title (hidden offline and on the web, where
  there's nothing to switch). On this device keeps only downloaded books and series with downloads, puts your most
  recent downloaded book on the card, greys up-next books that aren't downloaded ("Not on this device") and adds a
  **Downloaded, not started** shelf.
  Step 3: **Customize** opens a sheet listing the shelves: turn each on or off (a turned-off filter is kept, just
  not shown or loaded) and drag them into order; Continue reading stays first. "Edit or add filters…" opens the
  full filter editor, which keeps the on/off choice.
- **Move downloads with the storage location** (Settings > Downloads & offline, on by default): changing the
  location (or Reset to internal) moves every downloaded book into the same server / library / series folders there,
  one at a time: copied, saved with its new path, then removed from the old place, so a failure leaves that book
  readable where it was. It runs in the background (leaving Settings doesn't stop it) with "Moving downloads: 3 of
  17" and a bar under the buttons. Off: books stay put and only new downloads go to the new folder. The page no
  longer repeats the download list at its bottom (the Downloads screen at its top shows it).
- **Waiting for Wi-Fi notice** (Android): starting a download on mobile data while Download over Wi-Fi only is on
  shows why it's waiting and how to change it; **Open setting** goes straight to Settings > Downloads & offline, where
  the switch pulses three times. Shown at most once a minute, so queuing a whole series asks once.
- **Fix: offline Browse > Series was empty**: the offline database read true/false conditions backwards (an
  upstream bug), so "not deleted", which hiding unavailable books adds, matched nothing, and oneshot filters were
  flipped. Offline series, books and Home shelves now list what's downloaded.
- **Headings in their own typeface**: screen titles, book and series names and shelf titles use the heading
  typeface (Literata by default, first Bricolage Grotesque; bundled, SIL Open Font License; the licences follow the
  app's on the Licence page); everything else stays Roboto.
- **Sizes per screen** (Text size: Automatic): phones as designed; tablets grow body text a little and headings more
  (portrait +6% / +12%, landscape +10% / +20%); desktop grows headings 10%. Small, Medium and Large set the body size
  and keep the screen's heading proportion. Home, Browse, the series page, the book page, Search, the Collections and
  Read lists tabs and the collection and read list pages use page margins that grow with the screen (16 / 24 / 32dp)
  and Browse's 15dp gaps between covers, and long text (a read list's summary too) keeps a reading width.
- **Series page laid out for the screen**: the series name is a heading beside a rounded cover; on wide screens the
  description keeps a reading width (about 70 characters a line) with publisher, genres and people in a column beside
  it; tablet portrait puts the details below; phones show a smaller cover beside the name with buttons and description
  full width. Page margins follow the screen. The books section has only the Sort & filter button (the duplicate
  Ascending / Read status dropdowns on wide screens are gone).
  The book page follows the same rules: title as a heading beside the cover, description at reading width with the
  credits and file details beside it on wide screens, everything stacked on phones.
- **Rounded covers**: covers are rounded on all four corners (10dp) and sit slightly above the page with a soft
  shadow (they were rounded only at the top).
- **Cover badges one size**: the downloaded tablet, the download count, the read tick, the unread count and the
  quick-read button on covers are all the same 30dp, so the two top corners of a cover match.
- Build fixes for Android and web targets.
- **Own name and app ID**: the fork is called Komalilly and installs as `app.komalilly` (it was "Komelia Fork",
  `io.github.snd_r.komelia.fork`), so it sits beside upstream Komelia instead of replacing it. The desktop installer
  has its own identity too. Data doesn't carry over from the old fork install: sign in and download again. Its icon is a
  closed lily bud on its stem with one leaf, cut out of a white disc; the welcome screen shows the same mark in the
  accent colour; Settings > Advanced shows it at the end of the About line.
- **Automatic debug builds**: a Gitea Actions workflow (`.gitea/workflows/android-debug.yml`) builds debug APKs
  (standalone and F-Droid) on every push to `main`, in a CI image with the JDK, Node and Android SDK
  (`.gitea/ci/Dockerfile`). The
  prebuilt native libraries come from a package on the same Gitea server, since they aren't in git.
- **Linter, run on every push**: detekt (`./gradlew detekt`, rules in `config/detekt/detekt.yml`) checks all of the
  app's own Kotlin before the tests. The findings that were already there when it was added (mostly upstream code)
  are recorded in `config/detekt/baseline.xml` and don't fail the build; a new one does. It also enforces a fork
  rule: screens must use the fork's `Button` wrappers, not Material's. `./gradlew detektBaseline` re-records the
  baseline. Every file was cleaned up, upstream ones included (738 findings at the start, none now): long lines are
  wrapped where a reader would pause (named values instead of tangled one-liners), Ktor wildcard imports are
  explicit, and small rules (empty constructors, constants, a stray `printStackTrace`) are fixed. Unused
  parameters that were leftovers are gone (Appearance's copies of two Library & browsing switches, the unused
  "dim read books" flag); the ones the linter can't see used (inside `js("...")` code on the web) or that belong to
  offline actions not implemented yet (`TODO()` stubs) are suppressed per file with the reason. Empty overrides are
  allowed (a no-op on purpose); the three empty web-only functions say why they're empty. Names follow Kotlin's
  conventions: constants are UPPER_SNAKE, grid-building helpers that aren't composables start lower-case
  (`seriesBooksContent`), files are named after their one class (or the class moved into its own file:
  `HomeHero`, `SettingsSection`, `SettingsHighlight`), and the Chrome API bindings sit in folders matching their
  packages. Error handling: catching broadly is allowed at the app's boundaries (network, files, background jobs,
  user actions) as long as the error is logged or reported and coroutine cancellation passes through; all 54 such
  catches were checked and three that treated cancellation as an ordinary error were fixed. Fallbacks that drop an
  exception on purpose name it `ignored`. Early-exit guard clauses and simple `when` tables no longer count
  against a function; a few `continue`s at the top of a loop and up to four returns are allowed (they read
  better than nested ifs); long conditions got named values (`clickedOutside`, `canRead`, `nothingOnDevice`).
  The dependency-wiring functions and `ViewModelFactory` are long by nature and say so. The last 37, long or complex
  functions, were restructured during the debugging pass (see "Linter baseline empty").
- **Fewer database and server calls**: the download badges on series covers used to re-count by walking every
  series (about 600 queries with the Komga copy, after every finished download or Komga change); they now read the
  downloaded books in one query (`findAllDownloaded`). Settings > Storage used the same walk plus one server request
  per downloaded book; it now asks once per series. The book grid and list, Home's "See all", search results,
  collections and read lists keep their items by id, so a list that changes only redraws what changed. (Covers: see
  "Covers when the server is down, and a bigger cover cache".)
- **Unit tests, run on every push**: the same workflow runs the fork's JVM unit tests before it builds the APK, and a
  failing test stops the build (the test reports are kept as an artifact). They cover where a book's pages come
  from when downloaded copies are preferred and the fall-back to the server (`LocalFirstBookApiTest`), the server
  heartbeat on a virtual clock: retry phase, server-down, offline pings, the "Go online" check
  (`ServerHeartbeatTest`, `HeartbeatTrackerTest`), moving downloads to a new location (`DownloadsMoverTest`), safe
  download files (`DownloadTargetTest`), hidden unavailable books (`HideDeletedTest`), offline PDF pages
  (`PdfBoxExtractorTest`), palette contrast (`ThemeContrastTest`) and the "Go online" steps: stays offline with a
  notice when the server is silent, quietly when it was the automatic return, a second tap while checking is
  ignored (`GoOnlineTest`). Run them locally with
  `./gradlew :komelia-domain:core:jvmTest :komelia-domain:offline:jvmTest :komelia-ui:jvmTest
  :komelia-infra:database:sqlite:jvmTest`.
- **Small fixes without an entry of their own**: offline, the author filter by library stopped with a database error and
  the book count was always 1; after going offline and back, Browse kept listing only the downloads; the hue slider
  recolours the app while it's dragged; Browse says "Nothing matches" when search and filters find nothing, and the A–Z
  strip hides then; Home reloads when its library changes; the Read button's colours match (it was dark on dark).
- **CI on `main`, with graphics libraries**: two tests that draw pieces of screen need libGL, which the CI image lacked,
  so every run failed until a step installed it.
- **Signing keys, password files and crash dumps are ignored by git**, so they can't be committed by mistake.
- **Integration tests**: downloads and sync run end to end against a real SQLite database (created by the real
  migrations) and a small fake Komga server over HTTP (`komelia-infra/database/sqlite/src/jvmTest`). They check
  that a finished download is on disk and readable offline, that a dropped connection or a failed import leaves
  neither a partial file nor a book that claims to be downloaded, that a failed re-download keeps the working
  copy, what deleting does, and that the sign-in sync keeps books that are gone from the server
  (`DownloadIntegrationTest`, `SyncIntegrationTest`). The download queue works through every queued book, one
  that fails doesn't hold up the rest, the same book queued twice is fetched once, and a download cut short by the
  app closing carries on at the next start (`DownloadQueueTest`). Reading progress made offline goes up at the next
  sign-in, finished books as read, without overwriting newer progress on the server (`ReadProgressSyncTest`).
  `DatabaseSetupTest` checks that every migration file is
  registered, a new install's defaults, and that changed settings survive a restart.
- **Sync keeps working after a failed sync**: a server error or lost connection during the sign-in sync used to stop
  all syncing until the app was restarted, so read progress made offline wasn't sent back. The failure is now
  logged (also in the offline log) and the next sign-in syncs again.
- **Offline progress that failed to go up is sent again**: if sending a book's offline reading progress failed
  (server error, connection lost), the next sync only looked at progress changed after that failed attempt, so it
  never reached the server unless the book was read again. The sync now only moves on when everything went up.
- **Going back online by itself can't crash at start-up**: the automatic return could run before the main screen
  had set up its navigation and stop with "navigator is not initialized"; it now waits for it. The Go online steps
  live in `GoOnline.kt`.
- **Named Komalilly in the build too**: the Gradle project is "Komalilly" (`settings.gradle.kts`; it was "Komelia"),
  matching the desktop installer. Module folders (`komelia-*`), the `snd.komelia` code package, Gradle task names and
  Docker image names keep their Komelia names; users never see them. The CI reads its build image from the Gitea
  repository variable `CI_IMAGE` instead of naming a server.
- **Build warnings looked at**: one deprecated Gradle call replaced with its direct equivalent
  (`configurations.create` in `komelia-infra/database/sqlite/build.gradle.kts`). The "internal Kotlin property"
  warning stays on purpose: Komelia's `enableUnsafeOptimizationsForMultiplatform` switch keeps rebuilds after an edit
  fast (2 s instead of 29 s for the UI module), and `gradle.properties` now says so.
- **Deprecated calls replaced** (a clean rebuild of every module showed 8 in our code): the four bottom sheets use
  `rememberExpandedSheetState()` (`SheetState.kt`, on Material's `rememberBottomSheetState`; same full-height sheet),
  the book download loop reads with `readBuffer` instead of `readRemaining`, and `TagsRowTest` uses the v2
  `runComposeUiTest`. Left as they are: copying an error's details uses the old clipboard API (the new one needs
  separate code for Android, desktop and web); the Komf browser extension's live-events session (Komf is set aside);
  a deprecation inside the Android Gradle plugin and two in the `compose-sonner` submodule (not our code).
- **Covers when the server is down, and a bigger cover cache**: covers are kept by the HTTP client's disk cache;
  Komga marks them "check before reusing" (each cover shown asks "changed?" and gets a short "no" when it hasn't).
  Komga's "must-revalidate" is dropped from cover answers before they're saved, and when the server doesn't answer
  (or answers 5xx) a cover is taken from the cache alone (`SavedCoverFallback.kt`), so cards keep their covers;
  everything else still fails as before so the app notices the server is down. Offline (where a server that is
  down sends the app), a Komga series or book that isn't downloaded takes its saved cover from the cache too
  (`SavedCovers.kt`, a client that asks the cache only and never the network), so greyed-out cards keep their
  covers. Covers saved before this change are used offline once they've been shown online again. Settings › Downloads &
  offline ›
  "Keep more covers" (off by default, V43) makes the cache 256 MB instead of 64 MB from the next start. Coil's own
  disk cache is gone: our fetchers hand Coil decoded images, so it was never written, only cleared at every start.
- **A cover changed on the server shows at once**: the series page header, Browse cards, collections and read lists
  now redraw when Komga reports a new or removed cover, without leaving the screen. Three things stood in the way:
  each cover re-asked with an identical request, which changes nothing, so the image is now started afresh
  (`BookThumbnail.kt`, `SeriesThumbnail.kt`, `CollectionThumbnail.kt`, `ReadListThumbnail.kt`); a book's new cover
  didn't drop its series' cover from memory, though a series without its own shows its first book's
  (`ManagedKomgaEvents.kt`); and collection and read-list cover events from a server that isn't the one shown were
  filtered out (`isAboutItems` in `AppModule.kt`). Komga also sends those two kinds of cover with a second header,
  "max-age=3600", which let the old one be reused for an hour, restarts included; covers are now saved with
  "max-age=0" alone, so they're checked with the server every time like the others (`savedCoverCacheControl`).
- **A downloaded book stays readable when Komga loses it.** While Komga marks it "Unavailable" (its file gone, the
  trash not yet emptied), the book page now offers Read, reading the downloaded file even without "Prefer downloaded
  copies", and no longer offers to download it again (`BookScreenContent.kt`, `LocalFirstBookApi.kt`). Once the trash
  is emptied, the book's details, cover, previous/next book and progress come from the device instead of asking Komga,
  which only answered "not found" (or an error, for previous/next), so Read ended at "This isn't on the server any
  more"; progress is kept on the device alone (`LocalFirstBookApi.kt`). Its series, also gone from Komga, opens from
  the device's copy, with its cover, marked Unavailable, and lists the books still downloaded here
  (`LocalFirstSeriesApi.kt`, `SeriesBooksState.kt`; `getDownloadedBookList` asks that server's own downloads when
  Komga lists none, as the shown server's account can't see another server's libraries). A cover Komga answers with
  "not found" keeps the copy saved before, and error answers are never saved over a cover (`SavedCoverFallback.kt`).
  Tested on the 7-inch emulator with a second server: Unavailable, then deleted, then read and opened by series.
- **Find details, step 1: sources and settings.** A new module
  (`komelia-domain/finder`) asks AniList, MangaUpdates and ComicVine for series, all at once; one that is down,
  slow or refusing never holds up the others. Each request waits its turn under the source's limits
  (`RequestGate`: AniList 25 a minute, MangaUpdates 30, ComicVine 180 an hour, at least 1-1.5 s apart), gives up
  after 15 s, and every failure becomes a plain reason: no connection (a Wi-Fi login page counts as one), timed out,
  too many requests (a short wait is waited out once), key refused, server trouble, or an answer the app doesn't
  understand. Answers are kept in memory for a day. The ComicVine key is kept with the sign-in cookie (new named
  secrets in `SecretsRepository`) and never appears in a log or error message. Settings › Find details (off by
  default, V44): the switch, the three sources, the ComicVine key (saved, then checked with ComicVine at once),
  "What is this?" and "How do I get a key?" dialogs, and what gets sent. Not on the web app.
- **Find details, step 2: search and matching.** `DetailsSearch` finds
  the right series strongest clues first: a link pasted into the search box, or links on the series and in its
  books (AniList, MangaUpdates, ComicVine series or issue), fetch that exact entry. Otherwise the name is cleaned
  (`SeriesNames`: "(2012)", "[Digital]", "Vol. 3", "v01-v12", "#1-12", TPB/Omnibus out, "Walking Dead, The" turned
  round; the year and "collected edition" kept as clues), searched on every source switched on, and, when nothing
  is a good match, the main title and the other names are tried (three searches at most). `MatchScorer` scores
  each result with reasons: title both ways (and the part before a subtitle), year, how many issues or volumes,
  publisher, writer, format (fan works and novels where they don't fit lose points), and editions in other
  languages; manga on ComicVine (when AniList and MangaUpdates both list it) ranks below those two. "Good match"
  only for the same title, nothing contradicting it, and clearly ahead (the same series on another source isn't a
  rival). Measured on real answers from all three sources for 32 cases, recorded 26 November (no key in them):
  the right series first in 31 of 31, no wrong "good match".
- **Find details, step 3: the Find details sheet.** "Find details…" is
  always in the series menu (not on the web app). While Find details is off it explains what it does and offers a
  "Turn on Find details" switch, Back, or Set up in Settings (every source starts off; see below). The
  sheet searches with the series' clues (its name, links and first book) and lists the results with their
  reasons ("same title", "12 of 12 volumes", "probably another edition"), "Good match", "Maybe" or "Already
  linked", a plain line for each source that failed, and an "Open on …" link back to the source. Choosing one
  fetches its full details (`SeriesDetails`: summary as plain text, status, publisher (the English edition's
  first), genres, best-ranked or most-voted tags, volume count, reading direction, cover, creators without
  translators) and compares them field by field: only empty fields are ticked to start with, locked fields are
  kept, fields already the same say so.
- **Find details, step 4: saving on local series, with undo.** Save takes
  the ticked fields through the normal edit path (so they're edits, kept in `.komalilly/series.json` and Mylar's
  `series.json`) and the cover into `.komalilly/cover.jpg|png|webp` and the app (`LocalSeriesDetails`). Before
  anything changes, what the series had is written to `.komalilly/find-details-undo.json`; if anything fails after
  that, what was done is put back and the undo copy removed, so a missing folder, a full card or a failed cover
  download leaves the series exactly as it was, with a plain message. Undo goes back one save, also after a restart
  or a reinstall: the sheet shows "Last saved from AniList on 26 Nov 2026 · Undo", and asks first when a saved field
  was changed since or a book file was replaced. A reinstall takes the saved cover back in (the scanner reads
  `.komalilly/cover.*`). Book fingerprints (SHA-256 with size and date) are worked out in the background after a
  save, read in 64 KB pieces, kept in each book's `.komalilly/<book>.json` and taken back after a reinstall without
  reading the file again. While the sheet is open the series page behind it shows the ticked fields and cover live;
  only Save keeps them. A cover the app changes itself now drops the cached image, so it shows at once.
- **Find details: Restore default, sensitive results.** Besides Undo (one save back),
  "Restore default" puts a local series back to how it was before Find details first changed it, however many saves
  came after: the first save keeps `.komalilly/find-details-original.json` (every field and which cover the series
  had), later saves add the fields they change, and restoring puts those back, removes Find details' covers and
  drops both copies (asks first, listing the fields). Undoing the first save leaves nothing to restore. Settings ›
  Find details › "Show sensitive results" (off by default, V45): results AniList marks as adult, or MangaUpdates
  files under Adult, Hentai or Smut ("Mature" alone doesn't count), are left out of searches; a pasted link still
  finds its series.
- **Edit dialogs check what's typed.** The book release date is
  chosen in a calendar (with a clear button) instead of typed, which could break saving. Title, number, sort title
  and link labels can't be left empty; the sort number must be a number (clearing it no longer silently keeps the
  old one); an ISBN needs a correct check digit; language must be a code such as en or zh-Hant; age rating 0 or
  more; total books 1 or more; links need a web address. Each problem shows under its field and Save stays off
  until it's fixed (book, series, one-shot and series bulk edit dialogs; `MetadataChecks`).
- **Find details, step 5: saving on Komga series, with undo and restore.** For admins
  while online (otherwise the sheet says why Save is off). `KomgaSeriesDetails` reads the series fresh first: if
  someone changed it on the server since the comparison was made, nothing is written and the comparison is redone
  from the server's version. Then the undo copy is kept on this device (new table `FindDetailsCopies`, V46, per
  server and series), the cover is uploaded and the ticked fields written, each locked so a Komga refresh doesn't
  replace them. A failure puts back what was done (only what actually differs on the server); if the server stops
  answering even for that, the save is reported as partly done and the undo copy kept, so Undo puts it right once
  the server is back. Undo selects the old cover again and removes the uploaded one; Restore default (before Find
  details) removes every cover Find details uploaded. Local and Komga saving share one `DetailsSaver` interface and
  `DetailsSaveProblem`. Also: fields Find details locked itself can be replaced by a later Find details save
  (unticked to start; the user's own locks stay protected), and "[words](https://…)" links in summaries become
  just the words.
- **Find details, step 6: the test run.** Fixes from it: the ComicVine key
  can only be pasted and checked while Find details (and ComicVine) are on, since checking sends it to ComicVine;
  a cover that can't be fetched (dead link, login page, too big, too slow) is left out with a note and everything
  else is still saved, as planned (only a lone cover stops the save); Undo and Restore default on a Komga series
  wait for the server and an admin, as saving does (offline, the app reads the downloaded copy, so going ahead
  would have changed the wrong place). New tests for every situation in the plan's network and file list: the
  cover downloads, a 403 from Komga, undo with the server down, two saves at once (Komga and local), accents,
  Japanese and emoji read back after a reinstall, a rescan right after saving, a save stopped right after the undo
  copy was written, and the comparison's locks (yours kept, Find details' own replaceable). When no source could be
  reached, the sheet no longer adds "Nothing found, try another name" under the sources' own messages. Real
  searches for 40 series of a real library (all three sources): 32 right first, 2 more one down (the collected edition),
  no wrong "good match"; the misses are series named only "Volume 01 (year)" and a misspelt title.
- **Find details: series named only by their volume.** A series whose name is only "Volume 01 (2014)" (a folder
  inside the series' own folder, as Komga makes them) is searched by the folder it sits in ("Invincible"), from
  Komga paths, desktop paths and Android document addresses alike (`SeriesNames.searchNames`, `parentFolder`); the
  bare "Volume" left after cleaning isn't searched. All 13 such series of that library now find the right
  series first (9 as a good match).
- **Browse search kept when the server comes and goes.** Browse keeps its state per source (the server, or the
  downloads while it's unreachable), so switching made a fresh one without the search: the box still said "Saga"
  but every series was listed. The search is now handed to the new one too (`LibraryScreen`).
- **Find details: covers Komga won't take, and save errors you can see.** Saving Blade Runner 2019 with its cover
  seemed to do nothing on a tablet: Komga answered "413 Maximum upload size exceeded" to the full-size ComicVine
  cover, the save was put back as it should be, but the app called it "the server didn't answer" and showed it
  under the comparison, scrolled out of sight. Now ComicVine covers come in the large size (`super_url`, about
  1000 px tall) rather than the multi-MB original; a cover Komga still turns down as too big is left out with a
  note and everything else is saved; any other error answer from Komga says the server turned the change down (with
  its code) instead of "didn't answer", and what Komga said goes to the log (`DetailsSaveProblem.Refused`); and a
  failed save is shown right above the Save button, where it can't be scrolled away.
- **Find details, book by book (Part B, step 7).** After choosing a ComicVine match for a series, a **Books** tab
  lists the series' books, each with the entry it matches (good or maybe, and why) and a tick box; "Pick another…"
  chooses by hand or "None of these". Books that look like collected editions ("Volume 2", long) are matched to
  ComicVine's collected editions, each a one-issue entry of its own ("Blade Runner 2019: Los Angeles"), by subtitle;
  a link switches to single issues. A book's comparison shows its summary, release date, writers and artists (in
  Komga's roles), a link to the issue, the title (unticked) and the cover, main or a variant. One Save writes all
  ticked books (only fields a book has empty, unless ticked by hand; numbers and file names never), one Undo puts
  them all back, also after a reinstall for local libraries (`.komalilly/find-details-books-undo.json`; Komga's copy
  stays on the device). A book's own menu has "Find details…" too, for just that book, matched within the entry its
  series is linked to. ComicVine's hourly count is shown ("4 of 180 lookups used this hour", and when none is left
  "Next lookups in 14:32") and kept across restarts. Only ComicVine knows books one by one; AniList and MangaUpdates
  stop at the series. (`BookFinder`, `BookMatching`, `BookDetailsSaver`, `FindDetailsBooks`.)
- **Local books can take a chosen cover.** A local library book's cover can now be uploaded, chosen and removed
  (these were stubs that refused, so a Find details save with a cover on a local book failed and was put back). The
  chosen cover is also kept next to the book as `.komalilly/<book file>.cover.jpg` and taken back in after a
  reinstall; removing it (Undo) shows the page cover again. Downloaded Komga books still refuse offline: their
  covers belong to the server.
- **Find details for a whole library (Part B, step 8).** A local library's card in Accounts & libraries has a
  **Find details** button (a folder of libraries: a search icon on each library's line), and a Komga library's menu
  has "Find details for this library…" (the menu now opens whenever Find details is on, with Komga's own tools still
  following "Hide Komga edit and library tools"). It asks which series (only those with no summary yet, or all) and
  whether to do their books too (ComicVine only), with an estimate from ComicVine's hourly allowance, then looks the
  series up one at a time in the background, keeps going while the app is used and picks up after a restart. The
  list sorts them into Good (ticked), Maybe and None; one Save writes every ticked series' empty fields (no covers)
  and, when asked, their well-matched books, and one Undo puts them all back. Nothing is saved until Save. If the
  library's series can't be counted, the window says so with Try again. (`FindDetailsRun`, `FindDetailsRunDialog`.)
- **Find details: a book's own Undo, and earlier book saves no longer lose theirs.** A book's own "Find details…"
  opened straight on its comparison, where there was no Undo, so a book that had been given details (from the
  series' Books tab or its own menu) couldn't be put back from there. It now shows "This book has details saved by
  Find details." with an Undo that puts back just that book; the series' Books tab still has Undo for all of them.
  Saving books also used to replace the series' book undo copy, so saving one book threw away the undo of books saved
  before it; saves now add to the copy (a book saved twice goes back to what it had before the first save), and a
  failed save puts back only its own books, leaving the earlier undo as it was. Komga books' undo copies stay on the
  device that saved them. (`BookDetailsSaver.undoBook`.)
- **Find details: a series' books and its Undo, tidied up.** Found trying a series save with its books: the
  series' Undo put back only the series, taking away the ComicVine link its books were matched by, so their own
  Undo could no longer be reached; it now puts the books back too (books first; if they can't be, the series is
  left alone, with the books keeping their undo; `BookDetailsSaver.undoWithSeries`, tested), and its line says so
  ("…, with 4 books."). Restore default does the same. In the Books tab, a book that
  already has details from Find details says so and starts unticked, so "Save books (5)" no longer counts books it
  wouldn't change. In a book's comparison, the fields Find details locked itself can be replaced again (as for
  series), instead of showing "Locked: kept as it is". A book's own window says "Save", is greyed out when nothing
  ticked would change, and its saved message is about the one book. A matched issue's date is now the date that
  would be saved (ComicVine's on-sale date, not the cover's month).
- **Find details: Komga's Undo is said to stay with the app.** After a save on a Komga series, its books, one book
  or a library run, the window says that Komga's Undo is kept in the app on this device, so uninstalling or
  reinstalling the app loses it (a local library's Undo is kept next to its books and survives). Also fixed: after a
  book was put back, Save stayed greyed out in its own window, and a book left unticked on the Books tab couldn't be
  saved from its own window.
- **Find details: Undo ends the job.** After Undo (or Restore default) the window went back to the comparison with
  Save ready, which looked like a step still to do and would have written back what had just been put back. It now
  stops on "Put back as it was…" (series), "The books are back as they were." or "This book is back as it was.", with
  Done to close and a smaller "Look again" for choosing again. The library run's list does the same: after its Undo
  the series put back are unticked and the buttons are Look again and Done, not Save.
- **Find details: a book finds its own entry when its series has none.** A book's own "Find details…" used to say
  "find details for the series first" when its series had no ComicVine link, a dead end for an event collected as one
  series ("Swords of Sorrow - The Complete Saga" is the main 6-issue series plus several mini-series and
  one-shots, each its own ComicVine entry). It now explains that and searches ComicVine for the book's own entry,
  from its title ("…Dejah Thoris and Irene Adler 1 of Three" searches that entry for issue 1; a one-shot is issue 1).
  Picking an entry opens the book's comparison as usual (Back to results, Save, Undo). A linked series works as
  before. (`BookNames`, `FindDetailsBookSearch`; the search can now ask only the sources that know books.)
- **Find details: a series whose books are each their own entry.** For an event or saga collected as one series
  ("Swords of Sorrow - The Complete Saga": the main series plus mini-series and one-shots), the series window
  has "Each book is its own ComicVine entry (an event or collected saga) ›" above the search. It looks each book up
  by its title and matches it in the entry that has exactly its name (without its issue number, "&" and "and" alike,
  and a word that only says what kind of issue it is, such as "Special", "One-Shot" or "Annual", left out). That entry
  with the same issue number counts as Good and is ticked; otherwise Maybe. The list is the usual Books tab: each row
  says which entry and issue it matched, "Pick another…" searches for that book's entry by hand and comes back to
  the list, one Save and one Undo for all. On Swords of Sorrow: 21 books, 20 Good first time, the last picked by
  hand ("Pantha and Jane Porter One Shot" is ComicVine's "…Special"). The rules know no particular series
  (`OwnEntryMatching`, tested with made-up names).
- **Find details: collected editions say what they cost.** Under the switch between collected editions and single
  issues on the Books tab, a note says collected editions use more ComicVine lookups: 2 for each book compared or
  saved against 1 for a single issue, with the number for the books listed and ComicVine's hourly allowance.
- **Find details: every source starts off.** Turning Find details on no longer switches on AniList, MangaUpdates
  and ComicVine with it: each is turned on by hand in Settings › Find details. Installs that never turned
  Find details on lose the old defaults (`V47__find_details_sources_off.sql`); ones that did keep the sources chosen.
  While it's on with no source chosen, "Find details…" says "Choose where to look" with Set up in Settings, rather than
  a search that can't find anything; the library run does the same. Settings already said "On · no sources chosen".
- **Find details, the last pieces before merging.** A library run now picks up after a restart as soon as the app
  starts (Find details ready, signed in and online), not only once its window is opened again. "Each book is its own
  entry" waits when ComicVine's hour is used up ("…carries on by itself when the next one is free") and goes on with
  the same book, instead of calling the rest "no match"; any other failure is said on that book's row, in red. In
  the run's list every series has "Look at it…", which opens its own Find details window (pick another match,
  compare, save or undo there) and looks it up again when you come back. Series chosen by long-press in Browse have
  "Find details" in the selection bar's More menu: the same run over just those ("All the chosen series"). A series
  whose books look like several entries (an event or saga; the rule is general and tested) says so in the run's list
  and points to "Each book is its own ComicVine entry". The help page and Settings now describe books, whole
  libraries, long-press, events and sagas, sources switched on one by one, and where Undo is kept. Also: the selection
  bar's More menu now closes when its action opens. (A run saves details, not covers.)
- **Find details: ComicVine's "rate limit exceeded" code is always read as such.** ComicVine's code 107 now means
  "wait" whatever HTTP status comes with it (with an ordinary OK it was reported as an unexpected answer). ComicVine
  doesn't say for how long, so lookups pause a minute and then follow the app's own count of the hour.
- **Several servers, step 1: names, colours and kept sign-ins.** Offline
  migration V15 adds a name and colour for each Komga server, folder of libraries and single local library, and which
  servers a sign-in is kept for (`SavedServers`). Names and colours are only ever set on their own (`setLook`,
  `setColour`, `setGroupLook`), so the saves that downloads and scans make all the time can't undo them; with none
  chosen the address or folder name shows, with a colour worked out from the id. On Android each server's sign-in is
  now kept under its address (one cookie was kept for the whole device; it moves to the server signed in to at the
  first start), and an API key is kept too (it was forgotten). After signing in to a server by hand for the first
  time, "Name this server" offers a flower name and a colour like it: keep it, "Spin again", or "Name it yourself".
  Adding a local library offers the same in its sheet ("Name it yourself" starts with the folder's name; a folder of
  libraries gets the name, its libraries keep their folder names). Tests: `NamesAndColoursTest`, `FlowersTest`.
- **Several servers, step 1: switching between servers, and the cards in their colours.** Settings ›
  Accounts & libraries keeps every server signed in to: the one shown has "Showing now", each other one a card with
  "Switch to …" (its kept sign-in, no password; the sign-in screen signs in with it as at start-up, so a server that
  doesn't answer is said there, with going offline when it has downloads), Name & colour and Log out (forgets that
  server's sign-in on this device). "+ Add" offers "Another Komga server": the sign-in form, empty, while the server
  shown stays signed in (Back returns to it). Every Komga server, folder of libraries and library added on its own
  has a circle in its colour and "Name & colour" (for a single library it replaces Rename; a library inside a folder
  keeps its rename button); each library line has a ring in its owner's colour, grey when switched off. Every switch,
  count, note and action the cards had stays. ("Showing now" and "Switch to …" went with step 7, which shows every
  server at once; step 2 replaced how sign-ins are kept.)
- **Several servers, step 1: where a book or series comes from.** A series' details and a book's
  details have a "From" field among the rest: a Komga one shows its server (a filled pill in its colour) and its
  library (outlined in the same colour); a local one "This device", then its folder of libraries and library, or the
  library added on its own. Only in the app: nothing is written to `.komalilly` files. The library menu marks every
  library with a dot in its owner's colour (filled for a library added on its own, a ring for one inside a server
  or a folder of libraries), shows the chosen one's mark on the library button, puts a folder of libraries'
  libraries together under its own pill, and heads the Komga libraries with the server's pill instead of "Komga".
- **Several servers, step 1: two fixes found with a second test server (Komga in Docker).** Switching to a server
  that doesn't answer goes offline as that server's account, and its library list showed the server before's
  libraries under the new server's name: the account and its server reached the list a moment late. The list now
  reads them from storage (`OfflineLibraryApi`). And online, "All libraries" read the Komga copy as the account last
  used offline, so after switching, Home showed the other server's new books: it now reads as the account signed in,
  and an account the device's data doesn't know yet sees only this device's libraries, never every server's. Tests:
  `NamesAndColoursTest` (both fail without the fix), `AllLibrariesTest` signs in like the app.
- **Two builds from one code base: F-Droid's leaves Find details out.** Find details asks online services that aren't
  free software, so with `snd.android.variant` = `fdroid` (upstream's setting) none of it is compiled: its code is in
  source folders of its own (`src/findDetails` in `komelia-ui` and `komelia-domain:core`, and the whole
  `komelia-domain:finder`), with stand-ins in `src/noFindDetails`; its entries and its settings aren't shown. The
  standalone and Play builds are as before. CI builds both and `.gitea/ci/check-builds.sh` fails the run if anything of
  Find details is in the F-Droid APK (or missing from the other). What its windows work with moved from
  `ViewModelFactory` to `FindDetailsModels`; its tests moved with it.
- **The library menu keeps one order, and "Use your other servers".** The library menu always lists Komga servers, then
  folders of libraries, then single local libraries, each A-Z; the server used last came first before, so the order
  changed with it. Signing in to a server again no longer lists "Continue with ..." for every other one (Back returns
  to them); logged out with nothing to open on, one button does for all of them.
- **Several servers, step 8: offline mode covers every server, and what the networking run found.** Offline (chosen,
  started without network, or no server answering) only the downloads of the server used last were listed; now those
  of every server signed in to are, in one list, with each book's progress kept for its own account and sent to its
  own server later (`OfflineTogether`, `OfflineOtherServers`). Reading offline as an account that was logged out of
  still shows only its downloads. The bar says "No server is answering" with several. A server's own pages (users,
  problem books, sign-in activity...) always ask that server; the shown one's Media analysis listed the device's copy of
  every server. Media analysis and its mark looked for books that are both unreadable and unsupported, so never
  listed any: either is enough now. A card's "N books downloaded" counted every known book while its server was down.
  "Still signed in on this device" no longer offers the server whose sign-in ran out. Spin again offers colours
  nothing else here has while there are any (Zinnia and Freesia came up in the same orange). Tests:
  `ServersAndLocalLibrariesTest` (8: two servers, two folders of libraries and two single libraries with servers going
  down, folders vanishing, scans and syncs at once), offline mode in `SeveralServersRoutingTest`, `FlowersTest`. Run
  on the tablet emulator with five Komga servers: several down at once, flapping, frozen, airplane mode, started
  without network, EDGE with 400-800 ms, killed mid-sync, Wi-Fi-only downloads, expired sign-ins; and the tests of
  several servers three times in a container with 2 busy CPUs.
- **Several servers, step 8: errors said plainly, everywhere.** Collections, read lists, users, announcements, media
  analysis, sign-in activity, server settings and Appearance show the ordinary error page with Try again (several only
  said "Error"; sign-in activity waited forever and Appearance caught nothing). The one-shot edit dialog says why it
  can't open instead of closing. A reader page that fails keeps the technical text behind Details. "Sign in again" has a
  Sign in button for the server it came from. **Komga out of memory** ("Java heap space") is told apart from a server
  that's down, with advice naming the server and its address: the memory is changed there (JAVA_TOOL_OPTIONS), not in
  the app. Adding a server no longer offers "Switch to ...". Tests: `ErrorKindTest`.
- **Several servers, step 8: unreadable items, and another Komga at the same address.** One book or series the app
  doesn't understand no longer stops the whole Komga copy: its page is asked for in smaller parts and only that item is
  left out (and nothing is removed from the copy on that pass; more than 20 and the server is taken to be at fault). An
  account the copy doesn't know (someone else, or a new Komga at that address) makes the whole list be looked at again at
  once instead of at the daily check. One downloaded series that can't be read no longer ends the sync. Tests:
  `SeveralServersTroubleTest` (addresses that don't resolve, bad certificates, a replaced server, log-out
  during downloads, paging while a server goes down, both down, ...).
- **Several servers, step 7: the rest of the app.** Collections and read lists of every server are listed together, under
  each server's heading with several signed in; opening, changing and their covers go to their own server, a new one is
  made where its series or books are, and one server's collection can't take another's ("These are on different
  servers. …"). "Add to collection" offers the series' own server's. A server that doesn't answer is left out. Search
  covers every server and says when one's results come from the copy on this device. Edit tools, menus, scanning and
  Find details ask whether you're an admin on the server the book, series or library is on; libraries are added to, and
  their folders picked on, the server named. A server's settings (general, users, media, sign-ins, announcements) fold
  out of
  its card in Accounts & libraries, for its admins, and name the server; Settings has no Server section any more. The
  cards' "Switch to" is gone: every server is shown at once. Tests: `SeveralServersListsTest`
  (collections and read lists listed, paged, opened, changed, made, refused, a server down), `TwoServersTest` (shared
  set-up, split off `SeveralServersRoutingTest`).
- **Several servers, step 6: settings.** Accounts & libraries has a card per Komga server signed in to, by name, with
  its state ("Connected", "Not answering · Try again", "Its sign-in has run out · Sign in"), its own libraries with
  their switches and menus, Name & colour, Scan (admins), Account (password and sign-in activity of that server's
  account) and Log out. Plain http is allowed per server, on the card of a server reached over http (offline V17); off
  logs out of that one only. Adding a server that's signed in to as someone else asks whether to switch account; the
  same server by another address is refused, naming it. Logging out of one server goes on with another. A folder of
  libraries has a double-folder icon; local libraries added one by one have a heading with the folder icon in the
  library menu, and their card heads with the icon and has its switch in a line below, as the other cards. Tests:
  `PlainHttpGuardTest`, `OfflineForNowTest`, `SameAddressTest`.
- **A sign-in that ran out is said, with Sign in.** The server shown refusing its sign-in (it expired, or the password
  was changed) gave raw 401 pages; at start-up the welcome page, also with another server fine. Now the bar names it
  with a Sign in button (address and name filled in), its books come from the device, and the app opens on another
  server. The sign-in form asks the server itself: while the
  app read from the device it asked the device, and signing in again (or adding a server) did nothing.
  Tests: `ServerHeartbeatTest`.
- **Errors in plain words.** Error pages, notices, sign-in, downloads and settings pages showed requests, servers' raw
  replies and class names. They now say what it means ("This isn't on the server any more.", "That doesn't look like a
  server address. …"), with the error as it is behind "Details" on pages. Test: `ErrorKindTest`. Home's Continue
  reading card says when its book can't be opened now (Continue is off, up-next books greyed) and has a plain cover
  when the cover can't be loaded.
- **Offline by itself ends with the app.** Went offline because no server answered and then closed, the app stayed
  offline at the next start until Go online. Only offline mode that was chosen is kept now. Test: `OfflineForNowTest`.
- **A single local library's Remove button** was cut off when its buttons needed a second line (with Find details on).
- **Several servers, step 5: offline per server.** A server that doesn't answer (or needs signing in to again) greys out
  only its own books that aren't on the device, and only those can't be opened; an amber bar names it, with Try again
  or Sign in, and can be hidden until something changes. That holds for the server shown too: while another answers,
  its items are read from the device, lists still mix every server, and nothing asks to go offline. When no server
  answers, everything is as before (the automatic-offline setting, the downloads, Go online). Starting the app while
  the server used last is down opens on another that answers instead of going offline. Offline mode stays one switch
  for everything. Tests: `SeveralServersRoutingTest` (the shown server down, what each server's trouble is).
- **A failed sync is tried again.** A connection lost for a moment in the middle of a sync never counts as the server
  being down, so nothing started it again, and progress read offline stayed on the device until the next sign-in (seen
  as a failing test in CI run 164). It's now tried again after 30 seconds, then less often, 8 times. Test:
  `SeveralServersTest.aSyncCutShortIsTriedAgainThoughTheServerNeverWentDown` (fails without it).
- **A local book's fingerprint can't undo a scan.** Working out fingerprints after a Find details save read a book and
  saved it whole again; a scan that found the file replaced in between lost its change (seen as a failing test in CI
  run 163). It now only sets the fingerprint, and only while the file is still the one it was made of. Test:
  `LocalSeriesDetailsTest`. Also: the library menu keeps its width when its boxes come and go.
- **Several servers, step 4: everything in one place.** The library menu lists every signed-in server's libraries under
  that server's pill, after this device's folders and libraries, and says when a server isn't answering, needs signing
  in to again or is still getting its list. Tapping a library shows just that one, tapping a server or folder shows all
  of it, and a box beside each adds it to what's shown ("3 libraries", with a dot per server or folder). Ticks take
  effect when the menu closes. "Choose several libraries" at the end of the menu takes the boxes away (app V51, on by
  default). Home, Browse and "All libraries" mix the servers and this device, sorted and paged together from the Komga
  copy, each book with the progress of the account on its own server. What acts on all of one server's libraries (Scan
  all, Empty trash, what a user may see, the server's card) never reaches another server's. With the copy off, only the
  server shown is listed. Tests: `SeveralServersRoutingTest` (mixed lists, paging, progress, On deck, a server down or
  logged out of, one server's own libraries), `LibraryChoiceTest`.
- **Several servers, step 3: everything goes to its own server.** With several Komga servers signed in, a library's,
  series' or book's details, covers, pages, reading progress, filters and lists of one server's library go to the
  server it is on, whichever one is shown (`OtherServers` in `LocalRoutingApi`, `OtherServerApis`; which server that is
  comes from the Komga copy and the downloads, `ItemOwners`). While that server doesn't answer, its items are read from
  the device as the account there, and what is read meanwhile is sent to it later. Downloads, whole series and the
  downloads' metadata files use the book's own server and account (the files could get another account's progress
  after switching). EPUBs open by their own server's address. The other servers' live events reach the screens.
  With one server nothing is looked up. Test: `SeveralServersRoutingTest`.
  Also: a server going down at the moment its live events broke could end its background work for good (step 2).
- **Several servers, step 2: a connection per server.** Every Komga server signed in to has its own connection that
  only ever talks to it (`ServerConnection`, `ServerConnections`, `KomgaServerSync`): its sign-in, server check, live
  updates, sync and Komga copy run at once with the others'. The server shown gets its sign-in and live events from
  the app; the others are looked after in the background (asked once a minute, less often while they don't answer, not
  at all in offline mode). Cookies and API keys are kept per address (`ServerSessions`,
  replaces `RememberMePersistingCookieStore`): two servers on one machine no longer see each other's, and logging out
  can't be undone by an answer still on its way. When a server was last synced is kept per server (offline V16): with
  one date for all, syncing one made progress read offline on another never be sent. A sync running while you switch
  servers can't reach the other server any more. Live events are opened without Ktor's hidden reconnecting in the
  background (and every server is looked at again each 30 minutes), so what happened while they were broken is caught
  up. The same id on two servers is left out and logged; one server at two addresses is connected once. Tests:
  `SeveralServersTest` (two fake servers in trouble), `ServerSessionsTest`.
- **Several servers, step 1: "Still signed in" on the sign-in pages, and finishing touches.** After logging out of
  the server shown, the welcome page and the sign-in form list the other servers still signed in (one button now, "Use
  your other servers"). Logging out of the server shown now names it and says the other servers stay
  signed in. Every flower's colour is one of the picker's colours, so the picker shows it chosen; Name & colour
  starts on the colour something is shown in. Spin again and Name it yourself sit one under the other in a narrow
  dialog (a phone held upright). A folder of libraries' libraries are listed A–Z in the library menu. Checked on the
  tablet and phone emulators, with a second Komga server. Test: `FlowersTest`.
- **Several servers, step 1: the code checks.** CI's lint check (detekt) failed on the merge: long lines, the stock
  Material buttons where the app has its own (its button shape follows Appearance), a file named unlike its class,
  and the sign-in start grown too complex. The picker is split into `NameColourState.kt` and `NameColourPicker.kt`,
  and the sign-in start's steps are functions of their own (`loadSignedInElsewhere`, `startAddingServer`,
  `signInByItselfOrAsk`). Nothing on screen changes, except that the new buttons now follow the button shape setting.
