# Komalilly

> [!WARNING]
> **Komalilly is free. If anyone charges you for it, you are being scammed.**
> The only places to get it are Google Play, F-Droid and this repository. It isn't in the two stores yet: until this
> line is gone, a Komalilly you find there isn't ours.

Komalilly is a reader for comics, manga and books. It connects to a [Komga](https://komga.org) server to browse and
read your library, downloads books to read offline, and can also read folders of files on the device itself, with no
server at all. It runs on Android; desktop (Windows, Linux) and web builds are in the repository too.

- **Read:** comics and manga page by page or as a continuous strip; EPUB books in two readers; PDF
  and folders of images.
- **Komga:** Home shelves, Browse with filters and an A–Z strip, series and book pages, collections and read lists,
  reading progress kept in step with the server.
- **Offline:** download single books or whole series; offline the app keeps working with what is on the device and
  sends reading progress back when the server is reachable again.
- **Local libraries:** pick a folder on the device and its series and books show up next to Komga's, read in place,
  never copied, moved or deleted.
- **Open with:** open a CBZ, CBR, PDF or EPUB from another app, such as Files, and go back to it when you are done
  (Android).
- **Your look:** light, dark and black themes, palettes, typefaces, cover sizes and badges.

## About this fork

Komalilly (app ID `app.komalilly`; from F-Droid `app.komalilly.meadow`, from Google Play `app.komalilly.garden`) is a modified fork of [Komelia](https://github.com/Snd-R/Komelia) by Snd-R,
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

Every change made since, up to version 1.0.0, is listed in [CHANGES-FROM-KOMELIA.md](CHANGES-FROM-KOMELIA.md); what is
new in each version from there on is in [CHANGELOG.md](CHANGELOG.md).

## Translations

Komalilly's own texts are English only for now. Texts inherited from Komelia keep Komelia's translations, made on
[Weblate](https://hosted.weblate.org/engage/komelia/).

## Building
For a complete, working Android debug build, see the CI workflow in `.gitea/workflows/android-debug.yml` and its
image `.gitea/ci/Dockerfile`. The steps below are inherited from Komelia and still apply (the Gradle tasks and Docker
files keep their Komelia names).

Clone with all git submodules (`git clone --recurse-submodules <this repository>`), or after a plain clone run
`git submodule update --init --recursive`.

Requires jdk 17 or higher\
Android and JVM targets require C and C++ compiler for native libraries and Node.js for epub readers build.\
Recommended way to build is by using docker images that contain all required build dependencies.\
If you want to build with system toolchain and dependencies try running:\
`./gradlew komeliaBuildNonJvmDependencies` (Linux Only)

### Desktop app
Replace <*platform*> placeholder with your target platform. \
Available platforms include: `linux-x86_64`, `windows-x86_64`

- `docker build -t komelia-build-<platform> . -f ./cmake/<platform>.Dockerfile `
- `docker run -v .:/build komelia-build-<platform>`
- `./gradlew <platform>_copyJniLibs`
- `./gradlew buildEpubReaders`

Then choose your packaging option:
- `./gradlew :desktopRun` to launch desktop app
- `./gradlew :desktopJar` output in `./komelia-app/desktopApp/build/compose/jars`
- `./gradlew :desktopDeb` output in `./komelia-app/desktopApp/build/compose/binaries`
- `./gradlew :desktopMsi` output in `./komelia-app/desktopApp/build/compose/binaries`

### Android app
Replace <*arch*> placeholder with your target architecture.\
Available architectures include:  `aarch64`, `armv7a`, `x86_64`, `x86`

- `docker build -t komelia-build-android . -f ./cmake/android.Dockerfile `
- `docker run -v .:/build komelia-build-android <arch>`
- `./gradlew <arch>_copyJniLibs`
- `./gradlew buildEpubReaders`

Then choose app build option:

- `./gradlew :androidDebug` output in `./komelia-app/androidApp/build/outputs/apk/debug`
- `./gradlew :androidRelease` output in `./komelia-app/androidApp/build/outputs/apk/release`

A release build is signed only when Gradle is told where the signing settings are: `-Pkomalilly.signing=<file>` (or
`komalilly.signing=<file>` in your own `~/.gradle/gradle.properties`, or the environment variable `KOMALILLY_SIGNING`).
The file holds `storeFile`, `storePassword`, `keyAlias` and `keyPassword`; keep it, and the key, outside the repo.
Without it the release APK is left unsigned.

Komalilly's own APKs are signed with the certificate whose SHA-256 fingerprint is
`F8:A7:20:87:E2:CA:5E:05:E4:D4:05:AB:FB:9C:7D:AE:F5:42:07:88:72:27:1C:90:65:BC:33:B5:F8:84:15:8A`
(`apksigner verify --print-certs <apk>` shows it). F-Droid and Google Play sign with keys of their own.


### Testing on devices

[`Tools/komalilly-screen-driver`](Tools/komalilly-screen-driver/README.md) uses the app on real Android devices or emulators and checks what
it does. It needs only `adb` and Python; tests are short YAML files, and its README says how to write and run them.

### Komf web UI (Wasm)
run `./gradlew :komfWebUI` output will be in `./build/komf-webui`

### Komf browser extension (Wasm)
for chrome `./gradlew :komfExtensionChrome` \
for firefox `./gradlew :komfExtensionFirefox` \
output archive will be in `./komelia-komf-extension/app/build/distributions`