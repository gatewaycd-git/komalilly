# Play Console answers: a draft

Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".

Drafted 18 December 2026 for app.komalilly.garden, brought up to date 20 December with what was entered, from what the app does now and from PRIVACY_POLICY.MD. These are
proposals for the owner of the Play account to check and enter; nothing here has been entered.

## Data safety

Google counts data as **collected** when the app sends it off the device, to anyone, not only to us. So what goes to
the person's own Komga server and to the Find details sources counts, although we receive nothing. Sending something
because the person asked for it (signing in, a lookup) is **not sharing**.

| Question | Proposed answer | Why |
|---|---|---|
| Does the app collect or share any of the required user data types? | **Yes** | Sign-in and reading progress go to the person's Komga server; Find details sends search words |
| Is all user data encrypted in transit? | **No** | "Allow insecure connections" lets a person choose an `http://` server. Off by default, but it exists |
| Do you provide a way for people to ask for their data to be deleted? | **No** | We hold none. What is on a Komga server belongs to whoever runs it; on the device, sign out or uninstall |

Data types to declare (all: **collected, not shared, not processed ephemerally, required for app functionality**,
"optional" where marked):

| Data type (Play's name) | What it is | Optional? |
|---|---|---|
| Personal info › User IDs | The Komga username, sent to the person's server to sign in | Optional (local folders need no server) |
| Personal info › Other info | The Komga password, sent to the person's server to sign in, and the person's ComicVine key, sent to ComicVine with each lookup | Optional |
| App activity › Other user-generated content | Details and covers the person edits and saves to Komga | Optional |
| App activity › App interactions | Reading progress sent to the person's Komga server | Optional |
| App activity › In-app search history | Search words sent to AniList, MangaUpdates or ComicVine by Find details (off until switched on) | Optional |

Not declared, and why: **files and docs** (books in local folders) never leave the device; **crash logs** stay on the device (Problems list,
nothing sent); **device or other IDs**: none sent.

Decided 18 Dec (owner): **Yes, the types as above**; 20 Dec, entered in the Play Console: Personal info › Other info
added for the password and the ComicVine key. The form has only Yes or No at the top and no
"self-hosted server" choice; Google counts anything the app sends off the device as collected, so this is the
answer no review can call untrue.

## App content

| Section | Proposed answer |
|---|---|
| Privacy policy | https://komalilly.app/privacy/ |
| Ads | No ads |
| App access | **Yes, parts are restricted** (entered 20 Dec): everything about a server needs a sign-in. The reviewers get the public demo server (public-domain comics, over HTTPS through a Cloudflare tunnel) and an account on it that can only read and download; its address and account are in the owner's own file, never in the repo. Note for them: "Komalilly is a client for Komga, a self-hosted comics server. Tap "Connect to a server", enter the server address and the username and password above, and tap Sign in. The app can also be used without any account: "Add a local library" reads comics from a folder on the device." Check it before each upload with the screen-driver test `demo-server` |
| Accounts | The app doesn't create accounts; people sign in with accounts made outside it, on their own Komga server ("Other") |
| Content rating (IARC) | Category "Reference, News, or Educational". No violence, sex, language, drugs, gambling of its own; no user interaction between people; no location sharing; no digital purchases. The app shows whatever the person's own server or folders hold, like a file viewer |
| Target audience | 13 and over (owner, 18 and 20 Dec: the content is the person's own, so no higher age; not under 13, which would bring in the Families policy) |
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
