# Versions of Komalilly

What is new in each version, the newest at the top.

## 1.2.63 (30 December 2026)

- A server behind a sign-in service (Cloudflare Access, Authelia, Authentik) can be signed in to on the
  service's own page, which opens in the app. The app stays signed in there as long as the service allows it.
- When the service's session runs out, the app renews it by itself. If the service wants its page used again, the app
  says so and has a Sign in button; until then downloads can be read, and the pages read are sent later. **Renew sign-ins
  automatically**, on the Account page in Settings, turns the renewing off.
- A server behind a sign-in service such as Cloudflare Access can be used with a token, under Advanced on the
  sign-in form. Cloudflare Access and Pangolin only need the two parts of the token; for another service, the names and
  values of its headers. They are sent to that server only.
- Where such a service takes Komga's password for its own (Authelia does), the form says so and asks for an API key.
- An API key stays with its server. Where a sign-in page stands in front of the server and sent the app on to its own
  address, the key went along to it.
- A reading place or an edit that a sign-in page in front of the server turned away is said to be that. It was an
  unexplained error.
- The sign-in form has an X at the top right. It opens the app without signing in, or goes back to where the form was
  opened from. Adding a local library has one too.
- The app could close by itself while covers were loading, on phones and tablets.
- On devices with the three navigation buttons, the sign-in pages ran on behind them, and a message could be hidden there.
- A check of a folder made by itself could remove the library of its loose books, with the places in them, when the
  books couldn't be listed just then. The files themselves were never touched.
- On a computer, **Libraries** in the sidebar is now **Browse**, as on phones, with **Series** and **Books** under it.
  Libraries are picked with the button on the Browse page. A server that needs you is shown by the Komalilly button.
- A row just added to Home could be saved without a name when the editor was left at once.
- Continuous mode: scrolled quickly past very short books on a slow device, the reader could lose track of the book it
  was in and no longer save your place.
- On a computer, the mouse's Back and Forward buttons go through the pages, also from one part of the sidebar to
  another. In Settings, Back closes it. An open book leaves them alone.
- On a computer, a second Komalilly button no longer comes up beside Customize while Home refreshes. The one in the top
  bar shows it.
- On a computer, the app starts faster: Home is there after about two thirds of the time. This goes for the installed
  app (.msi, .deb, .rpm), left in the folder the installer puts it in.
- On a computer, the app could close with an error when a menu or tooltip went away at the wrong moment.
- **How local libraries work** is now a short manual, in plainer words. Two more example folders show how a folder of
  pictures becomes a book, and why books are missing when a folder one level too high was picked.
- **Shorter texts** all over the app. Some also said something that wasn't so, such as a button that isn't there, or how
  many pages are loaded ahead.
- The menus of books and series no longer hold any call that deletes files on the server. No button ever led to it.
- **Panels mode**, a switch in the comic reader: it goes from one panel to the next, and stays on until switched off.
  A small panel finder of our own does it, nothing to download. It also finds panels that lie on a larger picture.
  It reads them row by row, from the side the reading direction says. Pages it can't make out are shown whole.
- In Panels mode, going back from the first panel of a book left the screen black.
- A reading direction picked in the reader stays while the book is open. For a series with one of its own, it was lost
  when the reader type changed.
- ONNX Runtime is gone, and with it the enlarging of pages. What the app had downloaded for it is deleted, which can
  free hundreds of MB.
- Komf is gone from the app, with its entries in the menus and its line in Settings, greyed out until now. Komf itself
  goes on working with Komga. Its browser extension and web page are no longer made here.

## 1.1.55 (26 December 2026)

- **Jump to another issue without leaving the reader.** The covers of the series come up at the top together with the
  reader's controls. Touch them and they grow; swipe along them, tap the one you want, and its Open button takes you
  there. The issue you leave keeps its place. Read and downloaded ones are marked, a long series has a slider, and a
  book opened from a read list shows that list. In all readers: comics, and both for EPUB books.
- **CB7 and CBT comics open**, in folders on the device and from other apps, like CBZ and CBR. A CB7 with a password asks
  for it. One packed so tightly that this device hasn't the memory to unpack it says so.
- With a mouse, the rows on Home and on the pages of books and series move easily. Point at a row and an arrow shows at
  each side that has more; or hold the mouse button down and drag the row. Only Shift and the wheel moved them.
- On a computer, the password of a protected book can be typed at once, and again after a wrong one, without clicking the
  field first.
- On a computer, the arrow keys turn the pages of an EPUB as soon as it opens, and after you come back from another
  window. They did nothing until the page was clicked.
- Going to full screen from Home or a library holds the window up only half as long on a wide monitor, or less. All
  the covers that came into view were made in one go; now a few are made at a time.
- The app is in English on every device. Where a device is set to Chinese or Russian, it used to be a mix of that
  language and English, because less than half of the texts were translated. Those languages come back once they are
  complete.
- Signing in works again after reading offline, and after a sign-in that ran out, when books of that server are on the
  device. It said "That didn't work. Please try again." until the app was closed and opened again.
- The sign-in form stays when you type in it. Without "Keep me signed in", the first letter of the password brought up
  the welcome page instead, each time the app was opened.
- In the ッツ EPUB reader, a tap or click in the middle of the page opens the bar with the controls, as in the other
  readers. Only the top edge did, which was hard to find. The first book opens with the bar and says so.
- A new EPUB opens at its start in the ッツ reader. From a server it opened about a page further on, past the cover.
- The ッツ reader opens a book where you left it, also in a chapter that has the same words more than once ("No.", or
  "* * *" between scenes). It could go back to where they stand first.
- In both EPUB readers, Back on Android and Escape close what is open first: the covers, the bar, the contents or the
  settings, and only then the book. Back closed the book at once, and so did Escape until the page was clicked.
- The page is no longer left dimmed when the contents of the ッツ reader are closed with Escape.
- The settings of the ッツ reader open at the top. Far into a book they opened halfway down. Closing them leads back to
  the same place, also where the place wasn't saved yet.
- A downloaded book no longer waits half a minute for a server that hangs. After five seconds it opens with what the
  device knows, and the place you read up to is kept there and sent later.
- Leaving an EPUB while the server hangs takes a second at most. The page stayed gray for up to half a minute.
- An EPUB that can't be loaded says why, with a button to try again. The readers went on waiting, or opened the book at
  its start.
- On the computer, Escape closes the list of recent downloads, and so does its own button. The list is as high as its
  contents and no longer covers the button in a low window.
- The open-source licenses page links to Komalilly's own source code.
- Every text of the app can be translated now, those of the EPUB readers too. Whoever would like to help finds out how in
  [translations/README.md](translations/README.md). New languages come in once they are complete.
- Editing the shelves on Home: the menus say what they mean ("Number of books", "Is in the last") instead of names from
  the app's code ("BookCount", "IsInLast").
- Rows of buttons and choices keep their places in every language and with large text. Where the words don't fit, a button
  shows its icon alone in the same spot or a long word is cut; nothing moves to a row of its own.
- The buttons under the list of shelves (Customize, on Home) are always in view. On a low screen or with large text they
  were below its edge and could not be reached.
- With two pages side by side, keys, clicks and taps go on by one page, as swipes do: the cover, page 2 on the right,
  2 and 3, 3 and 4. They went on by both, so a picture over two pages could be missed.
- Changing the page layout in the comic reader (D on a computer) goes straight from two pages to the one being read. For a
  moment it showed the other one of the two first, as if it had turned the page.
- The preview in Settings > Appearance stays in view on shorter phones too, while the settings scroll under it. It had
  grown a little, and on a phone with a 16:9 screen that was enough for it to scroll away.
- All texts are in US English. Some said "colour" or "cancelled" where others said "color". A few are clearer too: the app
  "no longer has access" to a folder, where it said it "may no longer read" it.

## 1.0.809 (25 December 2026)

Fixes, most of them found in a full review of the app and in tests on seven devices.

**On the computer**

- Downloaded and local PDFs open: in the packages of 1.0.638 none of them did, though the same PDF could be read from
  the server. The packages' own files are tested now, not only the code they are made from.
- Black-and-white scans in PDFs (JBIG2, as scanning programs save them) are shown. A page that can't be shown says so,
  instead of being white.
- A page in CMYK or with 16 bits for each colour no longer ends the app.
- A cancelled download stays cancelled.
- Full screen works on Windows, where F11 only made the window flicker. F11 and Alt+Enter switch it on and off in every
  window, and there are buttons for it at the top and in the comic reader's controls.
- Escape closes what is open, then leaves full screen, and then the book, in every reader.
- On Windows, closing an EPUB after full screen no longer freezes the app, and an EPUB that can't be shown says why,
  where the app ended or the window stayed black. On Linux, an EPUB left while it was opening could end the app.
- A book opened from a folder just as the app's last window closes is shown. It was lost, or the app said that it was
  running already.
- The keyboard works at once in a window that opens or comes to the front. Now and then Escape and the arrow keys did
  nothing in an EPUB until its page was clicked.
- The comic reader shows how pages turn, and has a Gamer Mode, whose keys are explained when it is first used.

**Reading**

- Swiping turns the page as the finger goes, and two pages side by side open like a printed book.
- Changing the page layout keeps the page being read.
- The card between two books is there in continuous mode too, and turning the device keeps it.
- A blank page no longer keeps an EPUB from opening, and Crop borders no longer hides one.
- Turning pages quickly leaves Komga on the last one, and a book marked as unread on Komga stays unread.
- Books can be read from the server when the device is full.

**Browse, lists and editing**

- Browse keeps its place, its search and what was chosen, and lists the books a scan finds while it is open.
- Offline, search, filters and orders give the same answers as Komga.
- Editing several books or series changes only what was edited. Read lists and collections keep the order of what isn't
  on screen, and show a new name at once.
- Dialogs with text fields keep still while something is typed.

**Servers, downloads and libraries**

- A failed download says why, wherever you are, and replacing a download never loses both copies.
- A book downloaded on its own page can be read from there when the server goes away right after. The page said "Not
  available right now".
- When Komga finds new books while the app copies its lists, the copy goes on. When it makes a new cover while the book
  is downloaded, the download does.
- The `http://` and `https://` button before an address really changes the address.
- Without any library the app stays open and leads to setting one up.

## 1.0.638 (20 December 2026)

- The README says near the top that most of the code added to Komelia was written with an AI coding assistant.

## 1.0.637 (20 December 2026)

- Settings › Advanced, and every entry in the fault log, showed the version as 0.20.0, Komelia's number, which was
  still typed into the code. The version the app shows is now written by the build from the same line as Android's and
  the desktop packages' version (`gradle/libs.versions.toml`), so they can no longer differ. Test: `AppVersionTest`.

## 1.0.636 (20 December 2026)

The first version of Komalilly, for Android, Windows and Linux. Everything in the README's list of what it does is in
it; how it differs from Komelia 0.20.0, the version it was made from, is in
[CHANGES-FROM-KOMELIA.md](CHANGES-FROM-KOMELIA.md).

Its number: 1.0 is the first set of features, and 636 counts the changes made to Komelia to get here. How the
numbers go on from here is in the README's [Roadmap](README.md#roadmap).
