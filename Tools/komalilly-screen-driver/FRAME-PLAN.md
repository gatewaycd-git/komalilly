<!-- Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork". -->
# Plan: a frame, core elements and action packages

Agreed on 20 December 2026, during the release run. To be built right after the release run, before the next big run.
What is built is said in "Order of the work", step by step.

## Why

During the release run the driver needed a fix in the middle of a run (the stuck report had to say when the driver
restarts a device itself). The core swap (`--core`) did it well, but it showed how the code is laid out today:

- `run.py` is one file of about 1,600 lines. It holds all 36 command-line flags, the commands that send instructions to
  a run (`--fixed`, `--next`, `--pause`...), the order of each device's work, the process each device runs in, and the
  start of a run. A fix to one of them travels with all of them.
- Commands such as `--fixed` always run from the files as they are now, while the run may use an older core. They talk
  through instruction lines in the run's folder, and nothing checks that both sides read those lines the same way.
- The order of work has no self-tests. That is how `--fixed` came to go ahead of `--next` unnoticed (below).

## 0. Paramount: nothing the driver does today is lost

The frame is a new arrangement of the driver, not a new driver. Meeting this spec while keeping **every** current
behaviour is the first requirement; a part of the spec that would cost a behaviour waits until it doesn't.

Before any code moves:

1. **An inventory of what the driver does today**, written down in this folder: every flag and what it does, every
   instruction a run understands, every recovery (restart of a slow or crashed emulator, reconnecting a wireless device,
   pushing away notifications and dialogs, the 60 s grace before a restart...), every report it makes (viewer, `--wait`,
   report, todo list, remedies), the core swap, modules and their versions, device bans and lists.
2. **Every fix made in a run is in it,** with the reason it exists. Those of 20 December, the release run:
   - the stuck report says when the driver deals with a device itself (remedies `ITSELF`, core `dce301a7c772`);
   - a fresh start waits for the cleared app's first page, not the old screen still showing (core `d4c3befa02f8`);
   - a stop from the run (core swap, `--fast`) passing through a module's hook is not that module going wrong: its
     hooks stay on (core `8c0ed08f19f2`);
   - the test fixes of that run (api-key-sign-in signs in again after deleting its key; awkward-names removes its
     library; marked-read starts from an unread book; epub-pages makes a change before reading a reopened book;
     removed-downloads waits for the app's move before deleting), which stay in the tests and must pass unchanged.
   The code's own comments that say why a line exists ("a Motorola...", "Android 10's picker...") are part of the
   inventory too: each such case becomes a self-test or a quirk package, never silently dropped.
3. **Each behaviour in the inventory gets a self-test** where it can have one, before the split. The 35 self-tests of
   today must still pass, unchanged, after it.

While it is built:

- The old driver stays as it is and keeps working until the new one has proved itself; both live side by side.
- Each step of the work (section "Order of the work") ends with all self-tests passing.

Before the new driver replaces the old one:

- **First on pretend devices (agreed 21 December):** the scenarios of `selftest/test_pretend.py` run on the old driver
  and on the new one, and what each run told (`points.jsonl`) is compared event by event, times left out. Most
  differences show there in two minutes, before any device run. Only when that matches does the device run below
  begin. **Done 23 December** (work/driver-compare.py, 16 scenarios, the old driver from `3c41000c`): 14 the same, event
  by event. The other two: `--next` with `--fixed`, changed on purpose (below); and `--fast`, where the new driver let a
  device begin a test in the moment after another had failed: the stop is looked at once more now, right before a test
  begins. Two devices that begin in the same instant can still both be in a test, as in the old one. New in what is
  written: `swap settled`, and the fields `parts`, `quirks`, `format`, `actions`, `speaks`, `cli`, `pause_after_stuck`.

- A full run on all devices with the new driver, compared test by test with the last full run of the old one: the same
  tests pass, nothing new is stuck or slower without a reason found. Any difference is explained before the switch.
- The inventory is checked off item by item.
- The baseline is the release run of 20 December (results in `work/driver-release`: about 56 tests on each of six
  devices and 30 on the TCL, with every failure of that run explained). Keep its folder until the switch is made.
- **The TCL won't be there for these runs (owner, 21 December); the Moto will.** The comparison covers the other six
  devices, and says plainly that the TCL's 30 tests of the baseline are left out, not missing.

## 1. The frame

**Where things live (owner, 21 December, with the layout diagram):**

- **The frame is not in the core:** it is how the core is swapped. It is copied once when a run starts and every
  process of that run uses that copy; a new frame means a new run. The core swap (staged, the lock,
  `--fallback-after`) is the frame's work; today it is shared by the launcher and `parts/handover.py` in the core.
  Moved with step 6, where the swap is rebuilt anyway.
- **The association and the action packages are not in the core either** (step 3 put them there: a miss): they sit
  in the driver's own folder, each package with its own version and its formats (`SPEAKS`), checked against the
  running core. Moved right after the quirks.
- **Quirks** are already out (step 5, 21 December): `quirks.yaml` and `quirks/` in the driver's folder.
- **gather-flags is not in the core either (owner):** the flags are what is handed into the core, so they are
  gathered outside it: `gather_flags.py` in the driver's folder, loaded by whichever core runs, its own version, its
  interface a format of its own (`flags`).
- **The core is the kernel that talks to the devices (owner, 21 December):** the device process, running a test's
  steps, reading the screen and doing steps (`droid`, `app`, `steps`, `kit`), and keeping a device healthy (adb,
  restarts, installs, phones on Wi-Fi). Nothing else. The run's own decisions (the order of each device's work, the
  instructions from commands, which devices take part, the reports) are packages in the driver's folder, each with
  its own version, loaded by the frame; the plan's table above already had "ordering of the work" swap on its own.
  A step of its own, after step 6: today they are `parts/runner.py`, `worker.py`, `told.py`, `choosing.py` and
  `driver/report.py`, `remedies.py`, `history.py`.
- The layout as it will be: the "Screen driver layout" diagram (work/driver-diagram, kept as an artifact).
- **Done 21 December:** `association.yaml`, `actions/` and `gather_flags.py` are out of the core and read from the
  driver's folder whichever core runs (`core.OUTSIDE_FILES`, `core.OUTSIDE_FOLDERS`, with `quirks/` and `modules/`).
  Their interface to the core is a format each, `actions` and `flags`: a package that speaks another version is
  refused before it is used. A run writes down the version of each action package. **Done 22 December:**
  quirks and gather-flags are read again before a test when they have changed (modules were already), and what can't
  be used leaves the version before (`quirks.renew`, `home.renewed`). Known limit: a device's process that starts
  anew while a package is broken has no version before to keep; it says so and goes on without that quirk.
  step 6 with the frame out of the core is done too (22 December).
- **Done 22 December: the run's own packages are out of the core**, in `running/`. They lean on each other, so they are taken as one set, not
  each by itself as written above; each file's version is still written down. A run takes a changed set between two turns
  (`frame.go`), without any device stopping. See INVENTORY, section 8.
- **The yardstick (owner, 21 December):** what changes often is the modules, quirks, actions, flags and the
  association; the frame practically never changes while tests run, and the core very rarely. So everything outside
  the core can change in the middle of a run, with hundreds of tests going on (tests added, stopped, started, swapped),
  and takes effect at the next test without disturbing the rest. Only a core swap touches what runs, and it sets each
  device back one test at most. Each package is therefore read anew when it has changed: modules and quirks at each
  test's start, gather-flags when a test's own flags are read, the association and actions at every command, the
  run's own packages at a quiet moment between their decisions.


A small part that hardly ever changes. It:

- starts a run and the process of each device;
- reads a YAML file (the manifest) that says which version of each core element and package to use;
- at each test start, checks the manifest: keeps going with what it has, or loads the newer version;
- keeps old versions next to new ones, so going back is one line in the manifest.

The frame itself can't swap while a run goes on: changing it means starting the run again. That is why it has to stay
small and plain.

## 2. Core elements

What isn't an action: mainly the device process and the screen reading (today `driver/droid.py`). Each element has
versions; the manifest names the one to use.

Not every part can swap at the same moment:

| Part | When it can swap |
| --- | --- |
| Device process | at each test start (each device starts it anew per test) |
| Ordering of the work | at the next quiet moment between its decisions (it runs once for the whole run) |
| Command line | always the one you run, so it must speak the format the run declares |
| The frame | only by starting the run again |

## 3. Flags, actions and their association

The coupling lives only in the association.

- **Flags** are names with their values (`--next`, `--fixed TEST`). They know nothing about what they cause.
- **Actions** are what the driver can do ("put a test first in a device's queue", "redo a test"). They know nothing
  about flags.
- **The association** is a YAML list that ties them. It is the only place where they meet.

So:

- a flag with no action does nothing, and the frame **says so in plain words** instead of failing silently;
- an action with no flag is never called, and the frame lists it as unused;
- changing what a flag does means changing one line of the association, or swapping one action package. The flags and
  the other actions stay as they are.

## 3a. Flags written in YAML as well as on the command line (owner, 21 December)

Every flag can be given on the command line or written in YAML, with the same meaning:

- **As a config file:** a YAML file of flags (and their values) that is used like a standing command line, e.g. the
  settings a full run always has.
- **In a test:** flags that belong to a test are written into the test itself, and hold for that test only.

The config is kept apart from the frame. The frame only gathers the flags from wherever they were given into one
object (flag = property, value = property value) and hands that on. Which flags exist, what values they take and what
they do belong to the packages and the association, not to the frame. So when the core parts change which flags there
are or where they are read from, the frame doesn't change.

**A flag nobody knows never stops anything (owner, 21 December).** Because flags and actions are independent, a new core
dropped in under a YAML file that names a flag the core doesn't know (or an old file under a newer core) just goes
on: the flag is written to the run's log, plainly ("the test marked-read gives --foo, which this core doesn't know:
left out"), and everything else runs as it would without it. The same goes for a flag the core knows but whose value
it can't read.

**The command line is different (owner, 21 December): a flag typed there that the driver doesn't know, or a value it
can't read, stops everything,** as any command line does: it says what is wrong (with the nearest flag it knows,
"--fixd: no such flag; did you mean --fixed?"), exits with an error, and nothing is run and nothing is told to a run
that is going on. YAML files are implicit, the command line is explicit: what somebody typed and meant must never be
quietly left out.

**Who reads the configs (owner, 21 December):** not the frame. The frame reads one YAML file of its own, the manifest
(section 1), and never a config of flags. Reading the flags is a core part, `gather-flags`, named and versioned in the
manifest like the others, so it can be swapped or rolled back mid-run. The frame calls it twice: at the start of the
run (command line and configs) and at each test start (that test's own flags), and passes on the one object it gets
back without looking inside. `gather-flags` holds:

- the declarations of the flags (name, kind of value, where it may be given);
- `--with NAME...`: configs applied in order, a later one over an earlier one; a config can name others
  (`with: [base, emulators]`), loops are refused with the chain named, `--explain` shows the result;
- today's lists (`projects/komalilly/lists`) become configs: one kind of file for tests plus flags; the old list
  names keep working;
- tests can't call configs: a test's own flags hold for that test only;
- the notes on unknown and overridden flags, which the frame only logs as they are.

Which one wins when the same flag is given twice (owner, 21 December): **the command line always wins**, because it is
explicit and the YAML files are implicit. Between the two kinds of YAML, a test's own flag wins over a config's for
that test (owner, 21 December): the test is what is being deliberately invoked. The driver says so when one overrides another.

## 4. Action packages

Each action is a package of its own: the unit the frame loads, versions and swaps.

A flag can call several packages, in order:

```yaml
flags:
  --fixed:            [redo]
  --install:          [build-app, install-app]
  --fixed --install:  [build-app, install-app, redo]
```

The association says:

1. **Order:** the packages run in the order listed.
2. **When one fails:** stop the rest (the default, said in plain words) or go on. Example: no redo when the install
   failed.
3. **What they hand on:** a package that needs an earlier one's result (the install needs the build's app) gets it from
   the frame, by name. Never through hidden shared state, so each package can be tested on its own.

## 5. Nested packages (aggregates)

An aggregate is a named list of packages, defined once and usable wherever a package can go, so common sequences
aren't repeated in every flag's list:

```yaml
packages:
  deploy:   [build-app, install-app]
  refresh:  [deploy, redo]            # an aggregate inside an aggregate
flags:
  --install:          [deploy]
  --fixed --install:  [refresh]
```

Rules:

1. **No loops.** The frame refuses an aggregate that ends up containing itself, directly or through others, and says
   which chain loops. It checks this when it reads the YAML, before anything runs.
2. **What runs can always be seen.** `--explain FLAGS` prints the flattened list with versions, for example
   `build-app 3 -> install-app 2 -> redo 5`. Nesting never hides what happens.
3. **Failure rules nest.** Each aggregate has its own stop-or-go-on rule for its children. The default is stop: inside
   `deploy`, a failed build never leads to an install.

## 6. Device quirks: packages tied to device traits

Devices differ in small, known ways: Android 10's folder picker hides internal storage until it is asked to show it; a
Motorola reports a page change late; Android 8 needs a writable system for its web view. These are not reasons for a
core of their own on each device:

- results would stop being comparable ("fails on one device" could come from its core instead of the app);
- a fix to the core would have to go into every device's copy, and the copies would drift apart.

Instead, each quirk is a small package, tied to device traits by the same kind of association as flags:

```yaml
quirks:
  android <= 10:     [picker-show-internal-storage]
  maker = motorola:  [reopen-after-page-change]
```

The frame reads each device's traits when it starts (Android version, maker, screen size) and loads the matching quirk
packages. The pretend devices of the self-tests (`selftest/pretend`) can claim traits too ("Android 10", "a Motorola"),
so choosing quirk packages is self-tested without the real device (agreed 21 December). The core stays the same on every device; each quirk is isolated, versioned and visible (`--explain` lists the
quirks a device uses). Today these are spread through the code; this gathers them in one place.

## 7. Staged core swap

A new core (or a new version of one element or package) can be tried on **some devices first**, while the others keep the
one they have:

- `--core --on phone` (for example): only the phone takes it, at its next test start.
- The viewer and the report mark those devices "on trial core X". Their results are not counted with the others while
  the cores differ: a pass or a failure there says something about the new core, not yet about the app across devices.
- When the trial looks right, the swap goes on to the rest (`--core` for all).
- **Fallback, when asked for (`--fallback-after N`, owner 21 December):** given with the staged swap, a trial device
  goes back by itself to the core the others use once the trial core has been in trouble in **N tests** on that
  device, and the tests it did on the trial core are done again on that one. Nobody has to be there for it. The count
  is per device and per trial part, and shown as it goes ("phone: trial core X, trouble in 1 of 3"). Without
  `--fallback-after`, nothing goes back by itself: the trouble is reported, and going back is a manual step (below).
  - What counts as trouble: errors in the driver itself; a trial device's process that crashes or hangs; a trial
    device stuck on the tool's own trouble in a test the other devices pass on the old core.
  - Parts that don't fit together are refused when they are loaded (section 8), before any test: the device never
    leaves the core it has, so there is nothing to count or fall back from.
  - A check that fails (FAIL) never counts: that is the app's or the test's verdict, the same on any core.
  - It is said plainly, in the viewer, in `--wait` and in the report: "phone: trial core X fell back at 11:20, after
    trouble in 3 tests: ...".
- Going back by hand, with or without `--fallback-after`: one line in the manifest.
- A run only counts as passed when every device finished on the same core.
- **One swap at a time (owner, 21 December):** a run has at most one core swap in flight, so there are never more
  than two cores in it (the one most devices have, and one on trial). A swap is in flight from `--core` until every
  device it was meant for has taken it or fallen back; a trial core stays in flight until it goes on to all devices
  or is dropped. Meanwhile another `--core` is refused, saying which swap is in flight and how it ends ("trial core X
  on phone since 11:20: `--core` for all, or go back"). Not because a queue couldn't be made, but to keep away
  races and half-written files for now.
  - The lock is a file in the run's folder, made in one step (it is there whole or not at all), naming the run's
    process. A lock whose run is gone is not obeyed: the next `--core` says so and takes it over.
  - Every change to the manifest goes through that lock, also from commands.
  - The lock goes when the swap has settled. It holds which devices the swap is meant for; each device's switch (or
    fallback) is already written in `out/manifest.json` today ("which device switched when"). Once every meant device
    has its line, the run's own process (one writer, never the devices) drops the lock and says so: "core X is on
    all 6 devices: the next swap can come". A device that leaves the run counts as settled, said with it.
  - Going back is always allowed, lock or not: it ends the swap in flight. The way out is never locked.

So a core change in the middle of a run never risks all devices at once.

## 8. Checks between the parts

- Packages and elements declare which version of each shared format they speak (above all the instruction lines that
  commands send to a run).
- An association names the package versions it expects.
- The frame refuses a combination that doesn't fit, **before** using it, and says why. As modules do today: one that is
  out of order is switched off, never half used.

## 9. Self-tests

New ones for the frame and the ordering, besides the 35 the driver has today. Among them:

- `--next` goes ahead of a redo (see below);
- a flag with no action says so; an action with no flag is listed as unused;
- a YAML file (config or test) naming a flag the core doesn't know: logged, the rest of the run unchanged;
- an unknown flag or unreadable value on the command line: refused with an error, nothing run, nothing told to a run;
- the same flag from command line, test and config: the right one wins, and the override is said;
- a looping aggregate is refused, with its chain named;
- `--explain` shows the flattened list;
- a failed package stops the rest of its list;
- a mix of versions that doesn't fit is refused before use;
- a quirk package is loaded only on devices whose traits match;
- a staged core swap reaches only the devices named, and their results aren't counted with the others' until all are
  on the same core.
- a second `--core` while one is in flight is refused with the reason; going back is allowed and frees it; a lock
  left by a run that is gone is taken over and said;
- with `--fallback-after 3`, a trial core in trouble in 2 tests on a device stays (said, "2 of 3"), in the 3rd it falls
  back by itself and its tests are done again on the old core; without the flag it stays and is reported; a failed
  check (FAIL) never counts towards N.

## The `--next` problem that started part of this

On 20 December, on the TCL:

1. `folder-access` failed because of a library an earlier test had left behind.
2. A cleanup was queued with `--next` ("do this as your very next test"), then `--fixed folder-access` ("redo it").
3. The TCL redid `folder-access` first, with the leftover still there, and failed again. The cleanup came after.

The cause is today's ordering: first the tests that failed and have a fix (`--fixed`), then the tests not done yet (a
`--next` test goes to the front of these), then the tests to do again after a new app. So `--next` means "next among the
new tests", not "next". With the frame, `--next` becomes its own package with its own self-test: whoever says next means
next, ahead of redos too. **Done 23 December** (missed until a check of this plan against the code): in the ordering,
`running/worker.py` `next_up`, which is one of the run's own packages.

## Order of the work

0. Write the inventory of current behaviour and self-tests for it (section 0).
1. Split `run.py` into core elements and action packages. **Done 21 December:** `parts/` (tests, device, worker,
   runner, told, handover, choosing) and `actions/` (one file per command); `run.py` keeps the command line. No line of
   code changed (each function's syntax tree compared before and after), all self-tests pass, and the core snapshot
   takes the new folders. The old driver stays runnable from git for the comparison runs:
   `git archive 3c41000c Tools/komalilly-screen-driver` into a folder of its own, instead of a second copy in the
   tree that would drift.
2. Build the frame and its manifest. **Done 21 December:** `frame.py`, in the core snapshot (it changes only when
   the run starts again). The manifest is `out/versions.yaml` (`manifest.json` stays the record of what ran where);
   every version given is kept in `out/parts/<part>/<id>.py`, and going back is the old id in `versions.yaml`. Two
   parts can change during a run so far: `tests` (at each test's start) and `device` (when a device's process
   starts); the others are as in the run's code until it starts again. A version that can't be loaded is refused in
   plain words and the one in use goes on. There is no command yet to give a run a new version: that comes with the
   staged swap (step 6), with its lock; until then it is written into `versions.yaml` by hand, and only the
   self-tests do that.
3. Write the association of flags to packages, with aggregates. **Done 21 December:** `association.yaml`, followed by
   `parts/association.py`; `main`'s branches became its entries in the same order, each action a package
   (`actions/NAME.py`, `do(a)`), `--explain` shows the flat list. In the core snapshot like the frame. Flags written in
   YAML (section 3a, `gather-flags`) come next, as a step of their own. **3a done 21 December:** `gather_flags.py`;
   `--with`, `with:` in configs, lists as configs, a test's own `flags:` (`stay`, `sideways` for now: the flags read
   for each test), the order of the owner's rules, an unknown flag on the command line refused with the nearest one,
   in YAML said and left out. **Done 23 December:** `--explain` shows the version of each action, and what each flag
   comes to with where it is from; a package's own "when one fails: go on" (section 5, rule 3); `GIVES` and `NEEDS` for
   what one action hands to the next (section 4, rule 3).
4. Add the checks between the parts. **Done 21 December:** `SPEAKS` in each part that shares a format (`told`,
   `points`, `tests`), read by the frame without running the part; refused before use: a part version, an
   instruction, a `--core` or a core whose formats don't fit, each said in plain words, the run going on as it is.
   Not built: an association naming package versions (section 8). Association and actions are always in the same
   snapshot, so they can't mismatch; it comes back if packages are ever swapped on their own.
5. Gather today's device quirks into quirk packages. **Built 21 December:** traits, `quirks.yaml`, `quirks/`,
   `d.quirk(...)`, pretend devices with traits, `--explain -d`. Moved: the one quirk that was tied to a trait
   (`open_with`, Android 9 and older). The others are handled on every device by what the code sees on screen;
   whether they move is for the owner to decide (see INVENTORY section 11).
6. Add the staged core swap. **Done 22 December** (`selftest/test_trial.py`), with the frame out of the core: `frame.py` is
   copied once for each run and starts every device's process, in the run's core or in the one that device tries. As in
   section 7, with these choices: `-d` and `--on` both name the devices; the way back by hand is `--core back` (one
   command instead of a line in the manifest, so that it goes through the lock and the tests are done again);
   `versions.yaml` names who tries what, for people to read. A trial device that can't go on at all with the new core
   falls back at once when `--fallback-after` was given: it would never come to N tests. Trying one part or package
   on some devices, instead of a whole core, is not built: packages outside the core already change at each test.
7. Write the self-tests above.
8. A run on the emulators to prove it, including a staged swap of one package in the middle of a run, compared test by test with the old driver's last full run (section 0).
   **Done 23 December:** the comparison (280 results, all the same as on 20 December), and the swap: in a run of 14 tests on five emulators the
   phone took a core with a changed `parts/tests.py` and `driver/droid.py` on trial while the others kept theirs, passed a
   test in it, and `--core` gave it to all; the lock went when the last device had it. What it showed: with `--core` for all
   the devices that are done wait for the slowest one's test (here two and a half minutes), as the run itself is handed over.

## Also owed to the driver after the release run

- ~~The Moto's tap on a series card hidden behind the bottom bar (`broken-download`).~~ Not so (22 December, tried at the
  Moto's screen size): the visible part is tapped. Android 12 did it too, just
  after the server was given a book: `open series` tries again, and the log says where a tap went that brought nothing.
- Found on 20 December while running the new test `shown-version`:
  - `run.py TEST -d X --again` crashed: the run keeps `--recheck-failed` as `only_failed`, and taking the last run's
    options over looked for that name on the command line. Fixed on 21 December in the old driver (an option kept
    under another name is mapped; one the driver doesn't know is left out and said), self-test `selftest/test_again.py`.
    It goes into the inventory (section 0) like the run fixes above.
  - A run started under `timeout` or through a pipe loses its device workers (Windows: `WinError 5`, DuplicateHandle),
    and the device stays "began" for good: `--resume` doesn't pick it up, and a new run says it "has already" begun.
    Found on 21 December (pretend devices, `timeout 8`): when `timeout` kills the run, the run restarts its
    device's worker as it dies, and that worker can't attach to it (the `WinError 5`). The fault was after that: for
    60 s more the run still counted as going on, because the only sign was how recently `out/alive` was touched, so
    `--add` was taken by a dead run ("has already"). Fixed in the old driver: the run writes its launcher's process
    number into `out/alive`, and a run whose program is gone stops counting at once; without a number, or when it
    can't be told, the 60 s rule holds as before. Self-test `selftest/test_gone.py`; on the pretend devices `--add`
    3 s after the kill says "no run is going on" and a new run passes at once. Into the inventory too.
- **Both done 22 December** (`selftest/test_alike.py`). Found on 21 December in the short emulator check of the old driver (quick list on phone and tablet; `DONE PASSED
  checks=98` once the phone's state was put right, and a run killed from outside is known as gone at once there too):
  - **One device stuck the same way, test after test.** The phone emulator was still signed in to the demo server
    from the Play screenshots, and `sign in` does nothing when the app is signed in anywhere: every test on it was
    STUCK at the same step, for the same reason, while the tablet passed them. The driver has a brake for failures
    (`put_off`: a test that failed on two devices goes last on the others; `--fast` stops the run), none for STUCK,
    and none for one device whose own state is wrong. Agreed with the owner (21 December), as a package of its own in the
    frame, with a setting: `--pause-after-stuck N`, default 2 (`0`: never), like any flag also in a config or a
    test (section 3a). The Nth STUCK in a row on one device with the same reason pauses that device, with one to-do
    line ("phone: stuck the same way
    in reader-back and every-page: its state looks wrong; put it right, then --fixed -d phone and --resume -d
    phone"); the other devices go on. Put right on 21 December by hand: pause, `pm clear` on the emulator,
    `--fixed -d phone`, `--resume -d phone`; every test passed then.
  - **A run killed from outside prints a traceback** (`PermissionError: [WinError 5]` from multiprocessing, as its
    dying run restarts a device's worker). Harmless now (the run is known as gone, nothing is left running), but it
    is a raw error on the screen: it should say "the run was ended from outside" in plain words instead.
- Done already, in the release run: the stuck report says when the driver deals with a device itself (core
  `dce301a7c772`).
