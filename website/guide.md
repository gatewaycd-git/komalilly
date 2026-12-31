<!-- Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
The text of komalilly.app/guide/. website/guide.py makes the page from it; how to write here is explained there.
Every name in [[double brackets]] is checked against the app's own texts when the page is built. -->

## Getting started {#start}

### How do I add a folder? {#folder}
words: comics phone tablet computer local library add pick files sd card usb no server start android download manga many pdf nas smb network share drive

Have [one file](#one-file)? You can open it directly. For a collection, add the folder once.

1. Choose [[Add a local library]]. Already in the app? Go to [[Settings]] › [[Accounts & libraries]] › [[Add]] › [[Local library]].
2. Pick your folder and allow access if asked. Android won't let you pick Download itself. Move your books to a folder like Documents/Comics first.
3. Review what Komalilly found. If you're unsure, keep its choice. Choose [[Add and scan]].

Look in [[Home]] or [[Browse]]. Your books stay where they are.

+++
- Choose [[One library]] for a folder of series. Use [[A library per folder]] for separate collections.
- Android also blocks the top level of storage. Avoid folders that overlap another library or your downloads.
- Komalilly saves your place and library settings in hidden `.komalilly` folders. It saves series edits in `series.json`. Keep these with your books to restore them when you add the folder again.
- Check the [file formats](#formats).
+++

### Do I need a server? {#need-a-server}
words: komga what is server account beginner new local without
phrases: is a server, is komga

No. [Open a folder](#folder) on your device, even without internet access.

[Komga](https://komga.org) is free software for sharing a book collection across devices. If a friend gave you an address and a password, [sign in to Komga](#connect). You can use both sources together.

### How do I sign in to Komga? {#connect}
words: sign in login sign in address url username password api key account port adress paper nephew friend gave token docker reverse proxy
phrases: api key

1. Choose [[Connect to a server]]. Already in the app? Open [[Settings]] › [[Accounts & libraries]] › [[Add]] › [[Komga account]].
2. Enter the [[Server address]] you received, including any port number. It might look like `https://komga.example.com`. If it starts with `http://`, [check the connection first](#insecure).
3. Enter your Komga username and password. To skip this step next time, check [[Keep me signed in on this device]].
4. Choose [[Sign in]]. If [another sign-in page](#sign-in-page) opens, follow its prompts.

Komalilly gives each server a flower name and a color. If you can't connect, [try these steps](#help).

![Komga sign-in form with the server address, username and password](tablet-sign-in.jpg not on phones)

+++
To use a key instead of your password, open your account menu on Komga's website and choose API Keys. In Komalilly, switch from [[Password]] to [[API key]] and paste the key.

Use the X at the top right to leave the form.
+++

### Why is there another sign-in page? {#sign-in-page}
words: cloudflare access authelia authentik pangolin proxy token sso headers renew session
phrases: sign in page, service token, cloudflare access

Some servers ask you to sign in before you reach Komga. Follow the page that opens in the app. If the service uses the password field, Komalilly asks for a Komga [[API key]]. [Here's how to get one](#connect).

Komalilly renews the session when it can. If it needs you, choose [[Sign in]]. You can read downloads while you wait. Your place syncs later.

+++
- Got a service token? Open [[Advanced]] on the sign-in form. For Cloudflare Access or Pangolin, enter both parts. For other services, enter the header names and values. They go only to that server.
- To stop automatic renewal, open [[Settings]] › [[Accounts & libraries]] › [[Account]] and turn off [[Renew sign-ins automatically]].
+++

### How should I organize my books? {#arrange}
words: structure series library name folders layout organize

Make a folder for each series. In this example, pick **Comics**.

```
Comics
  Space Patrol
    Patrol 1.cbz
    Patrol 2.cbz
  Moon Tales
    Moon 1.pdf
```

Komalilly uses your file and folder names. Issue 2 comes before issue 10.

+++
Loose books form a series named after the library. A folder of pictures inside a series counts as one book, in filename order. Komalilly skips deeper folders.

With [[A library per folder]], each collection has its own set of series folders.
+++

### Can I open a single file? {#one-file}
words: open with double click file manager association default app whatsapp email attachment downloads download friend freind sent got one single

On Android, tap the file in your files app and choose Komalilly. On Windows or Linux, double-click it or choose **Open with** and select Komalilly. For a PDF on a computer, [add its folder](#folder).

Komalilly remembers your place without adding the file to a library.

### Where do I find my books and settings? {#buttons}
words: menu navigation browse home settings tabs sidebar bottom

Look at the bottom of the screen, or on the left on a computer or sideways phone.

- [[Home]] shows your current book and what's next.
- [[Browse]] lists [[Series]] and [[Books]]. Use the button at the top to pick libraries.
- [[Settings]] lets you add accounts and change how the app works.

![Home on a phone with Browse, Home and Settings along the bottom](phone-home.jpg)

### What do the icons mean? {#signs}
words: icons symbols flower bud pictures arrow dots gear cloud tablet

| Icon | Meaning |
|---|---|
| {sign:bud} | Check a server or folder that needs attention. |
| {sign:download} | Download a book or series. |
| {sign:find} | Find series details. |
| {sign:more} | See more options. |
| {sign:settings} | Change reading settings. |
| {sign:device} | The book is on this device. |
| {sign:cloud} | Pages come from the server as you read. |

See also [marks on covers](#badges).

## Reading {#reading}

### How do I open a book? {#open}
words: start continue read button resume

Tap a series, then [[Start reading]] or [[Continue]]. To pick a different issue, tap its cover and choose [[Read]].

![The Continue button below a series cover](phone-series.jpg)

### How do I pick up where I left off? {#continue}
words: continue resume stopped stop yesterday left off back where was again page find my place keep reading
phrases: which page

Choose [[Home]] › [[Continue]] to return to your page.

### How do I turn the page? {#turn}
words: next previous swipe tap click arrow keys volume keys page

Tap the right side to go forward or the left to go back. For right-to-left manga, tap the left side to go forward. You can also swipe or use <<←>> and <<→>> on a computer.

Tap the middle for the [reader controls](#reader-buttons).

+++
- Under [[Settings]] › [[Reading]], choose [[Swipe to turn pages]] or enable [[Volume keys navigation]] for comics.
- A turn advances one page in a spread or one screen in [[Continuous]] mode.
- See [keyboard shortcuts](#keys).
+++

### How do I read one panel at a time? {#panels}
words: panel panels mode comic frame zoom guided small screen manga
phrases: panel by panel, panels mode

Turn on [[Panels mode]] in the comic reader. Turn pages as usual to move between panels. Komalilly follows each row in your reading direction. If it can't find the panels, it shows the whole page.

The switch stays on until you turn it off. There's nothing extra to download.

![Panels mode switched on in the reader's settings](phone-panels-switch.jpg)

### How do I bring back the controls or close a book? {#reader-buttons}
words: exit leave quit menu controls stuck full screen back hidden toolbar get out book trapped black

Tap the middle of the page. Use the top left arrow to close the book. On a computer or large tablet, choose [[Close book]] in the side panel. Your place is saved.

+++
<<Esc>> closes the menu, exits full screen, then closes the book on successive presses.

Opening the controls by accident? In [[Settings]] › [[Reading]], turn on [[Reader controls by double tap or swipe up]] for comics.
+++

### How do I zoom in? {#zoom}
words: zoom enlarge small text fit width pinch magnify words letters biger page read tiny

Spread two fingers on a comic page, then drag to move around. On a computer, hold <<Ctrl>> and turn the mouse wheel.

For wider pages, tap the middle and open [[Reading settings]] {sign:settings}. In [[Paged]] mode choose [[Scale type]] › [[Fit width]]. To trim empty margins, use [[Image settings]] › [[Crop borders]].

For EPUB books, [change the text size](#epub-text).

### How do I read right to left or scroll a long strip? {#direction}
words: rtl ltr manga webtoon continuous vertical scroll manhwa direction japanese

Tap the middle of a comic. Open [[Reading settings]] {sign:settings} or use the side panel on larger screens.

- For manga, choose [[Reading direction]] › [[Right to left]].
- For a long strip, choose [[Reader type]] › [[Continuous]]. Scroll down or sideways.

![Reading direction and reader type on a phone](phone-reader-settings.jpg)

+++
A series can set its own direction when you open a book. Your choice holds while the book is open, even if you switch reader types. In [[Continuous]] mode you can change [[Side padding]] and [[Page spacing]].
+++

### How do I see two pages together? {#two-pages}
words: double spread side by side landscape

Tap the middle of a comic. In reading settings choose [[Reader type]] › [[Paged]], then [[Page layout]] › [[Double pages]].

+++
Use [[Double pages (no cover)]] to pair pages one and two. If the pairs look wrong, try [[Offset pages]].
+++

### How do I change the text in an EPUB? {#epub-text}
words: font letters bigger ebook novel night theme sepia contents bookmark words small

Tap the middle and choose **Settings** for text size, line spacing and colors. The same bar has bookmarks and the table of contents.

+++
Choose [[ッツ Ebook Reader]] or [[Komga EPUB reader]] under [[Settings]] › [[Reading]]. The first loads the whole book, so large books may take a while. Use **View mode** to switch from scrolling to pages. Fixed layouts always use the Komga reader.
+++

### How do I open the next issue? {#next-book}
words: next chapter volume series following jump strip
phrases: next comic, next book

Turn past the last page. Choose [[Start from the cover]] or resume the next book.

To skip ahead, tap the middle of the page, choose a cover at the top, then [[Open]].

### Can I mark a book as read or keep my place while I browse? {#mark}
words: unread finished incognito reset progress private

On a book or series, open {sign:more} and choose [[Mark as read]] or [[Mark as unread]].

To peek ahead without losing your place, use the arrow beside [[Read]] and choose [[Read incognito]].

## Finding a book {#find}

### How do I search by title? {#search}
words: find title name look for lookup

In [[Browse]], pick [[Series]] or [[Books]]. Type part of the title. On a phone, tap the magnifying glass first.

On a computer you can also search from the top of any page.

### How do I find unread books? {#filter}
words: filters sort unread genre tag author letter alphabet order

Choose [[Browse]] › [[Filters]] › [[Read status]] › [[Unread]]. Try a genre, author or tag to narrow the list. Tap a filter above the covers to remove it, or choose [[Clear all]].

![Browse with Filters at the top and an alphabet along the right edge](tablet-browse.jpg)

+++
Tap a letter to jump through titles. Change [[A–Z strip in Browse]], [[Split by letter]] or [[Endless scrolling]] under [[Settings]] › [[Library & browsing]]. Servers can also offer [[Collections]] and [[Read lists]].
+++

### How do I pick a library? {#pick-library}
words: library menu switch choose hide server several

Choose [[All libraries]] at the top of [[Browse]] or [[Home]]. Your choice applies to both. To pick several, turn on [[Choose several libraries]] and check the ones you want.

To hide a library without deleting anything, turn it off under [[Settings]] › [[Accounts & libraries]].

### Can I change the shelves on Home? {#home}
words: shelves customize on deck keep reading order

Yes. Choose [[Customize]] to show, hide or reorder shelves. Choose [[Edit or add filters…]] to make your own.

+++
[[On deck]] shows what's next in series you've started. Choose [[On device]] for offline books or [[Everything]] for the full list.
+++

### What do the marks on a cover mean? {#badges}
words: badge number circle icon tablet red check count progress bar

- A number counts unread books in a series.
- **New** means unopened. **Read** means finished.
- Tap the open book to read.
- A tablet marks a copy on this device. Red means the server file changed or disappeared.
- A down arrow in a ring means a download is underway.
- The line along the bottom shows your progress.

+++
Under [[Settings]] › [[Appearance]] › [[Badge options]], change the marks or turn on [[Count shows total books]]. A number beside the tablet counts downloaded books.

For updates, turn on [[Check downloaded books for newer versions]] under [[Settings]] › [[Downloads & offline]].
+++

### Where are the books I added? {#new-books}
words: refresh missing rescan scan not showing new files

**For a local folder**, Komalilly checks when you return and once a minute while open. To check now, go to [[Settings]] › [[Accounts & libraries]] and choose [[Rescan]] on the library.

**For Komga**, wait for the server to find your books. Then pull down on Android or press <<F5>> on a computer.

[Still missing books?](#nothing-found)

+++
Server administrators can turn off [[Hide Komga edit and library tools]] under [[Settings]] › [[Library & browsing]], then choose [[Scan library files]] from the library menu.
+++

### How do I select several books? {#select}
words: select multiple bulk several mark download all

Press and hold a cover, then tap others. On a computer, point at a cover and click the circle in its corner. [[Select all]] selects the whole page.

Now you can download the books or mark them as read.

## Downloads and reading offline {#offline}

### How do I download a book or series? {#download}
words: save offline keep device series unread put get tablet phone

Open a Komga book or series and tap {sign:download}. For a series, choose [[Download series]] or [[Download unread]]. Keep reading while it downloads.

Check progress under [[Settings]] › [[Downloads & offline]] › [[Downloads]]. Local books are already on your device.

### Can I read without internet access? {#no-connection}
words: offline airplane travel plane train internet wifi down server gone gray grey aeroplane holiday trip vacation without read reading

Yes. [Download your Komga books](#download) before you leave. Local folders work offline too.

If a server stops responding, Komalilly switches to books on your device. It sends your progress back when the server returns.

+++
Other servers stay available. If one doesn't answer, its books that aren't on your device appear gray. To change the 15-second wait or ask first, open [[Settings]] › [[Downloads & offline]] › [[Go offline automatically when the server is unreachable]].
+++

### Can I choose to go offline? {#go-offline}
words: offline mode manual save data go online stuck

After downloading a book, open [[Settings]] › [[Accounts & libraries]]. Choose [[Account]] on that server and turn on [[Offline mode]]. Choose [[Go online]] to reconnect.

### Will my place sync across devices? {#progress}
words: sync progress synchronize devices page kept another phone offline conflict conflicts newest unread

For Komga books, sign in to the same account on each device. Offline progress syncs later. The most recent place wins.

For local books, your place stays in the folder with the books.

+++
Marking a book unread while offline doesn't sync to Komga.
+++

### How do I free up space? {#free-space}
words: delete downloaded storage full space remove
phrases: phone is full, tablet is full

- Open a book and tap the red trash can, [[Delete downloaded]].
- For a series, tap {sign:download} › [[Delete downloaded series]].
- For finished books, go to [[Settings]] › [[Downloads & offline]] › [[Storage]] › [[Free up space]].

The originals stay on the server. These options leave local libraries alone.

### Where are my downloads? {#download-folder}
words: location folder path sd card storage change uninstall where stored kept files

Komalilly uses its own storage by default. **Android clears that storage when you uninstall the app.**

To keep downloads elsewhere, go to [[Settings]] › [[Downloads & offline]] › [[Storage locations]]. Choose [[Change location]] and pick a folder outside your local libraries.

+++
Existing downloads move too, unless you turn off [[Move downloads when the location changes]]. Keep download folders and library folders separate.
+++

### Can I limit downloads to Wi-Fi? {#wifi}
words: cellular data plan wifi metered roaming

Android already does this. To allow mobile data, turn off [[Download over Wi-Fi only]] under [[Settings]] › [[Downloads & offline]].

Metered hotspots count as mobile data. Reading directly from a server can still use mobile data.

## Several servers and folders {#servers}

### How do I add another server or folder? {#add-more}
words: second multiple two servers more libraries several accounts

Open [[Settings]] › [[Accounts & libraries]] › [[Add]]. Choose [[Another Komga server]] or [[Local library]].

You can use one account per server. [[Home]] and [[Browse]] show your libraries together.

![A server and a local folder in Accounts & libraries](phone-libraries.jpg)

### Can I rename a server or library? {#name-color}
words: rename flower color nickname

Under [[Settings]] › [[Accounts & libraries]], choose [[Name & color]]. Try [[Spin again]] for a flower name or [[Name it yourself]].

### Should I sign out or remove a server? {#sign-out}
words: logout log out delete account server leave

[[Sign out]] keeps the server on your list. You can still read downloads.

After signing out, choose [[Remove]] to take the server off your list. For downloads, choose [[Keep them as local libraries]] or [[Delete them]]. Either way, the server keeps its books.

### How do I remove a local library? {#remove-folder}
words: delete local library take away

Open [[Settings]] › [[Accounts & libraries]] and choose [[Remove]] on the library. Your files stay in the folder. Add it again to see your edits and reading progress.

## Changing the look {#look}

### How do I turn on dark mode? {#dark}
words: night black theme light system lights bright

Under [[Settings]] › [[Appearance]], choose [[Dark]], [[Black]] or [[Light]]. Choose [[System]] to follow your device.

+++
Comic pages have a black background around them unless you turn on [[Reader follows the theme]]. EPUB readers have separate themes.
+++

### How do I make menus and lists larger? {#text-size}
words: large font small read eyes tiny letters

Choose [[Settings]] › [[Appearance]] › [[Text size]] › [[Large]].

Inside a book, [zoom in](#zoom) or [change EPUB text size](#epub-text).

### How do I change colors and cover sizes? {#colors}
words: palette accent color covers bigger smaller corners typeface grid row

Open [[Settings]] › [[Appearance]]. Pick a color under [[Palette]]. Under [[Card layout]], fit fewer covers per row to make them larger. Watch the preview as you go.

![Themes and palettes beside a preview of your shelves](tablet-appearance.jpg)

+++
Try [[Palette strength]], [[Second accent]], [[Heading typeface]], [[Corners]] and [[Badge options]] here too.
+++

## Details and summaries {#details}

### Can I look up a series summary? {#find-details}
words: metadata find details anilist mangaupdates comicvine publisher genre tags information scrape

1. In [[Settings]] › [[Find details]], turn on [[Find details online]] and choose sources.
2. Open the series and tap {sign:find} or choose [[Find details…]] under {sign:more}.
3. Pick the matching series. Check only the details you want and choose [[Save]].

You need administrator access to save details on Komga. Local edits stay beside your books. The book files stay unchanged.

![A series summary and publisher with separate checkboxes](phone-find-details.jpg)

+++
- Try AniList for manga, manhwa and light novels, MangaUpdates for manga, manhwa and manhua, or ComicVine for Western comics with [a free key](#comicvine).
- The sources you pick receive the name you search for when you search.
- For a whole local library, choose [[Find details]] on its card. For Komga, select one library in [[Browse]], reopen the menu and choose [[Library actions…]] › [[Find details for this library…]].
+++

### How do I get a ComicVine key? {#comicvine}
words: api key comics marvel dc western

ComicVine uses a free personal key to count searches per hour. In [[Settings]] › [[Find details]], choose [[How do I get a key?]]. Paste the result under [[ComicVine key]] and choose [[Save and check]]. Only ComicVine receives the key.

### How do I undo a lookup? {#undo-details}
words: revert restore edit wrong mistake correct metadata

Open the series and choose {sign:more} › [[Find details…]] › [[Undo]]. To fix one field, use {sign:more} › [[Edit]].

+++
On Komga you'll need administrator access. Turn off [[Hide Komga edit and library tools]] under [[Settings]] › [[Library & browsing]].
+++

## Privacy, passwords and your files {#privacy}

### Does Komalilly cost anything or collect data? {#free}
words: price free ads tracking account data analytics cost money pay virus safe telemetry spyware changelog license licence source code open update check
phrases: is it free, a virus

No. There are no ads or Komalilly accounts. The app sends nothing to its makers. See the [privacy policy](../privacy/index.html) for what your chosen servers and services receive.

### Does the app save my password? {#passwords}
words: secure safe store credentials remember encrypted keychain encryption api key token

Komalilly never saves your Komga password. [[Keep me signed in on this device]] saves a server sign-in or API key.

For a protected book, you decide whether to check [[Remember this password]]. To clear it, choose [[Settings]] › [[Accounts & libraries]] › [[Passwords of protected books]] › [[Forget]].

+++
Android uses encryption with a key in Android Keystore. Windows uses Credential Manager. Linux uses GNOME Keyring or KWallet. Without either, closing the app ends your Linux sign-in.
+++

### Can Komalilly delete my books? {#files-safe}
words: safe delete lose local library original photos deleted accident lost
phrases: is it safe

No. You can delete copies the app downloaded. Your own books stay in place.

+++
Komalilly writes its own data in `.komalilly` and `series.json`. Even if a Komga administrator removes a library, the book files stay on the server.
+++

### What happens if I uninstall or switch phones? {#uninstall}
words: reinstall backup move transfer reset phone broken new
phrases: get rid of the app

! Uninstalling on Android clears settings, sign-ins and downloads in app storage. To keep downloads, [choose your own folder](#download-folder) first.

Android backup doesn't transfer app data. Keep your local folders, including hidden files, and add them again to recover your place. Komga keeps synced progress on the server.

## Something isn't working {#help list}

### My username or password isn't working {#cant-sign-in}
words: cant sign in login failed wrong invalid credentials cannot refused forgot password working works work api key
phrases: cant login, cant sign in, cannot login, cannot sign in

1. Tap the eye beside your password. Check spaces and capital letters.
2. Try your Komga username and password in a browser at the same address.
3. If that fails too, ask the server owner to reset your password.

For a rejected API key, copy the whole key again or make a new one in Komga's account menu under API Keys.

### I can't reach the server {#cant-reach}
words: connection failed timeout unreachable offline network vpn address wrong not answering home docker reverse proxy authelia authentik cloudflare oidc oauth sso tailscale blocked

1. Check your connection. You may need your home Wi-Fi.
2. Open the server address in a browser on this device. Check the spelling and any number after the colon. Ask the owner if the server is running.
3. On Android 17 or later, allow nearby devices when asked. To change this, open Android settings › Apps › Komalilly › Permissions › Nearby devices.

Seeing [another sign-in page](#sign-in-page)? Complete it in the app. You can still read downloads.

+++
Use the address of the computer running Komga. `localhost` means the device you're using. If something else answers, check the port. Komga normally uses 25600.
+++

### Why does the app ask for https://? {#insecure}
words: allow insecure connections http ssl encryption plain not secure

With `http://`, others on the network could read your password. Ask for an `https://` address on public Wi-Fi or over the internet.

If you're at home using your own home server and accept that risk, turn on [[Allow insecure connections]] for that server.

+++
The switch starts off. It won't bypass certificate checks. Turning it off signs you out of an HTTP server but keeps downloads. Localhost needs no switch.
+++

### What does “Not a safe connection” mean? {#certificate}
words: certificate expired self-signed ssl tls untrusted https wrong date ca private authority lets encrypt

Komalilly couldn't verify the server's certificate, so it stopped to protect your password. Check your device's date and time. If they're right, send the error message to the server owner.

+++
The certificate may have expired, belong to another address or come from an untrusted source. You can't skip the check. Android supports private authorities installed as CA certificates. The desktop app doesn't.
+++

### Why do I have to sign in again? {#sign-in-again}
words: keep signed in remember logged out session expired

Check [[Keep me signed in on this device]] when signing in. If the server ends your session, open [[Settings]] › [[Accounts & libraries]] and choose [[Sign in]] on its card.

If a separate service asks, [sign in on its page](#sign-in-page). On Linux, saving sign-ins requires GNOME Keyring or KWallet.

### A book won't open {#wont-open}
words: cannot open error damaged corrupt format unsupported broken drm book opens opening stuck

Choose [[Try again]], then try another book. If none open, [get help](#still-stuck). If only [EPUB books](#epub-wont-open) fail, check your system's browser components.

| Problem | What to try |
|---|---|
| Incomplete or damaged file | Copy or download it again. |
| Password required | [Open a protected book](#password-book). |
| Copy protection (DRM) | Use the store's app. |
| Split archive | Put all parts together on a computer, unpack and save as one CBZ. |
| Unsupported compression or low memory | Unpack on a computer and save as CBZ. |
| Komga can't open it | Ask the server owner to check the file. |

+++
For a CBZ, zip the pictures and rename `.zip` to `.cbz`. Local libraries can open solid RAR files and protected archives that Komga can't. See [supported formats](#formats).
+++

### A book asks for a password {#password-book}
words: protected locked encrypted archive

Enter the book's password and choose [[Open]]. If you check [[Remember this password]], Komalilly tries it on other protected books too.

Protected CBZ, CBR, CB7 and PDF files need a local library. Protected PDFs require Windows, Linux or Android 15 or later.

### EPUB books won't open {#epub-wont-open}
words: webview epub blank white ebook edge webkit

- **On Android**, enable and update Android System WebView or Chrome.
- **On Windows**, check that Microsoft Edge WebView2 Runtime is installed.
- **On Linux**, check for WebKitGTK 4.1.

On a computer, close any other EPUB first. If only some books fail, switch readers under [[Settings]] › [[Reading]] › [[EPUB books]].

### Pages load slowly or stay blank {#slow}
words: slow loading lag blank page missing try again buffering
phrases: takes forever

Tap [[Try again]]. On a slow connection, [download the book](#download) first. If a downloaded page fails, remove the download and try downloading again.

+++
[[Settings]] › [[Reading]] › [[Clear image cache]] clears cached covers and pages but keeps downloads. Some BMP images and desktop PDF scans in JPEG 2000 won't display.
+++

### My folder looks empty {#nothing-found}
words: empty library no books found missing folder scan not showing
phrases: find my file, find my files

1. Check the [folder layout](#arrange) and [file formats](#formats).
2. Under [[Settings]] › [[Accounts & libraries]], turn on the library and choose [[Rescan]].
3. Choose [[All libraries]] in [[Browse]].

### Komalilly can't find my folder {#folder-gone}
words: sd card usb drive unplugged access permission removed moved choose again

Reconnect the drive or card. In [[Settings]] › [[Accounts & libraries]], choose [[Rescan]]. If you moved the folder or Android withdrew access, use [[Choose folder again]].

### My downloads won't start {#download-waiting}
words: waiting wifi queue stuck failed download

[[Waiting for Wi-Fi]] means downloads will resume on Wi-Fi. To use mobile data, turn off [[Download over Wi-Fi only]] under [[Settings]] › [[Downloads & offline]].

Retry failed downloads under [[Downloads]] on that screen.

### Why is the flower bud moving or changing color? {#bud}
words: breathing ring icon status round button warning red

Movement means the app is fetching something or retrying. A colored ring means a server or folder needs attention. Tap {sign:bud} to see why and choose an action such as [[Try now]] or [[Sign in]].

### Where can I get help? {#still-stuck}
words: update version contact support report bug crash problem email help reset
phrases: who can i ask

Restart Komalilly. Check for updates on the [downloads page](https://github.com/gatewaycd-git/komalilly/releases/latest) or Google Play if you installed it there.

Still stuck? Email [gatewaycd@justatheory.me](mailto:gatewaycd@justatheory.me) with your operating system, what you tried and what happened.

! [[Settings]] › [[Advanced]] › [[Problems]] can help. Read the report before sharing. It may include filenames or your server address.

+++
[[Download and sync logs]] lists download activity. [[Reset all to system defaults]] resets settings but keeps accounts, libraries, downloads and progress.
+++

## Formats, keys and defaults {#reference open}

### Which file formats can it read? {#formats}
words: cbz cbr cb7 cbt zip rar 7z tar pdf epub jpg png webp avif jxl heic supported format types rar5 zstd djvu mobi azw3

Local libraries support these formats. Komga handles files on its own server.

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
- Metadata: `ComicInfo.xml` and Mylar's `series.json`.
+++

### Which keys work in a comic? {#keys}
words: keyboard shortcuts hotkeys arrows computer desktop gamer wasd
phrases: gamer mode

On a computer, <<→>> and <<←>> turn the page and <<Esc>> closes the book. Press <<H>> in the reader to see all the keys.

+++
| Key | [[Paged]] | [[Continuous]] |
|---|---|---|
| <<←>> <<→>> | Page to the left, to the right | Move one screen or scroll sideways |
| <<↑>> <<↓>> | | Scroll or move one screen in horizontal mode |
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
| <<Page Down>> <<Page Up>> | Forward, back |
| <<N>> <<M>> | Previous, next chapter |
| <<B>> <<R>> | Set the bookmark, go back to it |
| <<Space>> | Toggle automatic scrolling. <<A>> faster, <<D>> slower |

**[[Komga EPUB reader]]**

| Key | What it does |
|---|---|
| <<←>> <<→>> | Turn the page |
| <<Space>>, <<Ctrl>> + <<Space>> | Forward, back |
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

Outside a book, the mouse Back and Forward buttons navigate the app. Back closes Settings.
+++

### What are the default settings? {#defaults}
words: default initial reset standard options start

Komalilly starts in the light theme. Comics open one page at a time.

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
- Linux: glibc 2.36 or newer (Debian 12, Ubuntu 23.04, Fedora 37 and later), and OpenGL. Flatpak support on older systems is untested.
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
