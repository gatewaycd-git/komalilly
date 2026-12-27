# Komalilly privacy policy

Last updated: 27 December 2026

Komalilly is a free, open-source reader for comics, manga and books, made by justatheory.me llc ("we"). This policy
covers the Komalilly apps for Android, Windows and Linux, from any source: Google Play or a download from
the project's own pages.

## In short

**We receive nothing from you.** There is no Komalilly account, no analytics, no advertising, no tracking and no crash
reporting. The app never sends anything to us. Everything it knows stays on your device, or goes only to the
servers and services you choose to use, as described below. **Sign-ins and the passwords of protected books are kept only if
you agree to it.**

## What the app connects to

### Your Komga servers

Komalilly reads from [Komga](https://komga.org) servers that you add yourself, usually your own or a friend's. To
each server you add, the app sends your username and password, or your API key, to sign in, and from then on what
reading needs: which books you open, your reading progress, the details you edit and the covers you upload. Nothing from one server is sent
to another. Whoever runs a server can see what is sent to it; their own privacy practices apply there.

**Plain http is off by default.** An address starting with `http://` is refused unless you switch on "Allow
insecure connections" for that server. If you do, everything sent to that server, your password included, travels
unencrypted and can be read by anyone on the network between you and it.

**A sign-in service in front of a server** (such as Cloudflare Access, Authelia or Authentik) shows its own page inside
the app. What you type there goes to that service, not to us, and the app doesn't read it. The app keeps the cookies the
service gives, sends them only to it and to that server, and uses them to renew the sign-in when it runs out. If you use a
token instead, it is sent to that server only.

### Find details (Google Play and download builds)

Find details looks up series and book information online. It is **off until you switch it on**, and each source is
off until you switch that source on. When you use it, the app sends the title or search words of the series or book
you are looking up to the sources you switched on:

- **AniList** (`graphql.anilist.co`)
- **MangaUpdates** (`api.mangaupdates.com`)
- **ComicVine** (`comicvine.gamespot.com`), together with your own ComicVine API key, which is sent to ComicVine only

Cover pictures of the matches are fetched from those services too. Like any website, they see your device's internet
address when it asks them something. Their own privacy policies apply to what they receive. The details you choose to
save go to your Komga server, or for a local library into small files next to your books (see "Files next to your
books" below); never into the book files.

### Links you open

Links in the app (to a source's page, the project's pages, or Komga's documentation) open in your browser only when
you tap or click them. The browser's privacy practices apply from there.

### Not available in this version

Komf metadata servers and image upscaling, which would download its parts from GitHub, are greyed out in this version.
If a later version turns them on, this policy will say what they send first.

### What books cannot do

The pages of an EPUB book cannot reach the internet or run their own code: the reader blocks both.

## What stays on your device

- Server addresses and usernames, and your ComicVine key if you enter one
- Settings, reading progress, downloaded books, and saved copies of covers and pages
- For files you open from another app: the title, the cover and your place in the book
- A list of the last 20 faults of the app, in Settings › Advanced › Problems, with their technical text. It is there for
  you to read, copy or clear; the app sends it nowhere
- For local libraries: the books stay where they are; the app reads them and keeps its own index on the device

### Files next to your books

Book files are never changed. Two kinds of small text files are written beside them, so that what they say stays with the
books and other programs can read it:

- **A `.komalilly` folder**, next to downloaded books and in the folders of a local library: the details of the series and
  books, your changes to them, and your place in each book. For downloads also the address of the server they came from
  and the names of its libraries, so that the folder can be added again after the app was reinstalled.
- **`series.json`**, in a series' folder of a local library, when you change the series' title, summary, publisher,
  status or number of books. This is the file the comic manager Mylar uses and Komga reads. If there is one, only those
  entries in it are changed; one that can't be read is left alone. If there is none, it is made.

Whoever can open the folder can read these files. Komalilly sends them nowhere.

### Passwords and sign-ins

**Nothing here is kept unless you agree to it.** The boxes for it are never ticked in advance.

- **The password of a Komga server is never saved.** It is sent to that server once, when you sign in. If you tick
  "Keep me signed in on this device", the app keeps the sign-in the server gives back (a cookie). If you don't, you are
  signed out when the app is closed.
- **A Komga API key**, if you sign in with one instead of a password, is sent to that server with every request. The key
  itself is kept on the device only if you tick "Keep me signed in on this device", and is removed when you sign out of
  that server. If you don't tick it, it is forgotten when the app is closed.
- **The cookies or token of a sign-in service** in front of a server are kept only if you tick "Keep me signed in on this
  device", and are removed when you sign out of that server. If you don't tick it, they are forgotten when the app is
  closed.
- **The password of a protected book** (CBR, CBZ, CB7 or PDF) is used until the app is closed. If you tick "Remember this
  password", it is kept on the device and tried on your other protected books too. You can have all of them forgotten in
  Settings › Accounts & libraries.
- **Your ComicVine key** is kept when you save it in Settings, and removed when you remove it there.

On Android these are encrypted (AES-256) with a key in the Android Keystore, which belongs to Komalilly on that device
and can't be copied from it. On a computer they are in the system's own password store: Windows Credential Manager,
GNOME Keyring or KWallet. A computer without one keeps them only until the app is closed.
If that store refuses to delete one you wanted forgotten, the app notes which one it was (never the password or key
itself), stops using it, and deletes it when the store allows it.

### How long

What stays on your device stays until you sign out, remove a server or library, delete downloads, or uninstall the app.
Files next to the books of a local library stay there with your books until you delete them. On a computer
the app also keeps a log of its last run in its own folder, for you to look at if something goes wrong; the log is
replaced at every start and never sent anywhere.

**Nothing is backed up by the app.** On Android, cloud backup and phone-to-phone transfer take nothing from Komalilly.

If the app crashes, the error is shown on your screen and added to the list of problems on your device. It goes nowhere
else.

## Android permissions

- **Internet:** to reach the servers and services above
- **Local network ("Nearby devices", Android 17 and newer):** to reach a server on your home network. You are asked when
  you connect to one; everything else works without it
- **Notifications:** to show the progress of downloads; you can refuse them and downloads still work

Folders and files are reached only through the ones you pick in Android's file picker.

## App stores and download pages

Google Play and the sites the app is downloaded from may record installs and downloads under their own
privacy policies. We receive no personal information from them.

## Children

The app collects nothing from anyone, children included.

## Changes

Changes to this policy are made in this file, with the date at the top updated. Its full history is kept in the
project's source repository.

## Contact

Questions about privacy in Komalilly: gatewaycd@justatheory.me
