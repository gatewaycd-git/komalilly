# Play Console answers: a draft

Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".

Drafted 18 December 2026 for app.komalilly.garden, from what the app does now and from PRIVACY_POLICY.MD. These are
proposals for the owner of the Play account to check and enter; nothing here has been entered.

## Data safety

Google counts data as **collected** when the app sends it off the device, to anyone, not only to us. So what goes to
the person's own Komga server and to the Find details sources counts, although we receive nothing. Sending something
because the person asked for it (signing in, a lookup) is **not sharing**.

| Question | Proposed answer | Why |
|---|---|---|
| Does the app collect or share any of the required user data types? | **Yes** | Sign-in and reading progress go to the person's Komga server; Find details sends search words |
| Is all user data encrypted in transit? | **No** | "Allow plain HTTP" lets a person choose an `http://` server. Off by default, but it exists |
| Do you provide a way for people to ask for their data to be deleted? | **No** | We hold none. What is on a Komga server belongs to whoever runs it; on the device, sign out or uninstall |

Data types to declare (all: **collected, not shared, not processed ephemerally, required for app functionality**,
"optional" where marked):

| Data type (Play's name) | What it is | Optional? |
|---|---|---|
| Personal info › User IDs | The Komga username, sent to the person's server to sign in | Optional (local folders need no server) |
| App activity › Other user-generated content | Details and covers the person edits and saves to Komga | Optional |
| App activity › App interactions | Reading progress sent to the person's Komga server | Optional |
| App activity › In-app search history | Search words sent to AniList, MangaUpdates or ComicVine by Find details (off until switched on) | Optional |

Not declared, and why: **passwords** aren't a Play data type and the server password is sent only to sign in;
**files and docs** (books in local folders) never leave the device; **crash logs** stay on the device (Problems list,
nothing sent); **device or other IDs**: none sent.

Open question for you: whether to count the person's own server as "collection" at all. Some self-hosted clients say
"No data collected". The answer above is the careful one, which no review can call untrue.

The form has only two top-level answers, **Yes** (then declare the types) or **No** ("No data collected"); there is
no "self-hosted" choice, and Google's help page says nothing about servers the person runs. The ways it can be
filled in, from most to least careful:

1. **Yes, as above** (four types, all collected, optional, App functionality). Safe; the listing shows data types.
2. **Yes, but mark the Komga types "processed ephemerally"**: not honest here, because Komga keeps the progress and edits.
3. **Yes, only the Find details search words** (as ephemeral, so they don't show on the listing), Komga left out on
   the grounds that the person's own server is not "the app" collecting. Arguable; Google's definition ("transmitting
   data from your app off a user's device") doesn't make that exception.
4. **No**: also arguable on the same grounds, and Find details sends search words to outside services, so it is the
   weakest.

## App content

| Section | Proposed answer |
|---|---|
| Privacy policy | https://komalilly.app/privacy/ |
| Ads | No ads |
| App access | **All functionality is available without special access** (decided 18 Dec): the reviewer can add a local folder of books, no server needed. If Google sends it back, set up a reviewer account on a Komga server reachable from the internet (the demo server with public-domain comics) and answer again |
| Content rating (IARC) | Category "Reference, News, or Educational". No violence, sex, language, drugs, gambling of its own; no user interaction between people; no location sharing; no digital purchases. The app shows whatever the person's own server or folders hold, like a file viewer |
| Target audience | 13 and over (not under 13, which would bring in the Families policy) |
| News app | No |
| Government app | No |
| Financial features | None |
| Health | None |

## Store listing

- Texts: `packaging/play/listing/en-US/` (title, short and full description; plain text with bullets, as Play shows
  no HTML lists). The F-Droid texts stay in `fastlane/`; they differ only in having no Find details.
- Category: **Comics** or **Books & Reference** (your pick; Comics is the closer fit for most of what it reads)
- Graphics still to make: 512 × 512 icon (the Play build's watercolor), 1024 × 500 feature graphic, screenshots
  (phone, 7-inch, 10-inch) from the demo server.
- Contact email: the one in the privacy policy.
