# Komalilly

> [!WARNING]
> **Komalilly is free. If anyone charges you for it, you are being scammed.**
> Get it here, from the [releases](https://github.com/gatewaycd-git/komalilly/releases/latest), or on
> [Google Play](https://play.google.com/store/apps/details?id=app.komalilly.garden).

Komalilly is a reader for comics, manga and books. It connects to a [Komga](https://komga.org) server to browse and
read your library, downloads books to read offline, and can also read folders of files on the device itself, with no
server at all. It runs on Android; desktop (Windows, Linux) and web builds are in the repository too.

Most of the code Komalilly added to Komelia, with its tests and documents, was written with an AI coding assistant,
directed and checked by the maintainer and tested on real devices. Nearly every commit since the fork names it as
co-author.

- **Read:** comics and manga page by page or as a continuous strip; EPUB books in two readers; PDF
  and folders of images.
- **Komga:** Home shelves, Browse with filters and an A–Z strip, series and book pages, collections and read lists,
  reading progress kept in step with the server. A server behind a sign-in page (Cloudflare Access, Authelia,
  Authentik) opens too: sign in on that page inside the app, or use a token.
- **Offline:** download single books or whole series; offline the app keeps working with what is on the device and
  sends reading progress back when the server is reachable again.
- **Local libraries:** pick a folder on the device and its series and books show up next to Komga's, read in place,
  never copied, moved or deleted.
- **Open with:** on Android, open a CBZ, CBR, CB7, CBT, PDF or EPUB from another app, such as Files, and go back to it
  when you are done; on a computer, double-click a CBZ, CBR, CB7, CBT or EPUB and it opens in a window of its own.
- **Your look:** light, dark and black themes, palettes, typefaces, cover sizes and badges.

## What it runs on

- **Android 8.0 or newer**, phones and tablets.
- **Windows 10 or 11**, 64-bit (the .msi installer; tested on Windows 11).
- **Linux**, 64-bit Intel or AMD (no ARM build), with glibc 2.36 or newer: Debian 12 or newer, Ubuntu 23.04 or newer
  (24.04 LTS included), Fedora 37 or newer, Linux Mint 22, and current rolling releases such as Arch. Ubuntu 22.04,
  Mint 21 and RHEL, Rocky or Alma 9 are too old for the .deb, .rpm, AppImage and .tar.gz; the Flatpak brings its
  own libraries and should run there, but hasn't been tried. The computer needs OpenGL (libGL); the app says so in
  plain words if it's missing. Tested on Debian 12 and Ubuntu 24.04.

## Roadmap

A version is Major.Feature.Patch. Feature goes up when the next feature on this list is done and works; Patch counts the
commits since the last release:

- **The feature is done:** Feature goes up by one, and Patch is the number of commits since the last release.
- **It isn't, but a release is needed:** Feature stays, and that number is added to the last Patch.

Merges count, and so does the commit that sets the version. `python packaging/next-version.py` works the number out
(`--feature-done` when it is). In 1.1.55 and 1.2.63, Patch was counted from a later commit than the last release, so it is
lower than this rule makes it.

| Version | What it brings | State |
| --- | --- | --- |
| **1.0** | The first release: everything listed above. Here and on Google Play. | 1.0.809, released on 25 December 2026 |
| **1.1** | Jump to another issue of the series without leaving the reader. CB7 and CBT comics. Ready for translations: every text in the app can be translated, so later versions can come in other languages. | 1.1.55, released on 26 December 2026 |
| **1.2** | Servers behind a sign-in page (such as Authelia, Authentik or Cloudflare Access): sign in on that page inside the app, or give the app the service's token, instead of being locked out. Reading comics panel by panel, with a small panel finder of our own in place of ONNX Runtime (experimental). Komf comes out of the app. | 1.2.63, released on 30 December 2026 |
| **A later 1.X** | Komalilly for the Mac. | Planned |

What is new in each released version is in [CHANGELOG.md](CHANGELOG.md).

## About this fork

Komalilly (app ID `app.komalilly`; the build for Google Play is `app.komalilly.garden`) is a modified fork of [Komelia](https://github.com/Snd-R/Komelia) by Snd-R,
distributed under the same [Apache License 2.0](LICENSE). It is not affiliated with or endorsed by the Komelia
project. Files changed from Komelia carry a "Modified in this fork" notice at the top; files added by the fork are new
work under the same license and are marked "Added in this fork". Exceptions: database migrations already shipped (the
offline database's V2 to V5) stay byte for byte as they first ran, because the database checks each applied
migration's checksum and editing one would stop existing installs from starting; generated files (the detekt baseline,
library lists) and verbatim copies of other projects' licence texts carry no notice.

**Point of departure:** Komelia release **0.20.0**, commit
[`9216fd18`](https://github.com/Snd-R/Komelia/commit/9216fd18dec1a36ba42e7d810f47210a41d8ad99) (26 September 2026),
tagged `komelia-0.20.0` in this repository. Everything after it is this fork's own work and nothing from Komelia has
been merged since. No effort is made to keep the code mergeable with Komelia. The app shows the same point of
departure in Settings > Advanced > "Based on Komelia by Snd-R".

Every change made since, up to version 1.0.636, is listed in [CHANGES-FROM-KOMELIA.md](CHANGES-FROM-KOMELIA.md); what is
new in each version from there on is in [CHANGELOG.md](CHANGELOG.md).

## Translations

Komalilly is in English only for now, but every text of it can be translated: no programming needed, see
[translations/README.md](translations/README.md). A language is added once it is complete. The Chinese and Russian texts
from Komelia, made on [Weblate](https://hosted.weblate.org/engage/komelia/), cover less than half of the app, so they wait in
[translations/unfinished](translations/unfinished) and would be a good start.

## Building

Komalilly can be built for Android, Windows and Linux. Each app needs its native libraries first: C and C++ code that
opens pictures and books, built in Docker. That takes a while the first time (on eight processor cores 5 to 20 minutes
each, after the downloads) and only has to be done again when that code changes.

### What you need

- **Linux.** On Windows, use WSL 2 and keep the source in its own file system (your home folder there, not `/mnt/c`):
  the native libraries don't build in a Windows folder. Only the .msi is made in Windows itself.
- **16 GB of memory**, and free space: 25 GB for one app, 50 GB for all three.
- **Git** and **Docker** (for WSL 2, Docker Desktop).
- **JDK 21**, such as [Eclipse Temurin](https://adoptium.net). Not Oracle's: it lacks the Shenandoah garbage collector,
  and the desktop app doesn't start without that.
- **Node.js 22** or newer, with npm, for the EPUB readers.
- **For Android**, the Android SDK's command-line tools, with `ANDROID_HOME` set to the SDK's folder and the licences
  accepted (`sdkmanager --licenses`). Gradle downloads the rest of the SDK itself.

Get the source with its submodules, and run everything below in its folder:

```
git clone --recurse-submodules <address of this repository> komalilly
cd komalilly
```

The build containers work as user 1000. If `id -u` shows another number, add `-u $(id -u):$(id -g)` after
`docker run --rm` below.

### Android

```
docker build -t komelia-build-android . -f ./cmake/android.Dockerfile
docker run --rm -v .:/build komelia-build-android aarch64
docker run --rm -v .:/build komelia-build-android x86_64
./gradlew android-aarch64_copyJniLibs android-x86_64_copyJniLibs
./gradlew buildEpubReaders
./gradlew :androidDebug
```

The APK is in `komelia-app/androidApp/build/outputs/apk/debug`. `aarch64` is for phones and tablets, `x86_64` for
emulators. For phones and tablets alone, leave out the `docker run` line and the copy task with `x86_64`, and add
`"-Psnd.android.abi=arm64-v8a"` to the last command.

For a release, see [Signing an Android release](#signing-an-android-release).

### Windows

In Linux or WSL:

```
docker build -t komelia-build-windows-x86_64 . -f ./cmake/windows-x86_64.Dockerfile
docker run --rm -v .:/build komelia-build-windows-x86_64
./gradlew windows-x86_64_copyJniLibsComposeResources
```

The libraries are now in `komelia-app/desktopApp/desktopUnpackedResources`. The rest happens in Windows, which needs
its own Git, JDK 21 and Node.js. Clone the repository there too, again with its submodules, copy that folder to the
same place in it, and run in PowerShell:

```
./gradlew buildEpubReaders
./gradlew :desktopMsi
```

The installer is in `komelia-app/desktopApp/build/compose/binaries/main-release/msi`. To start the app without
installing it, run `./gradlew :desktopRun`.

### Linux

```
docker build -t komelia-build-linux-x86_64 . -f ./cmake/linux-x86_64.Dockerfile
docker run --rm -v .:/build komelia-build-linux-x86_64
./gradlew linux-x86_64_copyJniLibs
git submodule update --force
git restore komelia-epub-reader
packaging/build-linux.sh
```

The packages (.deb, .rpm, AppImage, .tar.gz and Flatpak) and their checksums are in `build/packages`. They hold the
commit you have checked out. Commit your own changes before the two `git` lines: those undo what the builds themselves
change in the source, and would undo your work there too. The Flatpak is built in a container with extra rights;
`NO_FLATPAK=1 packaging/build-linux.sh` leaves it out.

To start the app without making packages, run this after the `linux-x86_64_copyJniLibs` line:

```
./gradlew buildEpubReaders
./gradlew :desktopRun
```

That needs the C++ library of GCC 14 or newer. Ubuntu 24.04 and Debian 13 have it, Debian 12 doesn't; the packages
bring their own.

### Signing an Android release

`./gradlew :androidRelease` makes the release APK, in `komelia-app/androidApp/build/outputs/apk/release`. Android only
installs it when it is signed, so give Gradle a file with your signing settings:

```
./gradlew :androidRelease "-Pkomalilly.signing=<settings file>"
```

The file has the lines `storeFile=` (your key store; a relative path starts at this file's folder), `storePassword=`,
`keyAlias=` and `keyPassword=`. Keep it, and the key, outside the repository.

Google Play takes an app bundle instead, which ends up in `komelia-app/androidApp/build/outputs/bundle/release`:

```
./gradlew :komelia-app:androidApp:bundleRelease "-Psnd.android.variant=play" "-Pkomalilly.signing=<settings file>"
```

### Checking a downloaded APK

`apksigner verify --print-certs <apk>` shows who signed an APK. Komalilly's own APKs have a certificate with this
SHA-256 fingerprint (app stores sign with keys of their own):

`F8:A7:20:87:E2:CA:5E:05:E4:D4:05:AB:FB:9C:7D:AE:F5:42:07:88:72:27:1C:90:65:BC:33:B5:F8:84:15:8A`

### Testing on devices

[`Tools/komalilly-screen-driver`](Tools/komalilly-screen-driver/README.md) uses the app on real Android devices or
emulators and checks what it does. It needs only `adb` and Python; tests are short YAML files, and its README says how
to write and run them.

