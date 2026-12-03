# Komalilly privacy policy

Last updated: 2 December 2026

Komalilly is a free, open-source reader for comics, manga and books, made by justatheory.me llc ("we"). This policy
covers the Komalilly apps for Android, Windows and Linux, from any source: Google Play, F-Droid, or a download from
the project's own pages.

## In short

**We receive nothing from you.** There is no Komalilly account, no analytics, no advertising, no tracking and no crash
reporting. The app never sends anything to us. Everything it knows stays on your device, or goes only to the
servers and services you choose to use, as described below.

## What the app connects to

### Your Komga servers

Komalilly reads from [Komga](https://komga.org) servers that you add yourself, usually your own or a friend's. To
each server you add, the app sends your username and password to sign in, and from then on what reading needs: which
books you open, your reading progress, the details you edit and the covers you upload. Nothing from one server is sent
to another. Whoever runs a server can see what is sent to it; their own privacy practices apply there.

**Plain http is off by default.** An address starting with `http://` is refused unless you switch on "Allow plain
HTTP". If you do, everything sent to that server, your password included, travels unencrypted and can be read by
anyone on the network between you and it.

### Find details (Google Play and download builds only; not in the F-Droid build)

Find details looks up series and book information online. It is **off until you switch it on**, and each source is
off until you switch that source on. When you use it, the app sends the title or search words of the series or book
you are looking up to the sources you switched on:

- **AniList** (`graphql.anilist.co`)
- **MangaUpdates** (`api.mangaupdates.com`)
- **ComicVine** (`comicvine.gamespot.com`), together with your own ComicVine API key, which is sent to ComicVine only

Cover pictures of the matches are fetched from those services too. Like any website, they see your device's internet
address when it asks them something. Their own privacy policies apply to what they receive. The details you choose to
save go to your Komga server, or for a local library into a `.komalilly` folder next to your books; never into the
book files.

### Links you open

Links in the app (to a source's page, the project's pages, or Komga's documentation) open in your browser only when
you tap or click them. The browser's privacy practices apply from there.

### Not available in this version

Komf metadata servers and image upscaling, which would download its parts from GitHub, are greyed out in this version.
If a later version turns them on, this policy will say what they send first.

### What books cannot do

The pages of an EPUB book cannot reach the internet or run their own code: the reader blocks both.

## What stays on your device

- Server addresses, the sign-ins the servers give back (cookies and API keys) and your ComicVine key
- Settings, reading progress, downloaded books, and saved copies of covers and pages
- For local libraries: the books stay where they are; the app reads them and keeps its own index on the device

This stays until you log out, remove a server or library, delete downloads, or uninstall the app. On a computer,
sign-ins are kept in the system's password store, and the app keeps a log of its last run in its own folder, for
you to look at if something goes wrong; the log is replaced at every start and never sent anywhere.

**Nothing is backed up by the app.** On Android, cloud backup and phone-to-phone transfer take nothing from Komalilly.

If the app crashes, the error is shown on your screen and nowhere else.

## Android permissions

- **Internet and local network:** to reach the servers and services above, including servers on your home network
- **Notifications:** to show the progress of downloads; you can refuse them and downloads still work

Folders and files are reached only through the ones you pick in Android's file picker.

## App stores and download pages

Google Play, F-Droid and the sites the app is downloaded from may record installs and downloads under their own
privacy policies. We receive no personal information from them.

## Children

The app collects nothing from anyone, children included.

## Changes

Changes to this policy are made in this file, with the date at the top updated. Its full history is kept in the
project's source repository.

## Contact

Questions about privacy in Komalilly: gatewaycd@justatheory.me
