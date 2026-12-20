# Versions of Komalilly

What is new in each version, the newest at the top.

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

Its number: 1.0 is the first set of features, and 636 counts the changes made to Komelia to get here. From now on each
new feature raises the middle number, and each fix the last.
