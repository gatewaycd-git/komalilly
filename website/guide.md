<!-- Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
The text of komalilly.app/guide/. website/guide.py makes the page from it; how to write here is explained there.
Every name in [[double brackets]] is checked against the app's own texts when the page is built. -->

## Getting started {#start}

### How do I read comics from a folder on my device? {#folder}
words: comics phone tablet computer local library add pick files sd card usb no server start android download manga many pdf nas smb network share drive

**Just one or two comics?** Tap the file in your phone's files app and choose Komalilly. On a computer, double-click it. If Komalilly isn't offered, use the steps below.

**Many comics?** Do this once:

1. Open Komalilly and choose [[Add a local library]]. If you are past the first screen, go to [[Settings]] › [[Accounts & libraries]] › [[Add]] › [[Local library]].
2. **On a phone or tablet:** if they are in the Download folder, Android won't let you pick it. In your files app, make a folder inside Documents, for example Comics, and move them there.
3. Pick the folder your comics are in. If Android asks whether Komalilly may use it, allow it.
4. Komalilly shows what it found. If you don't know which choice to take, leave it as it is.
5. Choose [[Add and scan]].

Your books are now under Home and Browse. The files stay where they are: Komalilly never moves, changes or deletes them.

+++
- [[One library]] is right when each folder inside is a series. [[A library per folder]] is for whole collections side by side, such as Comics and Manga.
- Komalilly sees only the folder you pick and what is inside it.
- Android also keeps apps out of the top level of the storage.
- On a computer, a double-click doesn't open a PDF in Komalilly: add its folder instead.
- Next to your books it keeps a hidden `.komalilly` folder, and a `series.json` file for a series you edit. They hold the library's name and color, your edits and your reading place, so all of it comes back if you add the folder again, on another device too.
- A folder can't be added when it overlaps a local library you already have, or when it is the one downloads are kept in.
- What can be read: [file formats](#formats).
+++

### Do I need a server? {#need-a-server}
words: komga what is server account beginner new local without
phrases: is a server, is komga

No. Komalilly can read the comics and books in a folder on your phone, tablet or computer. If that is what you have, go to [reading from a folder](#folder).

A server is a computer, often one at home, that keeps a book collection and sends the books to your devices. Komalilly works with one kind, called **Komga**: a free program that you, or someone you know, runs. If you were given a server address and an account, go to [signing in to a Komga server](#connect).

You can also use both at the same time.

+++
- Downloading, and the same reading place on all your devices, come from Komga. A folder on the device needs neither a network nor an account.
- Komga is a separate project: [komga.org](https://komga.org).
+++

### How do I sign in to my Komga server? {#connect}
words: sign in login log in address url username password api key account port adress paper nephew friend gave token docker reverse proxy
phrases: api key

You need three things from the person who runs the server: its **address**, a **username** and a **password**.

1. On the first screen choose [[Connect to a server]]. If you are past it, go to [[Settings]] › [[Accounts & libraries]] › [[Add]] › [[Komga account]].
2. Type the address in [[Server address]]. It looks like `https://komga.example.com` or `http://192.168.1.20:25600`.
3. Does your address start with `http://`, without the s? If the server is in the home you are in now, also turn on [[Allow insecure connections]]; that is usual there. If it is somewhere else, ask the person who gave you the address first.
4. Type your username and password.
5. Tick [[Keep me signed in on this device]] if you don't want to sign in every time.
6. Choose [[Sign in]].

Komalilly then gives the server a flower name and a color, so you can tell its books apart. Keep them or choose your own.

If it doesn't work, see [Something isn't working](#help).

![The sign-in page on a tablet, with fields for the server address, username and password](tablet-sign-in.jpg not on phones)

+++
- **API key:** a long code that Komga makes and that takes the place of a username and password. In Komga's web page, open your account menu, then API Keys. In Komalilly, switch from [[Password]] to [[API key]] and paste it.
- **http:// addresses** need [[Allow insecure connections]]. See [what that means](#insecure).
- A sign-in page in front of Komga, such as Authelia or Authentik, can't be passed yet. Let the app through to Komga without it.
- 25600 is the port Komga uses unless it was set up otherwise.
- [[Use Komga's newer lookups]] (on) is for Komga 1.26.0 and newer; on an older server the app goes back to the older ones by itself. It is under [[Settings]] › [[Accounts & libraries]] › [[Account]].
+++

### How should I arrange my folders? {#arrange}
words: structure series library name folders layout organize

Give each series a folder of its own, and put its books in it. Then pick the folder that holds them all.

```
Comics            your folder
  Space Patrol    a series
    Patrol 1.cbz
    Patrol 2.cbz
  Moon Tales      another series
    Moon 1.pdf
```

Names come from your folders and files. Numbers sort the way you expect: 2 comes before 10.

+++
- Books lying loose in the library folder make one more series, named after the library.
- A folder of pictures inside a series folder is read as one book, its pages in name order.
- Folders deeper than that are skipped.
- With [[A library per folder]] there is one level more: each folder inside is a library with its own series folders.
- Details come from `ComicInfo.xml` inside a comic and from Mylar's `series.json` beside it, where there are any.
+++

### Can I open one file without adding a library? {#one-file}
words: open with double click file manager association default app whatsapp email attachment downloads download friend freind sent got one single

Yes.

- **Android:** tap the file in your files app and choose Komalilly.
- **Windows and Linux:** double-click the file, or use Open with and choose Komalilly.

+++
- Android: CBZ, CBR, CB7, CBT, PDF and EPUB. Windows and Linux: the same without PDF. To read a PDF on a computer, [add its folder](#folder) as a local library.
- The file isn't added to any library, but your place in it is remembered.
- On a computer each file opens in a window of its own.
+++

### What are the main buttons? {#buttons}
words: menu navigation browse home settings tabs sidebar bottom

On phones and tablets there are three buttons at the bottom of the screen. With a phone on its side they are on the left.

- [[Browse]]: all your series and books.
- [[Home]]: what you are reading, and what comes next.
- [[Settings]]: everything you can change.

On a computer, these are in the sidebar on the left. There, Browse is called [[Libraries]].

![Home on a phone: the book being read, the next books in the series, and the Browse, Home and Settings buttons](phone-home.jpg)

### What do the signs mean? {#signs}
words: icons symbols flower bud pictures arrow dots gear cloud tablet

Some of these are buttons you can tap, others only tell you something.

| Sign | What it means |
|---|---|
| {sign:bud} | **What's happening.** Tap it to see whether a server or a folder can't be reached, and what you can do. |
| {sign:download} | Tap it to **download** the book or series to this device. |
| {sign:find} | Tap it to **find details** for a series. |
| {sign:more} | Tap it for **more:** other things you can do with this book or series. |
| {sign:settings} | In the reader: tap it for the **reading settings.** |
| {sign:device} | Only tells you: the book is on this device. |
| {sign:cloud} | Only tells you: the book comes from the server while you read. |

The marks on covers are explained in [what the marks on a cover mean](#badges).

## Reading {#reading}

### How do I open a book? {#open}
words: start continue read button resume

Tap a series, then the big button at the top. It says [[Start reading]], **Start #1** or **Continue #4**, and opens the right book at the right page.

To read another one, tap its cover in the list, then [[Read]]. The small round button with an open book on a cover opens it straight away.

![A series on a phone, with the Continue button under its cover](phone-series.jpg)

### How do I go on where I stopped? {#continue}
words: continue resume stopped stop yesterday left off back where was again page find my place keep reading
phrases: which page

Open Komalilly, tap [[Home]], then [[Continue]]. The book opens at the page you were on.

### How do I turn the page? {#turn}
words: next previous swipe tap click arrow keys volume keys page

Tap the right side of the screen to go on and the left side to go back. Or swipe sideways.

On a computer, click the right or left side of the page, or use the <<←>> and <<→>> keys.

For a manga read right to left it is the other way round: the left side goes on.

+++
- The screen has three parts of equal width: left, middle and right. The middle opens the [reader's buttons](#reader-buttons).
- [[Swipe to turn pages]] is on. [[Volume keys navigation]] is off: turned on, the volume buttons of a phone or tablet turn the pages of comics instead of changing the volume. Both are in [[Settings]] › [[Reading]].
- With two pages side by side, each turn goes on by one page.
- In [[Continuous]], a tap on the side moves by a screen.
- All the keys: [keyboard](#keys).
+++

### How do I get the buttons back, or close the book? {#reader-buttons}
words: exit leave quit menu controls stuck full screen back hidden toolbar get out book trapped black

Tap or click the middle of the page. The buttons appear; the arrow at the top left closes the book. Tap the page again to hide them.

On a computer or a large tablet, the buttons are in a panel at the side: choose [[Close book]]. On a computer you can also press <<Esc>>.

Your place is kept.

+++
- <<Esc>> closes the menu first, then leaves full screen, then closes the book.
- If a tap in the middle opens the buttons when you don't want it to, turn on [[Reader controls by double tap or swipe up]] in [[Settings]] › [[Reading]]. It is for comics.
+++

### How do I make the page bigger? {#zoom}
words: zoom enlarge small text fit width pinch magnify words letters biger page read tiny

In a comic, spread two fingers on the page, then drag to move around. On a computer, hold <<Ctrl>> and turn the mouse wheel.

To have every page fill the width of the screen: tap the middle of the page, open [[Reading settings]] {sign:settings}, and under [[Scale type]] choose [[Fit width]].

For a book with only text (EPUB), see [text size](#epub-text).

+++
- [[Scale type]] is there when [[Reader type]] is [[Paged]]: [[Screen]] (at the start), [[Fit width]], [[Fit height]] and [[Original]].
- [[Crop borders]], under [[Image settings]], cuts away empty margins. It is off at the start.
+++

### How do I read right to left, or as one long strip? {#direction}
words: rtl ltr manga webtoon continuous vertical scroll manhwa direction japanese

Open the book and tap the middle of the page. On a phone or a smaller tablet, open [[Reading settings]] {sign:settings}; on a computer or a large tablet the settings are in a panel at the side.

- **Manga, right to left:** under [[Reading direction]] choose [[Right to left]].
- **One long strip to scroll:** under [[Reader type]] choose [[Continuous]].

![Reading settings on a phone: Paged or Continuous, and the reading direction](phone-reader-settings.jpg)

+++
- What you choose is used for the next books too.
- If a series' details name a reading direction, its books open that way instead: right to left, left to right, or, for a webtoon, as a strip.
- [[Continuous]] scrolls from top to bottom, left to right or right to left, with [[Side padding]] and [[Page spacing]].
+++

### How do I see two pages at once? {#two-pages}
words: double spread side by side landscape

Open a comic, tap the middle of the page, open the reading settings, and under [[Page layout]] choose [[Double pages]]. It suits a large screen, or a tablet held sideways.

+++
- [[Reader type]] must be [[Paged]].
- [[Double pages (no cover)]] pairs the first page with the second instead of showing the cover alone.
- If facing pages come out in the wrong pairs, turn on [[Offset pages]].
+++

### How do I change the text size in an EPUB book? {#epub-text}
words: font letters bigger ebook novel night theme sepia contents bookmark words small

Tap the middle of the page and choose **Settings**. There you can change the font size, the space between lines and the colors.

The same bar opens the table of contents and sets a bookmark.

+++
- There are two EPUB readers: [[ッツ Ebook Reader]] (at the start) and [[Komga EPUB reader]]. Choose in [[Settings]] › [[Reading]].
- The ッツ reader loads the whole book at once, so a big book can take a while to open. It scrolls at the start; its **View mode** can also show pages.
- Books with a fixed page layout always open in the Komga EPUB reader.
- A book can't run scripts or reach the internet.
+++

### How do I go on to the next issue? {#next-book}
words: next chapter volume series following jump strip
phrases: next comic, next book

Turn the page once more after the last one. A card shows the next book: choose [[Start from the cover]], or go on from the page you had reached in it.

To jump to any other book of the series, tap the middle of the page. The covers are at the top: tap one, then [[Open]].

### How do I mark a book as read, or read without a trace? {#mark}
words: unread finished incognito reset progress private

On the page of a book or series, open {sign:more} and choose [[Mark as read]] or [[Mark as unread]].

To look into a book without changing your place in it, tap the small arrow beside the [[Read]] button and choose [[Read incognito]].

## Finding a book {#find}

### How do I search for a book? {#search}
words: find title name look for lookup

1. Open [[Browse]]. On a computer it is [[Libraries]] in the sidebar.
2. Choose [[Series]] or [[Books]].
3. Type part of the name in the search box. On a phone, tap the magnifying glass first.

On a computer there is also a search box at the top of the window, on every page.

### How do I see only what I haven't read? {#filter}
words: filters sort unread genre tag author letter alphabet order

Open [[Browse]] and choose [[Filters]]. Under [[Read status]] choose [[Unread]].

You can also filter by genre, tag, author, publisher, language and more, and change the order. What you have chosen is shown above the covers: tap a filter there to remove it, or [[Clear all]].

![Browse on a tablet: covers of series, with the search box and Filters at the top and the letters A to Z on the right](tablet-browse.jpg)

+++
- The letters down the side jump to that place in the list, which is then sorted by title. Turn them off with [[A–Z strip in Browse]] in [[Settings]] › [[Library & browsing]].
- [[Split by letter]] puts a heading over each letter.
- [[Endless scrolling]] is on; turned off, the list has numbered pages.
- Tabs for [[Collections]] and [[Read lists]] appear when your server has any.
+++

### How do I see only one of my libraries? {#pick-library}
words: library menu switch choose hide server several

Tap [[All libraries]] at the top of Home or Browse and choose one. To see a few together, tick the boxes beside them. The choice holds for Home and Browse.

To hide a library for good, go to [[Settings]] › [[Accounts & libraries]] and turn off its switch. Nothing is deleted.

On a computer, your libraries are also in the sidebar.

+++
- No boxes in the menu? Turn on [[Choose several libraries]] at the end of it.
+++

### What is on Home, and can I change it? {#home}
words: shelves customize on deck keep reading order

At the top is the book you are reading, with the next ones of its series. Below are shelves, such as [[Keep reading]] and [[Recently added books]].

Choose [[Customize]] to turn shelves on or off and to drag them into another order.

+++
- [[On deck]]: the next unread book of a series you have started.
- [[On device]] shows only what can be read without a connection; [[Everything]] shows it all again.
- [[Edit or add filters…]] under [[Customize]] makes shelves of your own.
- The other shelves: [[Recently released books]], [[Recently added series]], [[Recently updated series]] and [[Recently read books]].
+++

### What do the marks on a cover mean? {#badges}
words: badge number circle icon tablet red check count progress bar

- **A number** on a series: how many of its books you have left to read.
- **New** or **Read**, in words: a book you haven't opened, or have finished.
- **An open book:** tap it to start reading.
- **A small tablet:** the book is on this device. In red: the book's file on the server has changed or is gone since you downloaded it.
- **An arrow pointing down in a ring:** it is being downloaded.
- **A line at the bottom:** how far you are in a book you have started.

+++
- Turn marks off, move them or make them see-through: [[Settings]] › [[Appearance]] › [[Badge options]].
- [[Count shows total books]] (off) shows how many books the series has instead.
- A small tablet with a number, on a series: how many of its books are on the device.
- To be asked about a newer version when you open a downloaded book, turn on [[Check downloaded books for newer versions]] in [[Settings]] › [[Downloads & offline]].
+++

### I added new books. Why don't I see them? {#new-books}
words: refresh missing rescan scan not showing new files

**In a folder on the device:** Komalilly looks for new files when you come back to it, and once a minute while it is open. To look right away, go to [[Settings]] › [[Accounts & libraries]] and choose [[Rescan]] on the library's card.

**On a Komga server:** Komga has to find them first. Then pull down the list on Android, or press <<F5>> on a computer.

Still missing? See [my folder's books don't show up](#nothing-found).

+++
- If you are an administrator of the server: turn off [[Hide Komga edit and library tools]] in [[Settings]] › [[Library & browsing]]. The server's card in [[Accounts & libraries]] and its library menus then have [[Scan library files]].
+++

### Can I do something with many books at once? {#select}
words: select multiple bulk several mark download all

Yes. On a phone or tablet, hold your finger on a cover until it is selected, then tap the others. On a computer, point at a cover and click the round button in its corner.

Then choose what to do, such as marking them as read or downloading them. [[Select all]] takes everything on the page.

## Downloads and reading offline {#offline}

### How do I download a book? {#download}
words: save offline keep device series unread put get tablet phone

Open the book or series and tap the round button {sign:download}.

For a series you can choose [[Download series]] or [[Download unread]]. You can go on reading while they download.

To see how far they are, go to [[Settings]] › [[Downloads & offline]] › [[Downloads]].

! Downloading is for books on a Komga server. Books in a folder on your device are there already.

### What happens when there is no connection? {#no-connection}
words: offline airplane travel plane train internet wifi down server gone gray grey aeroplane holiday trip vacation without read reading

**Before a trip:** while you still have internet, [download the books](#download). Books in a folder on your device are ready already.

Komalilly goes on by itself with what is on the device: the books you downloaded, and the folders you added. When the server answers again, everything else is back too.

Your reading place is kept, and sent to the server later.

+++
- The switch comes when a server hasn't answered for 15 seconds. Change that, or have the app ask first, with [[Go offline automatically when the server is unreachable]] in [[Settings]] › [[Downloads & offline]].
- With several servers, the others carry on. Books of the one that doesn't answer are gray if they aren't on the device.
- [[Keep a copy of the Komga library list]] is on, and [[Keep more covers]] is off.
+++

### Can I go offline myself? {#go-offline}
words: offline mode manual save data go online stuck

Yes, once something from your server is on the device. Go to [[Settings]] › [[Accounts & libraries]], choose [[Account]] on the server's card, and turn on [[Offline mode]]. Komalilly then shows only what is on the device.

It stays that way until you choose [[Go online]] or turn the switch off.

### Is my reading place the same on all my devices? {#progress}
words: sync progress synchronize devices page kept another phone offline conflict conflicts newest unread

Yes, for books on a Komga server: sign in to the same account on each device.

For a folder on the device, your place is kept next to the books, in that folder.

+++
- What you read offline is sent when the server answers again. What couldn't be sent is tried again.
- If you read the same book on two devices, the newer place wins, even when a device's clock is wrong.
- Marking a book as unread while offline isn't sent to the server.
- The place of a local library is in its hidden `.komalilly` folders. It isn't sent anywhere.
+++

### How do I remove downloads to free up space? {#free-space}
words: delete downloaded storage full space remove
phrases: phone is full, tablet is full

- **One book:** open its page and tap the red round button with a trash can, [[Delete downloaded]].
- **A whole series:** on its page tap {sign:download}, then [[Delete downloaded series]].
- **All the books you have finished:** [[Settings]] › [[Downloads & offline]] › [[Storage]] › [[Free up space]].

This deletes only the copy on this device. The book stays on the server and can be downloaded again.

+++
- Books in a local library can't be deleted in Komalilly at all. Use your files app for that.
+++

### Where are my downloads kept? {#download-folder}
words: location folder path sd card storage change uninstall where stored kept files

At the start they are in the app's own storage. **On Android that is deleted together with the app.** To keep them, choose a folder of your own:

1. Go to [[Settings]] › [[Downloads & offline]] and find [[Storage locations]].
2. Choose [[Change location]] and pick or make a folder, for example Documents/Komalilly.

Books you have already downloaded move there too.

+++
- [[Move downloads when the location changes]] is on. Turned off, only new downloads go to the new folder.
- The folder can't be part of a local library, or hold one.
+++

### How do I keep downloads off mobile data? {#wifi}
words: cellular data plan wifi metered roaming

You don't have to do anything: on Android, books are only downloaded over Wi-Fi. Elsewhere they wait until you are back on Wi-Fi.

To change that, turn off [[Download over Wi-Fi only]] in [[Settings]] › [[Downloads & offline]].

Reading a book that isn't downloaded does use mobile data.

+++
- A Wi-Fi that Android treats as metered, such as a phone's hotspot, counts as mobile data.
+++

## Several servers and folders {#servers}

### How do I add another server or folder? {#add-more}
words: second multiple two servers more libraries several accounts

Go to [[Settings]] › [[Accounts & libraries]] and choose [[Add]] at the bottom. Then choose [[Another Komga server]] or [[Local library]].

The ones you have stay as they are, and Home and Browse show all of them together.

![Accounts & libraries on a phone: a Komga server and a folder on the device](phone-libraries.jpg)

+++
- One account per server.
- Each library has a switch that hides or shows it in this app.
+++

### How do I change the name or color of a server or library? {#name-color}
words: rename flower colour nickname

In [[Settings]] › [[Accounts & libraries]], choose [[Name & color]] on its card. Choose [[Spin again]] for another flower name, or [[Name it yourself]].

### What is the difference between Sign out and Remove? {#sign-out}
words: logout log out delete account server leave

[[Sign out]] stops using a server for now. Its card stays, and the books you downloaded from it can still be read. Sign in again whenever you like.

[[Remove]] appears after signing out, and takes the card away. If you have downloads from that server, Komalilly asks what to do with them:

- [[Keep them as local libraries]]: they stay on the device and can be read.
- [[Delete them]]: the downloaded files are deleted from this device.

Nothing changes on the server either way.

### How do I remove a folder from the app? {#remove-folder}
words: delete local library take away

In [[Settings]] › [[Accounts & libraries]], choose [[Remove]] on its card. It only leaves the app: nothing in the folder is deleted.

If you add the folder again, your edits and your reading places are back.

## Changing the look {#look}

### How do I turn on dark mode? {#dark}
words: night black theme light system lights bright

Go to [[Settings]] › [[Appearance]]. At the top choose [[Light]], [[Dark]], [[Black]] or [[System]]. [[System]] follows your device.

+++
- The start is [[Light]].
- The space around a comic's pages is black in every theme. Turn on [[Reader follows the theme]] to change that.
- The EPUB readers have themes of their own, in their settings.
+++

### How do I make the app's text bigger? {#text-size}
words: large font small read eyes tiny letters

Go to [[Settings]] › [[Appearance]] › [[Text size]] and choose [[Large]].

This is for the app's menus and lists. For a book, see [making the page bigger](#zoom) or [text in an EPUB](#epub-text).

### How do I change the colors, or the size of the covers? {#colors}
words: palette accent colour covers bigger smaller corners typeface grid row

Go to [[Settings]] › [[Appearance]]. A preview with your own books shows each change.

- **Colors:** tap one of the circles under [[Palette]].
- **Cover size:** move the slider under [[Card layout]]. Fewer in a row means bigger covers.

![Appearance settings on a tablet, with a preview beside the themes and palettes](tablet-appearance.jpg)

+++
- There are 13 palettes, and custom colors of your own. [[Palette strength]] makes them stronger, and [[Second accent]] adds another color.
- Also here: [[Heading typeface]], [[Corners]], [[Badge options]] and [[Series and book details]].
+++

## Details and summaries {#details}

### My series have no summary. Can Komalilly find one? {#find-details}
words: metadata find details anilist mangaupdates comicvine publisher genre tags information scrape

Yes. It can look a series up on the internet and fill in its summary, publisher, tags and more. This is off until you turn it on.

1. In [[Settings]] › [[Find details]], turn on [[Find details online]] and choose where to look.
2. Open the series and tap {sign:find}, or choose [[Find details…]] under {sign:more}.
3. Pick the right series from the list.
4. Take away the ticks from what you don't want, and choose [[Save]].

Your book files are not changed.

![Find details on a phone: a summary and a publisher that were found, each with a tick](phone-find-details.jpg)

+++
- **AniList:** manga, manhwa and light novels. **MangaUpdates:** manga, manhwa and manhua. **ComicVine:** Western comics, with [a free key of your own](#comicvine).
- Only the name searched for goes to the sources you chose, and only when you search.
- For a series on a Komga server you must be an administrator of it, because the details are saved there. For a local library they are saved next to the books.
- To go through a whole library, choose [[Find details]] on a local library's card, or, with one Komga library chosen at the top of Browse, open that menu again and choose [[Library actions…]] › [[Find details for this library…]].
+++

### Why does ComicVine ask for a key? {#comicvine}
words: api key comics marvel dc western

ComicVine gives each person a key: a long code, free, that shows who is asking. In [[Settings]] › [[Find details]], [[How do I get a key?]] shows the steps. Paste the key under [[ComicVine key]] and choose [[Save and check]].

+++
- The key is kept on your device and only ever sent to ComicVine, which limits how many searches you can do per hour.
+++

### The wrong details were saved. How do I undo it? {#undo-details}
words: revert restore edit wrong mistake correct metadata

Open the series, choose [[Find details…]] under {sign:more}, and choose [[Undo]].

To correct something by hand, choose [[Edit]] under {sign:more}. For a series on a Komga server you must be an administrator, and [[Hide Komga edit and library tools]] in [[Settings]] › [[Library & browsing]] must be off.

## Privacy, passwords and your files {#privacy}

### Does Komalilly cost anything or collect anything? {#free}
words: price free ads tracking account data analytics cost money pay virus safe telemetry spyware changelog license licence source code open update check
phrases: is it free, a virus

No. It is free, without ads, and there is no Komalilly account. It sends nothing to its makers.

The app talks only to the servers and services you choose. The [privacy policy](../privacy/index.html) says exactly what goes where.

### Does it save my password? {#passwords}
words: secure safe store credentials remember encrypted keychain encryption api key token

Your Komga password is never saved. If you tick [[Keep me signed in on this device]], only the sign-in your server gives back is kept, so you don't have to sign in each time.

The password of a protected book is only kept if you tick [[Remember this password]]. To take that back: [[Settings]] › [[Accounts & libraries]] › [[Passwords of protected books]] › [[Forget]].

+++
- What is kept is Komga's remember-me cookie, or the API key if you signed in with one. The server decides how long the cookie lasts.
- **Android:** encrypted with AES-256 and a key held by the Android Keystore. **Windows:** in the Credential Manager. **Linux:** in GNOME Keyring or KWallet; without either, sign-ins last until Komalilly is closed.
+++

### Can Komalilly delete my files? {#files-safe}
words: safe delete lose local library original photos deleted accident lost
phrases: is it safe

**No.** Your own files are safe: Komalilly has no delete button for them. It only deletes copies it downloaded from a server itself, and only when you tell it to.

+++
- In your folders it writes only its own files, `.komalilly` and `series.json`.
- An administrator who has turned on Komga's library tools can remove a library from the server. The book files stay there.
+++

### What do I lose if I uninstall it or get a new phone? {#uninstall}
words: reinstall backup move transfer reset phone broken new
phrases: get rid of the app

! Uninstalling on Android deletes the app's settings, your sign-ins, and the downloads kept in the app's own storage. To keep the downloads, first [choose a folder of your own](#download-folder) for them.

Your own folders of books stay, with your reading places in them. Add the folder again and they are back. Your reading places on a Komga server are safe on the server.

+++
- Android's backup doesn't carry the app's data to a new phone.
+++

## Something isn't working {#help list}

### It says the username or password isn't right {#cant-sign-in}
words: cant sign in login failed wrong invalid credentials cannot refused forgot password working works work api key
phrases: cant login, cant log in, cant sign in, cannot login, cannot log in, cannot sign in

1. Tap the eye beside the password to see what you typed. Look for capital letters and spaces.
2. Check that these are your **Komga** username and password, not those of your email or your computer.
3. Try them in a web browser, at the same address. If they fail there too, ask the person who runs the server to give you a new password.

If you use an API key and Komga doesn't accept it, it may have been copied only in part, or deleted. Make a new one in Komga: your account menu, then API Keys.

### It can't reach the server {#cant-reach}
words: connection failed timeout unreachable offline network vpn address wrong not answering home docker reverse proxy authelia authentik cloudflare oidc oauth sso tailscale blocked

1. Is this device connected? For a server at home you often have to be on the home Wi-Fi.
2. Is the server on? Open its address in a web browser on the same device. If nothing comes there either, the server is off or the address is wrong.
3. Check the address letter by letter, with the number after the colon if there is one.
4. **Android 17 and newer:** if Android asks about your home network or nearby devices, allow it. If you said no before: Android's settings › Apps › Komalilly › Permissions › Nearby devices.

Meanwhile you can read what you have downloaded.

+++
- The start page has [[Try again]], [[Read downloaded books]] and [[Use another server or account]], and shows the technical reason.
- `localhost` means the device you are holding. On a phone, use the address of the computer Komga runs on.
- "There doesn't seem to be a Komga server" means something answered at that address, but not Komga. Check the port.
- A sign-in page in front of Komga, such as Authelia or Authentik, can't be passed yet. Let the app through to Komga without it.
- The app speaks to the server only over HTTP or HTTPS.
+++

### It says the connection isn't secure, or asks for https:// {#insecure}
words: allow insecure connections http ssl encryption plain not secure

Your server's address begins with `http://`, without the s. What you send, the password too, could be read by others on the same network.

- **Server at home, and you are at home:** turn on [[Allow insecure connections]] on the sign-in page.
- **Over the internet or on public Wi-Fi:** don't. Ask the person who runs the server for an `https://` address.

+++
- The switch is off at the start, and is set for each server.
- An address on the device itself (`localhost`) needs no switch.
- It allows `http://` only. It never makes the app accept a bad certificate.
- Turning it off later, on the server's card, signs you out of a server with an `http://` address. Downloads stay.
+++

### It says "Not a safe connection" {#certificate}
words: certificate expired self-signed ssl tls untrusted https wrong date ca private authority lets encrypt

The server's proof of who it is, its **certificate**, didn't pass. Komalilly doesn't connect then, to protect your password.

1. Check that the date and time on your device are right.
2. If they are, tell the person who runs the server. The message says what is wrong, for example that the certificate has expired.

+++
- The reasons it names: expired, not valid yet, for another name, self-signed, or from an authority this device doesn't trust.
- There is no way to skip the check. On Android, a certificate authority of your own works once it is installed in Android's settings as a CA certificate. On a computer it isn't accepted, also when Windows or Linux trusts it.
+++

### I have to sign in every time {#sign-in-again}
words: keep signed in remember logged out session expired

Tick [[Keep me signed in on this device]] when you sign in. It isn't ticked beforehand.

If it says [[Its sign-in has run out]], the server has ended your sign-in: choose [[Sign in]] on the server's card in [[Settings]] › [[Accounts & libraries]].

+++
- On Linux, sign-ins are kept in GNOME Keyring or KWallet. Without either, they last until Komalilly is closed.
+++

### A book won't open {#wont-open}
words: cannot open error damaged corrupt format unsupported broken drm book opens opening stuck

Tap [[Try again]]. If it still won't open, try another book. If that one opens, the first file is the trouble: ask whoever gave it to you for a new copy. If no book opens, see [Nothing here helps](#still-stuck).

What the page says, and what helps:

| What it says | What helps |
|---|---|
| The file may be damaged, or only partly copied | Copy or download the book again. |
| It is protected with a password | See [a book asks for a password](#password-book). |
| It has copy protection (DRM) | Only the app of the store it came from can open it. |
| It is only one part of a comic that was split | On a computer, unpack it with all its parts in one folder, and save it again as one CBZ. |
| It is packed in a way Komalilly can't open, or takes too much memory | Unpack it on a computer and save it again as an ordinary CBZ. |
| Komga can't open the file, or can't read this kind | The trouble is on the server. Tell the person who runs it. |

If only EPUB books fail, see [EPUB books](#epub-wont-open).

+++
- A CBZ is a ZIP file of pictures with another ending: zip the pictures, then rename `.zip` to `.cbz`.
- Komga itself can't open solid RAR files or protected ones. In a local library, Komalilly can.
- [All the formats](#formats).
+++

### A book asks for a password {#password-book}
words: protected locked encrypted archive

Type the password you were given with the book and choose [[Open]]. Komalilly can't find it out for you.

Tick [[Remember this password]] and you won't be asked again. The password is also tried on your other protected books.

! Protected PDFs open on Windows, Linux, and Android 15 or newer. On older Android they can't be opened.

+++
- This works for protected CBZ, CBR, CB7 and PDF files in local libraries. Protected books on a Komga server can't be read, because Komga itself can't open them.
+++

### EPUB books won't open {#epub-wont-open}
words: webview epub blank white ebook edge webkit

EPUB books are shown with a small browser that is part of your system.

- **Android:** open the Play Store and update **Android System WebView**, or Chrome. If it is turned off, turn it on in Android's settings › Apps.
- **Windows:** check that **Microsoft Edge WebView2 Runtime** is installed. It is free from Microsoft.
- **Windows and Linux:** one EPUB can be open at a time. Close the other one first.

Then open the book again.

+++
- Linux uses WebKitGTK 4.1.
- If only some books fail, try the other reader: [[Settings]] › [[Reading]] › [[EPUB books]].
+++

### A page doesn't load, or pages come slowly {#slow}
words: slow loading lag blank page missing try again buffering
phrases: takes forever

- Choose [[Try again]] on the page.
- With a slow connection, [download the book](#download) first. Pages then come from the device.
- If one page of a downloaded book fails, delete the download and download the book again.

+++
- While you read from the server, the next 4 pages are fetched ahead, or 2 on mobile data. For a downloaded book it is 4 with [[Preload more pages for downloaded books]] (on), otherwise 2.
- [[Clear image cache]] in [[Settings]] › [[Reading]] empties the store of covers and pages from the server. Downloads stay.
- Not shown: some kinds of BMP pictures, and, on computers, PDF scans saved as JPEG 2000.
+++

### My folder's books don't show up {#nothing-found}
words: empty library no books found missing folder scan not showing
phrases: find my file, find my files

1. Check [how the folders are arranged](#arrange). Books more than one folder deep are skipped.
2. Check the ending of the files: CBZ, CBR, CB7, CBT, PDF and EPUB work. [All of them](#formats).
3. Check that the library's switch is on in [[Settings]] › [[Accounts & libraries]], and choose [[Rescan]].
4. At the top of Home and Browse, choose [[All libraries]].

### It can't reach or find a folder {#folder-gone}
words: sd card usb drive unplugged access permission removed moved choose again

The card or drive may be out, the folder may have been moved, or Android has taken back Komalilly's permission. Your books are not lost, and neither is your place in them.

1. Put the card or drive back.
2. Go to [[Settings]] › [[Accounts & libraries]]. On the library's card choose [[Rescan]], or [[Choose folder again]] and pick the folder.

### Downloads don't start {#download-waiting}
words: waiting wifi queue stuck failed download

If it says [[Waiting for Wi-Fi]], you are on mobile data. The download starts when you are back on Wi-Fi. To start it now, turn off [[Download over Wi-Fi only]] in [[Settings]] › [[Downloads & offline]].

If a download failed, try it again under [[Settings]] › [[Downloads & offline]] › [[Downloads]].

### The flower bud is moving or has changed color {#bud}
words: breathing ring icon status round button warning red

While it moves, the app is fetching something or asking a server again. When something stays wrong, such as a server that doesn't answer or a folder that can't be found, a colored ring appears around it. Tap {sign:bud} to read what it is and what you can do, for example [[Try now]] or [[Sign in]].

### Nothing here helps {#still-stuck}
words: update version contact support report bug crash problem email help reset
phrases: who can i ask

1. Close Komalilly completely and open it again.
2. Make sure you have the newest version. The [downloads page](https://github.com/gatewaycd-git/komalilly/releases/latest) has it, or Google Play if you got it there.
3. Write to [gatewaycd@justatheory.me](mailto:gatewaycd@justatheory.me). Say what you did, what happened, and whether you use Android, Windows or Linux.

It helps to copy what the app noted: [[Settings]] › [[Advanced]] › [[Problems]]. Read it through first, because it can contain names of files or the address of your server. Nothing is sent by itself.

+++
- [[Reset all to system defaults]] in [[Settings]] › [[Advanced]] puts the settings back as they were at the start. Accounts, libraries, downloads and reading places stay.
- [[Download and sync logs]], also there, lists what happened to downloads.
+++

## Formats, keys and defaults {#reference open}

### Which file formats can it read? {#formats}
words: cbz cbr cb7 cbt zip rar 7z tar pdf epub jpg png webp avif jxl heic supported format types rar5 zstd djvu mobi azw3

Comics, manga, PDFs and EPUB books: **CBZ, CBR, CB7, CBT, PDF and EPUB**. Also folders of pictures.

+++
| In a local library | Files |
|---|---|
| Comics | CBZ, ZIP, CBR, RAR, CB7, 7Z, CBT, TAR |
| Documents | PDF |
| Books | EPUB |
| Pictures in them, or in a folder | JPG, PNG, WebP, AVIF, HEIC, JPEG XL, TIFF, GIF, BMP |

- RAR 1.5 to 7, solid ones too.
- With a password: CBZ, CBR, CB7 and PDF (on Android from version 15).
- **Not supported:** the parts of a split archive, EPUBs with DRM, CBZ or CB7 packed with Zstandard or PPMd, and a CB7 that needs more memory than the device has.
- From a Komga server: whatever that server can read. Komga unpacks those files itself.
- Metadata: `ComicInfo.xml` and Mylar's `series.json`.
+++

### Which keys work in a comic? {#keys}
words: keyboard shortcuts hotkeys arrows computer desktop gamer wasd
phrases: gamer mode

On a computer, <<→>> and <<←>> turn the page and <<Esc>> closes the book. Press <<H>> in the reader to see all the keys.

+++
| Key | [[Paged]] | [[Continuous]] |
|---|---|---|
| <<←>> <<→>> | Page to the left, to the right | Back and on by a screen, or scroll sideways when reading sideways |
| <<↑>> <<↓>> | | Scroll, or back and on by a screen when reading sideways |
| <<Home>> <<End>> | First, last page | First, last page |
| <<Ctrl>> + wheel | Zoom | Zoom |
| <<L>> <<R>> | Left to right, right to left | Left to right, right to left |
| <<V>> | | Top to bottom |
| <<C>> | Next scale type | |
| <<D>> | Next page layout | |
| <<O>> | Offset double pages | |
| <<U>> | Stretch small images | Stretch small images |
| <<Alt>> + <<C>> | Color correction off | Color correction off |
| <<M>> | Show or hide the menu | Show or hide the menu |
| <<H>> | Show or hide the keys | Show or hide the keys |
| <<F11>> or <<Alt>> + <<Enter>> | Full screen | Full screen |
| <<Alt>> + <<←>> | Back to the series | Back to the series |
| <<Esc>> | Closes the menu, then full screen, then the book | The same |

With [[Gamer Mode]] on ([[Experimental]] settings), <<A>> and <<D>> turn the pages, <<Space>> opens the controls, <<F>> is full screen and <<P>> changes the page layout.

With [[Volume keys navigation]] on, and reading from left to right, volume down on a phone or tablet goes on and volume up goes back.
+++

### Which keys work in an EPUB book and in the rest of the app? {#keys-epub}
words: keyboard shortcuts hotkeys ttsu epub sidebar refresh full screen

The arrow keys move through the book and <<Esc>> closes it.

+++
**[[ッツ Ebook Reader]]**

| Key | What it does |
|---|---|
| <<Page Down>> <<Page Up>> | On, back |
| <<N>> <<M>> | Previous, next chapter |
| <<B>> <<R>> | Set the bookmark, go back to it |
| <<Space>> | Start or stop scrolling by itself; <<A>> faster, <<D>> slower |

**[[Komga EPUB reader]]**

| Key | What it does |
|---|---|
| <<←>> <<→>> | Turn the page |
| <<Space>>, <<Ctrl>> + <<Space>> | On, back |
| <<V>> | Scroll or pages |
| <<P>> | Number of columns |
| <<A>> | Viewing theme |
| <<+>> <<->> | Text size |
| <<T>> <<S>> <<M>> <<H>> | Contents, settings, toolbars, help |
| <<F>> | Full screen |

**The app, on a computer**

| Key | What it does |
|---|---|
| <<F5>> | Refresh |
| <<F11>> | Full screen |
| <<Ctrl>> + <<B>> | Hide or show the sidebar |
| <<Alt>> + <<←>> | Back |
+++

### What are the default settings? {#defaults}
words: default initial reset standard options start

The app is ready to use as it comes: light, pages turned from left to right, and nothing sent to anyone but your server.

+++
| Setting | At the start |
|---|---|
| Theme, [[Palette]] | [[Light]], Komalilly |
| [[Text size]], [[Heading typeface]] | [[Automatic]], Literata |
| [[Reader type]], [[Reading direction]] | [[Paged]], [[Left to right]] |
| [[Page layout]], [[Scale type]] | [[Single page]], [[Screen]] |
| [[Stretch small images]] | On |
| [[Crop borders]] | Off |
| [[Previews on the page slider]] | On |
| [[Swipe to turn pages]] | On |
| [[Volume keys navigation]] | Off |
| [[Reader follows the theme]] | Off |
| EPUB reader | [[ッツ Ebook Reader]] |
| [[Endless scrolling]] | On (off: 20 to a page) |
| [[A–Z strip in Browse]] | On |
| [[Show unavailable books]], [[Show file details]] | Off |
| [[Hide Komga edit and library tools]] | On |
| [[Prefer downloaded files when online]] | On |
| [[Check downloaded books for newer versions]] | Off |
| [[Download over Wi-Fi only]] (Android) | On |
| [[Go offline automatically when the server is unreachable]] | On, after 15 seconds |
| [[Move downloads when the location changes]] | On |
| [[Allow insecure connections]] | Off |
| [[Find details online]] | Off |
+++

### Which devices does it run on? {#systems}
words: install get app requirements android version windows linux iphone ipad mac arm chromebook how download flatpak appimage deb rpm msi
phrases: get the app, install

**Android** 8.0 or newer, phones and tablets. **Windows** 10 or 11, 64-bit. **Linux**, 64-bit Intel or AMD. [Get Komalilly](../index.html#get).

+++
- Linux: glibc 2.36 or newer (Debian 12, Ubuntu 23.04, Fedora 37 and later), and OpenGL. The Flatpak should run on older systems too, but that hasn't been tried.
- Windows: EPUB books need Microsoft Edge WebView2 Runtime.
- Google Play's version and the one from the downloads page are two apps that can sit side by side. Each has its own settings and downloads, and updates only from where it came.
+++

### Where does it keep its data, and what does it work with? {#data}
words: data folder database sqlite config log logs path appdata komga version oldest server base url sub path subpath parallel concurrent downloads cache location

- **Windows:** `%APPDATA%\Komalilly\data`, with covers and pages in `%TEMP%\komalilly`.
- **Linux:** `~/.local/share/komalilly`, with covers and pages in `~/.cache/komalilly`.
- The first holds the databases, `komalilly.log` and, unless you chose another folder, the downloads.
- **Komga** 1.21.3, 1.26.0 and 1.30.3 were tested. Others may work.
- A server under a path, such as `https://example.com/komga`, works, also behind a reverse proxy.
- Up to 4 books are downloaded at once.
