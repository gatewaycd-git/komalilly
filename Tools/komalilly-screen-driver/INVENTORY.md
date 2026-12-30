<!-- Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork". -->
# What the driver does today: the inventory

Section 0 of `FRAME-PLAN.md`: before any code moves, everything the driver does is written down here, with where it
lives and whether a self-test covers it. The frame must keep every line of it. `selftest/test_inventory.py` checks that
every flag, every instruction a run understands, every event a run writes and every function of `run.py` is named
here, so nothing new can slip past this list.

**Where it lives (step 1, 21 December):** `run.py` was split, with no line of code changed (checked by comparing
every function's syntax tree before and after; the one change is `brief` reading `HOME`, which `HERE` was the same
as). A name in this inventory is now found in: `run.py` (`main`, `parser`); `actions/prepare.py` (`its_folder`); `parts/tests.py`
(`Test`, `run_test`, `steps_of`, `whether_it_crashed`, `longest_wait`, `STEP`); `parts/device.py` (`work`, `get_ready`, `install`,
`asking`, `quoted`, `build`, `trouble_of`, `left_alone`, `stop_with_run`, `REST`, `ASKS`); `running/worker.py`
(`Worker`, `QUIET`); `running/pulse.py` (`Pulse`, 30 Dec); `running/runner.py` (`run`, `before_run`, `take_fix`, `finish`, `in_words`, `manifest_takes`, `cut_off`,
`MANIFEST`); `running/told.py` (`fixes_in`, `put_off`, `tell_run`, `taken`, `jobs_of`, `FIXES`, `LATER`);
`running/handover.py` (`carry_on`, `changed_since`); `frame.py` (`took_over`, `still_alive`); `running/choosing.py`
(`excluded`, `absent`, `chosen`, `last_run`, `plan`); `actions/` one file per command (`fixed`, `add`, `remove`,
`pause`, `swap_core` in `swap.py`, `brief`, `setup`, `check_sanity` and `load_step` in `sanity.py`, `look` (in
`running/choosing.py` since step 3: only `--look` of a new run uses it),
`make_app` in `build.py`, `write_reports` in `reports.py`). The core snapshot takes `parts/` too
(`core.FOLDERS`); `actions/` and, since 22 December, `running/` are outside it. The guard reads them all.

State: 21 December 2026, branch `driver-frame`, 294 self-tests (`test_pretend` runs whole runs on pretend devices:
about 90 s of the whole). **Self-test** says which one covers a line; "none yet"
is what step 0 still owes before the split.

## 1. The command line

Every flag of `run.py`, as `run.py --help` gives it. Kind: *start* (starts or plans a run), *tell* (sends an
instruction to a run that is going on), *look* (reads, changes nothing), *setup*.

| Flag | Kind | What it does | Self-test |
| --- | --- | --- | --- |
| `tests` (positional) | start | tests and lists, by name or file, or `all` | `test_pretend` |
| `-p` / `--project` | all | the project folder, when there are several; else `SCREEN_DRIVER_PROJECT` | `test_setup` |
| `-s` / `--set` | start | `NAME=value` for the tests, over theirs; a password-like name is refused for `--add` (it would be written down) | `test_flags` |
| `--setup` | setup | writes the connected devices into `devices.yaml`, says what is there and what is missing | `test_setup` |
| `--new` | setup | makes a new project folder to start from | `test_setup` |
| `--look` | look | prints what is on a device's screen, as a test can name it; refused on one that is in the middle of a run's tests (`refuse_busy`, `cases.at_work`) | on devices (section 14) |
| `-d` / `--device` | all | `all`, names, groups or serials; `SERIAL=NAME` names one | `test_pretend` (names, `all`) |
| `-x` / `--exclude-devices` | start, `--add`, `--remove`, `--look` | leaves devices out whatever `-d` or a list says; an unknown name stops everything | `test_flags` (refusal), `test_pretend` |
| `--fast` | start | every device stops at the first check that doesn't pass | `test_pretend` |
| `-v` / `--verbose` | start | every check printed, not only the to-do list and the result | `test_pretend` |
| `--again` | start | only what didn't pass last time, where it didn't; takes the last run's devices and options over (names mapped, unknown ones said) | `test_again`, `test_flags`, `test_pretend` |
| `--fixed` | tell | these tests (or all that failed) have a fix: each device does them again after the test it is in, with `-d` only those; one named that failed nowhere is done once more (`anew`; `results`: how each went the last time) | `test_instructions`, `test_order`, `test_flags`, `test_pretend` |
| `--add` | tell | more tests or lists for the run going on; a device that has a test already doesn't get it twice; `-d` may add devices that join | `test_instructions`, `test_order`, `test_flags`, `test_pretend` |
| `--remove` | tell | takes out tests a device hasn't begun, and their rechecks | `test_instructions`, `test_order`, `test_flags` |
| `--pause` | tell | each device ends its test, then waits; `-d` for some | `test_instructions`, `test_events`, `test_flags` |
| `--resume` | tell | goes on after `--pause`, or with a run that was cut off (then as `--again`) | `test_instructions`, `test_flags` |
| `--next` | with `--add` | added tests go before all that is still to do, a redo too (section 4) | `test_order`, `test_pretend` |
| `--place N` | with `--add` | added tests, or ones that wait already, go to this place in each device's line; 1 is `--next` (26 Dec) | `test_order`, `test_pretend`, `test_flags` |
| `--wait` | look | quiet until there is news: a test ended, passed or not, something failed or got stuck, a device was started again or left, one asks about an install, a new core failed, all is paused, or the run ended; exit 1 when something of it was wrong | `test_events` |
| `--brief` | look | one page on how to work with it, made from what is there | `test_setup` |
| `--why` | look | everything about what didn't pass: steps, screen, log | `test_pretend` |
| `--install` | start, with `--fixed`, with `--add` | puts the newest app on each device first (in a run: after the test it is in; with `--add` the tests named are done with it, also those that are over), with `install` from `devices.yaml`; needs `{serial}` in it | `test_order`, `test_instructions`, `test_flags` |
| `--recheck` | start, with `--fixed` | what passes after a fix passes once more, or TIMES (at most 6) | `test_order`, `test_flags` |
| `--recheck-failed` | start, with `--fixed` | after `--install`, recheck only what had failed (kept by the run as `only_failed`) | `test_again`, `test_order`, `test_instructions` |
| `--build` | start, with `--fixed` | builds the app with `build` from `devices.yaml`, then `--install`; nothing told when the build fails | `test_pretend` (a build that fails) |
| `--report-html` | start, or alone | a page for people when the run is over; alone: of the last run | `test_flags` (refusals only) |
| `--report-json` | start, or alone | the same for programs | `test_flags` (refusals only) |
| `--from` | start | start each test at this step, or `failed` (where it failed, with what it had kept) | `test_flags` (refusal with `--add`) |
| `--stay` | start | no restart of the app per test: finds where it is and goes to the start; also `SCREEN_DRIVER_STAY=1` | on devices (section 14) |
| `--sideways` | start | devices turned on their side | on devices (section 14) |
| `--autopilot` | start | nobody there: real devices may be restarted, a cut-off run goes on | `test_health` (a person's device restarted only with it); the restart itself on devices (section 14) |
| `--no-restart` | start | never restart a frozen or slow device | `test_health` (an emulator that may not be restarted is stuck) |
| `--check` | look | checks the test files without a device | `test_pretend` |
| `--with` | start | takes the flags and devices of configs (lists, or files of options), in order; not their tests (21 Dec, step 3a) | `test_gather` |
| `--explain` | look | says which action packages the command line calls, in order, and does nothing (21 Dec, step 3) | `test_association` |
| `--sanity` | look | compares the words tests look for with the app's own; with `-d` opens the map's pages too | with `-d` on devices (section 14); without a device `test_setup` |
| `--update` | with `--sanity -d` | what is there now becomes the map | `test_flags` (refusal only) |
| `--map` | setup | opens a page, writes what is on it into `map.yaml`, says what can be tapped | on devices (section 14) |
| `--to` | with `--map` | the steps that open a page not yet in the map | on devices (section 14) |
| `--core` | tell | the run takes the driver code as it is now, after each device's test; `--core now`: at once, the cut test again from its start, or from where it was (`each step by itself`); with `-d` for those devices alone | `test_core` (snapshot side), `test_flags` (no run), `test_pretend` (a swap mid-run) |
| `--on` | tell | another name for `-d`, for `--core --on phone` | `test_trial` |
| `--fallback-after` | tell | with `--core -d`: after the trial core's trouble in N tests a device goes back by itself | `test_trial` |
| `--pause-after-stuck` | start | default 2, `0` never: a device stuck in N tests in a row for the same reason (numbers in it left out; a reason that is not the device's, `not_the_device`, never counts) is paused (`Worker.count_alike`, `Run.see_what_is_alike`), with one to-do line; not on a core on trial; with `--autopilot` the run ends without it. Also in a config or a test (`times` reads the number) | `test_alike` |
| `--core-check` | hidden | in a snapshot: every part loads and is what its name says | `test_core` |
| `--carry-on` | hidden | given by the launcher only: the run goes on in this core | `test_pretend` (a swap mid-run) |
| `--carry-back` | hidden | with it: the new core failed, the old one goes on | `test_pretend` (a new core that fails to take over) |
| `--app` | start | the app ID to test, over the project's | `test_setup` |
| `--out` | all | the results folder instead of `out` | `test_flags`, `test_pretend` |

**Rules between flags** (all in `main`), each refused in plain words: `--pause` with `--resume`; `--pause`/`--resume`
with anything but `-d`; `--recheck` above 6; `--install` without an install command; `-x` with `--fixed`, `--wait`,
`--why`, `--new`, `--brief` or `--setup`; reports with `--fixed`, `--add`, `--remove`, `--wait`, `--why`, `--new`,
`--brief`, `--setup`, `--look` or `--check`; `--update` without `--sanity -d`; `--again` while a run is going on
("--fixed does again what failed in it, --add gives it more"); `--from` with `--add`. A start while a run is going on in
the same folder joins it as `--add`. A `--pause` with no run says so and does nothing; `--resume` with no run going on
goes on from what the last one wrote (`--again`). Self-test: `test_flags` (20 tests, through the real command
line, from a copy of the driver with a made-up project and no `devices.yaml`). A flag nobody knows already stops
everything (argparse), as agreed for the frame.

**Settings from the environment**: `SCREEN_DRIVER_PROJECT`, `SCREEN_DRIVER_INSTALL`,
`SCREEN_DRIVER_BUILD`, `SCREEN_DRIVER_NEVER`, `SCREEN_DRIVER_STAY`, `SCREEN_DRIVER_FILE`; and between the driver's own
programs: `SCREEN_DRIVER_HOME`, `SCREEN_DRIVER_CORE`, `SCREEN_DRIVER_LAUNCHER`, `SCREEN_DRIVER_BUILT` (built already:
not again in the snapshot). Values whose names look secret (`PASSWORD`, `SECRET`, `TOKEN`, `KEY`) are never written
down; only the names of the project's settings that were set are. Everything a run writes goes through
`driver/private.py` for that (26 December; self-test: `test_private`).

**Where flags come from (step 3a, 21 December; `gather_flags.py`, "gather-flags"):** the flags are declared there
(`parser`, with `Parser`, which adds the nearest known flag to argparse's "unrecognized arguments"), and gathered
(`gather`: `a.cli` is what the command line gave). Configs (a list's `options`, a file of options, `--with`, and
`with:` inside a config, loops refused) are taken by `apply` (`fits`, `flag`), a test's own `flags:` by `of_test` in
the device's process for that test (`stay`, `sideways`). The command line wins, then the test, then the configs (a
later one over an earlier one), each override said. **Changed on purpose (owner, 21 December):** an option in a list
that the driver doesn't know used to stop everything; now it is said and left out and the run goes on. On the command
line an unknown flag still stops everything. The run keeps `cli` in its options, so a run handed to new code keeps
it. Self-test: `test_gather`, `test_lists`. **Taken anew during a run (22 December):** a test's own flags are read by
`gather_flags.py` as it is then (`own_flags` in `parts/device.py`, `driver.home.renewed`). A new version that can't be
used is said once and the one before goes on; with none before, only the tests that give flags are STUCK (before: the
device's process ended).

**Outside the core (owner, 21 December):** `association.yaml`, `actions/` and `gather_flags.py` are read from the
driver's own folder whichever core runs (`association.HERE`, `package_of` makes `actions` importable from there in a
snapshot, `driver.home.outside` loads `gather_flags.py`); their interface to the core is a format each, `actions` and
`flags` (`SPEAKS`): an action package or a `gather_flags.py` that speaks another version is refused before it is
used, and nothing is done. The run writes the version of each action package in `started` (`versions`, `actions`).
`core.OUTSIDE_FILES`, `core.OUTSIDE_FOLDERS` name what is not in a snapshot. Self-test: `test_association`
(`OutsideTheCore`).

**What a command line does (step 3, 21 December):** no longer an if-chain in `main`, but `association.yaml`, read and
followed by `parts/association.py` (`Association`, `run`, `explain`, `flags_from`, `said_in`, `is_given`, `defaults_of`, `module`, `check`).
`main` only gathers the flags (`gather_flags.py`). The entries of `order` are `main`'s old branches, in the
same order, so the rules between flags above and the order in which commands are tried are as they were (checked by
`test_flags` through the real command line). Each action is a package, `actions/NAME.py` with `do(a)`: `core-check`,
`carry-on`, `pause` (also `--resume` of a run that is gone, which goes on as `--again`), `prepare` (the settings of
`devices.yaml`, `--recheck` and `--install` in order; `its_folder`), `build`, `swap`, `reports`, `fixed`, `remove`,
`add`, `wait`, `why`, `new-project`, `find-project`, `brief`, `setup`, `update-check`, `sanity`, `join` (tests given
while a run goes on join it), `new-run`. Every flag is in an entry or under `values`, or nothing is done and that is
said; a package that fails stops the rest; packages under `packages` nest, a loop is refused with its chain; the
snapshot check refuses a core whose association is not in order. Self-test: `test_association`, `test_flags`.

## 2. Instructions to a run that is going on

Commands append one JSON line to `out/fixed.jsonl` (`tell_run`), whole or not at all (`disk.append_json`, lines of
many programs never run together: `test_disk`). The run reads new lines at its next look (`fixes_in`; half a line
waits: `test_disk`) and writes a `fixed` event for each; `taken` waits for that, or for the run to end. Before a line
is written, the tests in it are checked against the run's project (`mistakes`): a wrong one tells the run nothing.

Fields of a line: `format` (since 21 Dec, step 4: the version of this format, see below), `tests`, `install`, `recheck`, `only_failed`, `add`, `next`, `devices`, `anew` (since 26 Dec: `{device: [tests]}` done once more though they hadn't failed there; an older run ignores it), `joins`, `remove`, `pause`,
`core`, `now`, `on` (the devices that try the core), `fallback` (`--fallback-after`), `back` (a way back), `itself` (the
run wrote it: a device fell back). Who sends what: `--fixed` → `tests`, `devices`, `anew`; `--add` → `add`, `next`, `joins`; `--remove` → `remove`, `devices`;
`--pause`/`--resume` → `pause`, `devices`; `--core` → `core`, `now`, `on`, `fallback`, `back`; the run itself →
`core`, `back`, `on`, `itself`, `why`. `instruction` makes a whole line. `take_fix` hands each device its part.
Self-test: `test_instructions` (12 tests: the line with every field and its default; `take_fix` for fixes,
install, recheck-failed, owes told only on change, pause/resume per device, remove and add per device, joining
devices once and paused with a paused run, the read-back in a new core telling nothing); line format `test_disk`.

**Checks between the parts (step 4, 21 December; `frame.py`: `speaks`, `formats`, `differs`, `FIRST`).** Each part
says which version of the shared formats it speaks, `SPEAKS` near its top: `told` (these lines: `told.py`,
`runner.py`), `points` (what a run and its devices write down: `runner.py`, `device.py`), `tests` (what the device
part hands the tests part: `device.py`, `tests.py`). A part that says nothing speaks version 1, as all did before.
The run writes its formats in `started` (`speaks`). Refused before anything is misread, the run going on as it is:
a command whose `told` differs from the run's (nothing written); a line in another format, by the run (event `not
taken`, so `taken` still ends and the command says so); a kept part version that speaks other formats than the run's
own (`frame.load`, said once); `--core` with code that speaks other formats than the run; a core whose own parts
disagree (`core.check`). The association and the actions need no check: they travel together, in the snapshot.
Self-test: `test_formats` (7).

## 3. What a run writes: `out/points.jsonl`

One line per event, read by `--wait`, `--why`, `--again`, `--resume`, `watch-out.py` and the reports. Checks are lines
without an event (`result`: `PASS`, `FAIL`, `STUCK`, with `why` and `picture`). Events:

`started` (devices, tests, jobs, options, core, settings, speaks, actions); `begins` names its parts and quirks, `begins`, `ends`, `left`, `joined`, `again` (a device's
process started once more, `gave_up`), `owes` (what has to pass again), `of` (who does what now), `fixed` (a line of
section 2 taken), `paused`, `rests`, `slow` (a step slower than usual), `moved` (a phone on Wi-Fi under another name),
`trial` (a device tries a core, and each trouble of it), `trial over`, `swap settled`, `core`, `core refused`, `core failed`, `carried on`, `not taken` (a line of section 2 in another format), `done` (`PASSED` / `FAILED` / `STUCK`). Sent by a device's
process (`tell('name', ...)` in `work`) and passed on: `asks` (somebody has to do something on the device, printed at
once), `module` (a module's join or put-back went wrong), `skips` (a test left out on this device: taken out of its
work and of the report). The guard (`test_inventory`) reads both kinds since 21 Dec. A device that joins later counts as
one the run began with (`cases.points`). A run that was cut off is known from what passed before it (`cases.through`).
Self-test: `test_events` (half-written last line, late joiners, `through`, `paused`, `resting`). Writing
each event: `test_pretend` (`started`, `begins`, `ends`, `fixed`, `again`, `core failed`, `carried on`,
`core`, `done`), `test_instructions` (`fixed`, `owes`, `of`, `joined`, `paused`), `test_order` (`left` on a hand-over),
`test_alike` (`rests`), `test_quirks` and `test_gather` (`module`), `test_writes` (`slow`, `moved`, `core refused`,
`asks`, and what `skips` changes: it is not written itself).

Also in `out`: `alive` (the run's sign of life, touched every other second; since 21 Dec it holds the launcher's
process number, so a killed run is gone at once: `test_gone`), `<device>/alive` (the device process's sign),
`<device>/log.txt`, pictures with `.txt` beside them for what didn't pass, `results.json`, `todo.json`,
`history.jsonl`, `manifest.json`, `later.json`, `told.json`, `core/` (snapshots), `reports/`. Files are
written whole, with a backup read when one is damaged (`disk`, `test_disk`).

## 4. The order of a device's work

- At the start: the tests as asked, in order; tests that failed on two devices without a fix go last for the others
  (`put_off`). Self-test: `test_pretend` (a test failed on two devices goes last on the third).
- After a stop (`Worker.left_to_do`): first those given a place with `--next` or `--place`, and those before them, then the tests that failed and have a fix, then those not done yet, then those
  that passed but owe a pass (new app, recheck). Nothing is done again without a fix ("never retest without a fix").
  Self-test: `test_order`.
- `--add` puts tests at the end; with `--next` before all it still has to do, a redo (`--fixed`) too, with `--place N` after N - 1 others (`Worker.more`,
  `next_up`). **Changed on purpose 23 December:** in the old driver a redo went before a `--next` test (TCL, 20 Dec),
  so where both are given the comparison with it shows another order.
- `--remove` takes out what hasn't begun, and its rechecks (`Worker.pull`).
- Rechecks: `--recheck N` makes what passes after a fix pass N more times; `--install` makes everything that passed
  with the old app owe one pass, or with `--recheck-failed` only what had failed (`from_now`, `new_app`, `count`).
- A test only one device may do at a time waits for the others (`when_free`, `its_turn`, shared semaphore).
- `--pause`: a device ends its test and rests; `--resume` goes on (`rests`). A device paused in a test that is
  restarted does only that test.
Self-test: `test_order` for `left_to_do`, `more`, `pull`, `from_now`, `new_app`, `count`, `counted`,
`rests`, `goes_on`, and `--next` before a redo; `test_pretend` for `when_free` (never two devices in a
one-at-a-time test).

## 5. The device process and its recovery

- Each device runs its tests in a process of its own (`work`), started per batch (`Worker.start`); it reads tests and
  the project afresh each time (`double_back` after a fix).
- **Signs of life**: the device process touches `<device>/alive`; no sign for `QUIET` (240 s) while the run looks =
  hanging. A PC that slept isn't a hang: time counts only while the run looks (`Worker.hangs`). Self-test: `test_pretend`
  (a device that hangs is started again and goes on), `test_order` (a PC that slept is not a hang).
- **Again, then give up** (`Worker.again`): a process that hangs or ends is killed and started once more with the test
  it was in first; the second time in the same test that test is given up and the device goes on with the rest; a
  second hang outside a test ends the device. Its turn at one-at-a-time tests is freed. Self-test: `test_order`.
- **During a core hand-over** a hanging or ended device isn't restarted here: it leaves, and the new core starts it
  (`Worker.halted`). Self-test: `test_order`.
- **When the run is ended from outside**, its devices stop and put back what tests took away (`stop_with_run`,
  "afterwards"). A new run waits until a cut-off run's processes are through with a device (`left_alone`).
- **Getting a device ready** (`get_ready`, `health.ready`): it must answer (Android asked, not only adb: a frozen one
  is still listed); a slow or frozen emulator is restarted with its own command, kept in `emulator.json` (`remember`,
  `restart`); a real device only with `--autopilot` (`restart_real`); `--no-restart` never. Self-test: `test_health`.
- **An emulator whose program is gone** is started again from `emulator.json`; a vanished one gets **60 s** to come
  back before that. Self-test: `test_health`.
- **An emulator that freezes during a test** (`Pulse`, 30 Dec): Android is asked every `EVERY` (10 s) beside the tests;
  `MISSES` (3) looks in a row without an answer, while adb still lists the device, and it is started again and does its
  test again. One that never answered yet is still starting. Slow as a test ends (over 1.5 s for a simple question,
  `sluggish`): started again before the next one. Self-tests: `test_pulse`, `test_device`; frozen on purpose on Android 10.
- **An emulator worn out after hours** (busy with no app running) is restarted between tests; not again within
  `REST` (1,200 s) of its last restart (`worn_out`, `unfit`). The same for one whose Wi-Fi is on but not connected
  (`without_wifi`, 23 Dec). Self-test: `test_device`.
- **A phone on Wi-Fi** that adb finds again under another name or port (adb adds " (2)", mDNS asked too) is the same
  phone; the run goes on under the new name (`health.Moved`, `found_again`, `moved` event). Over Wi-Fi after a
  restart it can't come back by itself: STUCK with "connect it again". Self-test: `test_health`.
- **The app missing on an emulator** (crashed during an install, or a test took it off) is put back with the install
  command, data kept; only on the driver's own devices (the `emulators` group in `devices.yaml`), never on a
  person's phone. Self-test: `test_ready`.
- **Installing** (`install`): with the command from `devices.yaml`; a device that asks something meanwhile (Android's
  installer, Play Protect "Send app for a security check?") is said once, as `asking` names it. Self-test: `test_ready`
  (the command, its failure, a question said once); the question on the screen on devices (section 14).
- **After an app crash**: Android's "has stopped" window is closed, the app opened again and checked that it stays
  open before the next test (`close_crash`, `opens_again`); a crash a test asked for doesn't end its step
  (`crash_wanted`). Self-test: `test_device`.
- **A window saying something isn't responding** lies over the app and takes the taps: found and named
  (`not_responding`, `named_in_windows`). Self-test: `test_device`.
- **The device went away or started anew during a test** (boot id changed): what was seen says nothing of the app:
  STUCK, not FAIL (`lost`, `boot_id`). Self-test: `test_device`.
- **Steps**: each has `STEP` (300 s) or twice its own "within"; a late step is checked up on: no need to wait to its
  end when the app is gone or the device unfit (`expect`, `check_up`); the app's log ends a step at once on a crash or
  jam (`hear`, `ear.py`). Self-test: `test_device`.
- **The run's own guards** (module `guards`): screen stays on (put back even after a cut-off run), battery, free
  storage, clock; never shortening a test's time. Komalilly's server check is the project's `before_run`.
  Self-test: on devices (section 14).
- **STUCK, not FAIL**: trouble of the tool or the device never counts against the app (`trouble_of`). The to-do list
  says when the driver deals with a device itself (`remedies` `ITSELF`, 20 Dec) instead of giving the person a
  remedy. Self-test: `test_todo`.

## 6. Reading and using the screen (`driver/droid.py`, `steps.py`, `app.py`)

- uiautomator2 kept running on the device when installed (many times faster), else Android's `uiautomator dump`,
  tried up to 20 times as it can crash while a screen changes (Android 12) (`read_screen`, `fast_reader`).
- The reader connects to adb anew for every look; each connection is hung up at once, or its port stays taken for
  minutes and Windows runs out of them with five devices (`leave_no_ports`).
- A device that adb no longer finds is given 15 s to come back, then the test ends as with one that is too slow, and an
  emulator is started again (`adb`; `test_shell`). The log is read in a shell: `adb logcat` waits for good for a device
  that is gone.
- The device's folder picker, left open by an app that was ended since, is closed before the app is opened (`start`;
  `test_start`).
- The system's bars and the keyboard are not the app; a banner over the top is pushed up when it stays 8 s, one that
  goes by itself is left; the notification shade is closed at once (`uncovered`; `test_screen`).
- Wake before use: screen on, lock screen away, shade closed (a just-started Android 12 can leave it down) (`wake`).
- The app is opened as its icon does, not with "monkey" (which turns the screen upright) (`start`).
- A look that is slow several times in a row isn't asked again until the test's end (`look`).
- `still`: the screen once it stands still; `until`: waits for a label or a test of the screen.
- Tapping a label taps the nearest clickable element around it (`target`); through the fast reader where it can
  (`touch`); `reveal` scrolls whichever list holds a label into view; `fill` types only once the field has focus, and
  reads it back; `hide_keyboard`; the keyboard's top is the screen's bottom while it shows (`keyboard_top`).
- On a low screen (a phone on its side): a tap goes to the middle of the part that shows (`seen`), and not to a bar in a
  window of its own over the list's end (`floor`); the keyboard is put away before something is looked for; a button far
  below its label is found by going on from the label (`further_down`); a list of choices open over the rest is scrolled
  first (`lists`; `test_screen`, `test_device`).
- What is wrong is only believed when a later look says the same (`becomes`); "not there" needs words on the screen:
  an empty screen or another app's proves nothing (`words_of`).
- Turning: devices turned on their side and back to their own way; a cut-off run's turn is put right
  (`sideways`, `turn_back`).
- The start of every test: app ended and opened again, or with `--stay` found and walked back to the start
  (`start_point`, `to_start`, `go`, project screens with `see`, `field`, `home`, `start`).
Self-test: `test_screen` (covers and uncovered only); the rest on devices (section 14).

## 7. Results and what people see

- Every check is told as it happens, with picture, test and device; a failure is printed at once and the device goes
  on with its next test.
- `results.json` (all devices), `todo.json` and the to-do list: one line per open item, not explained, ticked off by
  the tool itself; one box per needed pass, `[✗]` failed, `[ ]` stuck or to do, `[✓]` passed. An item needs
  `--recheck` + 1 passes; after a fix with `--install` at least two (`take_fix`); a new run takes over only what is
  open, with its own `--recheck` (`remedies.ToDo`, `boxes`, `words`; `test_todo`). Corrected 21 Dec: this line said
  every item needs two passes in a second round, which the code doesn't do.
- A first guess at the cause from `history.jsonl`; tests failing on two devices are put last (`history.py`, `put_off`).
- Slow steps are told (`slow` event).
- `--wait`: each failure once per device and cause, and again when it comes back; modules, devices that leave and
  their results are told too (`cases.news`, 19 Dec). What was told is in `told.json`: all of this run's, and the newest 2,000 of those before it (`cases.remembered`, 26 Dec). Self-test: `test_events` (`news` and how `wait` ends). Note: `news` counts
  fixes per test into a variable it never uses; a failure after a fix is new because the fix number is in its key.
- `--why`: each open case with steps, screen and log (`cases.case`).
- `watch-out.py`: the live view, a pure reader (`test_watch_out`).
- Reports only when asked (`report.py`).
- The same last line every time: `DONE PASSED|FAILED|STUCK checks= failed= stuck= [not-connected=] results=`, exit
  0, 1 or 2; STUCK when nothing failed but not everything could be checked (`finish`).
Self-test: `test_watch_out`; `test_pretend` (every check told, `results.json`, the last line and its exit code,
`--why`); `test_events` (`--wait`); `test_todo` (the to-do list); `test_history`; `test_pretend` (reports, with no serial numbers in them).

## 8. The core and its swap

- A run runs from a snapshot of `run.py`, `driver/` and `parts/` in `out/core/<id>`, whole or not at all; same code, same id;
  code that can't run is refused; a file being saved is not copied half; old snapshots tidied, those in use kept
  (`core.py`; `test_core`).
- The launcher (`run.py` in the driver's folder) starts the snapshot and stays; a run whose launcher is gone cuts
  itself off (`watch_launcher`; `test_core`).
- `--core`: each device ends its test, then the run hands over (`hand_over`) and the launcher starts the new core with
  `--carry-on`; `--core now`: devices stop, the cut test starts again from step 1, or goes on (below). A new core that can't take over:
  back to the old one (`--carry-back`), said as `core failed` then `carried on` with back (the frame's `launch`,
  `took_over`, `still_alive` keeps the run "going on" meanwhile). Self-test: `test_core` (snapshot side), `test_pretend`
  (a swap in the middle of a run on pretend devices, and a new core that fails to take over going back).
- **The frame is outside the core (step 6, 22 December):** a run copies `frame.py` once (`copy_for`, `out/frame/ID`), and
  every program of it uses that copy (`SCREEN_DRIVER_FRAME`); a core that asks for another frame is refused. It starts
  each device's process (`start_device`, `device_process`), in the run's core or in the one that device tries.
- **The staged swap (step 6, 22 December):** `--core -d DEVICE` puts the new core on those devices only, from their next
  test (`Worker.try_core`); the run and the others keep theirs, and the run's core judges (`running/trial.py`: `trouble`,
  `said`; `in_the_driver` says whose error it was). A FAIL never counts. A device that ends the run on trial is counted
  apart and the run isn't whole (`on-trial=` in the last line). `--core` gives it to all, `--core back` takes it back
  (`go_back`), `--fallback-after N` does that by itself; what was done on the trial core is then done again
  (`Worker.leave_core`), also a test that still ended there. With no swap in flight `--core back` goes to the core the
  run had before.
- **A test that goes on (26 December):** `each step by itself: true` in a test (`driver/onward.py`: `stands`, `always`,
  `marks`, `stays`). What it came to is kept from its end (`done`, `marks`, `of_steps`, `app` in `whole`) and, for a process
  that is gone, step by step (`step done`, `Worker.keep`); `Job.so_far` hands it to the device, which decides with the app
  that is there now and says so in `begins` (`goes_on`). For `--core now`, a hang, a slow device's second try, `--fixed`, a
  changed module, and `--from failed`. Twice ended in the same test gives it up only when it got no further in between
  (`Worker.count_end`). `--core now -d`: the file `stop` in the device's folder (`Halt`, `Worker.sign_to_stop`).
  Self-test: `test_onward`.
- **One swap at a time:** `out/core/swap.json` (`begin_swap`, `swap_now`, `end_swap`, `run_id`), refused with which is in
  flight and how it ends; one of a run that is gone, or that the run never heard of for 3 minutes, is taken over. The
  run takes it away once each device it was for began a test in the core, or has none left (`swap settled`).
  `versions.yaml` names who tries what (`trials`). In `actions/swap.py`: `devices_of`, `snapshot_now`, `tell`.
  Self-test: `test_trial`.
- `out/manifest.json`: which core and module versions ran, which device switched when (`manifest_takes`); `--again`
  says what changed since (`changed_since`). Self-test: `test_again`.
- **The frame (step 2, 21 December; `frame.py`).** Each part that can change during a run is kept in
  `out/parts/<part>/<id>.py` (`keep`; same code, same id; whole or not at all), and `out/versions.yaml` names the
  version a run uses (`start` writes it with the run's own code before any device starts; `write`; `named` reads it
  again only when it changed). `part` gives a part's module in that version (`load` from what was kept, `own` for the
  run's own code, `current` for the one in use); `tests` is taken at each test's start, `device` when a device's
  process starts (`device_process`, the target of every device's process). A version that can't be loaded, isn't
  there, or isn't what its name says is refused once, in plain words (`tell`), and the version in use goes on; a
  `versions.yaml` that can't be read leaves the versions in use. Going back: the old id in `versions.yaml`. Each
  `begins` says the part versions it was done with (`in_use`), and `manifest.json` has each device's changes of part
  as of modules. Self-test: `test_frame` (by itself, and on pretend devices a tests part and a device part changed
  in the middle of a run, and a broken one refused while the run goes on).

**The run's own packages (22 December; `running/`, self-test `test_running`).** Runner, worker, told, choosing, handover,
trial, report, remedies and history are in no core: the core is what talks to the devices.

- A run uses a copy of the whole folder, `out/running/<set>` (`core.running_snapshot`: whole or not at all, loaded in a program of
  its own first), and so does every program it starts (`SCREEN_DRIVER_RUNNING`, `home.use_running`). `versions.yaml` names the set (`set_in_use`,
  `trials_named`), `started`, `carried on` and `manifest.json` say each file's version.
- All a run knows is in the object `Run` (`begin`, `turn`, `end`, `made_of`), its `Worker`s, its `ToDo` and its `History`. `frame.go` turns
  it, and looks between two turns whether `running/` changed (`looked_at`, `signature`, `renew`): then `take` gives those objects the new
  code. No device stops, nothing is done again. Event: `running`, with the set, and `why` when a new one was not taken.
- Not taken, with the run going on as it is: one that doesn't load, or speaks other formats than the run (`home.formats`: `told`, `points`, `run`).
  One that breaks in use gives way to the one before (`put_back`), and an instruction it broke at is taken once more (`Run.taking`).
- A new core takes the set as it is then, or the run's when that can't be used there (`set_for`); a run that goes back to its core
  goes back to the set that core started with.
- A command while `running/` can't be used says so and does nothing.
- Known limit: a device's process keeps the set it was started with until it starts again; it only reads `fixes_in`, `put_off` and `usual`.
- A run ended from outside while a device's process starts says so in plain words (`ended_from_outside` in `run.py`; `drop_starting` ends those not up yet when the
  launcher is gone). Self-test: `test_alike`. Known limit: a run killed itself in the first instant of such a start, before any of the driver's code is loaded there.
- Their functions besides those named elsewhere: remedies: `remedy`, `read`, `waits`, `through`, `state`, `boxes`, `words`, `line`; history: `rows`, `mark_of`,
  `usual`, `slower`, `app_of`, `guess`; report: `Clock`, `result_of`, `made_of`, `write`, `lasted`, `picture`, `kept_text`, `page`.

## 9. Modules

- Files in `modules/` and the project's `modules/`; a file starting with `_` is left alone; reloaded when changed;
  tried in a program of their own first; all steps of a module count or none; modules use `driver.kit` only and each
  other's steps by name (`only_the_kit`); devices try them one at a time (`modules.py`).
- `ABOUT = {'kit', 'uses', 'hooks'}`: a version whose steps aren't there yet waits, the old one stays.
- Hooks `joins`/`leaves` per device, `before_run` once; `before`/`after` each test (`around`); a `Stuck` stops what it
  guards; any other error drops that module's hooks but keeps its steps; a stop from the run passing through a hook is
  not the module's fault (20 Dec).
- Whatever is wrong with a module only makes its own tests STUCK.
Self-test: `test_modules` (12 tests).

## 10. Devices, projects, lists

- `devices.yaml` beside `run.py` (this computer's devices, what each `has`, what must `never` run), a project's own on
  top, point by point; groups (`emulators`); `--setup` writes it.
- Bans: `SCREEN_DRIVER_NEVER` and `never` (e.g. nothing that clears data on the TCL); a banned or unmet `needs` test
  is "· no run" from the start, the same words for every test. A ban names a test or a step: a banned step bans
  every test that has it.
- A device asked for but not connected doesn't stop the others; one with a command is started and joins; a run that
  passed without it says so (`absent`, `chosen`, `launch`, `comes_up`).
- Projects: `project.yaml`, tests, lists, `map.yaml`, `app.py` for hard parts; the engine knows no app.
- Lists: one-liners of tests and options; the command line counts more (`plan`, `Lists`).
- Test YAML is validated before anything runs (`--check`, `mistakes`, `valid.py`).
Self-test: `test_lists` (lists in lists, their devices, options and values, mistakes;
bans from the file and the environment, a banned step banning every test with it), `test_setup` (`--setup`,
`devices.yaml`), `test_pretend` (`all`, a device not connected), `test_flags`.

## 11. Device quirks in the code today

Each becomes a quirk package or a self-test, never silently dropped (FRAME-PLAN section 6).

**The quirk packages (step 5, 21 December; `parts/quirks.py`: `traits`, `fits`, `entries`, `chosen`, `check`,
`Quirks`, `described`, `explain`, `for_device`, `root`, `code_root`, `asked`, `hooks_of`, `unasked`, `renew`, `trial`,
`as_it_is`, `package_from`, `screen`, `counts` (an entry with `project:` is left out where that project isn't there); `Dev.quirk`,
`Dev.quirks_every` in `droid.py`).** **Outside the core since 21 Dec (owner: "what if a core is switched in that doesn't
have the quirks in it?"):** `quirks.yaml` and `quirks/` are read from the driver's folder whichever core runs, every
device object gets them as it is made (a run, `--look`, `--map`, `--sanity` alike), `begins` records each package's
version, and a core that never asks a hook of a package in use (its code, the modules, the project's code) is refused
at its check, so also on `--core`. A device's traits are read from
`getprop` as its process makes it (`android`, `maker`, `emulator`), and since 22 December from `wm size; wm density`
(`width`, `height`, `dp`; all optional: one that isn't said fits nothing); `quirks.yaml` chooses packages in `quirks/` by
them, every fitting entry in order; the core asks `d.quirk('hook', ...)`, and the first package with that hook that
gives something back does it, otherwise the core's own way. A trait that can't be read is unknown and fits nothing;
a trait, a package or an entry quirks.yaml gets wrong is said and left out, a package that can't load too, and the
device goes on; a core whose quirks.yaml names what isn't there is refused (`core.check`). The device's log says its
traits and quirks at its start, `begins` names them (`quirks`), `--explain -d` reads them from the devices. The
pretend devices claim traits (fast: an Android 17 emulator; slow: an Android 10 Motorola; hang: an Android 8
emulator). Self-test: `test_quirks`. **Taken anew during a run (22 December):** before each test a device looks whether
`quirks.yaml` or `quirks/` was changed (`as_it_is`) and takes what is new (`renew`; tried first in a program of its
own, `trial`). What can't be used takes nothing away: the version before stays, and with a `quirks.yaml` that is not
in order the whole choice stays; said once, as a `module` event. `out/manifest.json` has each change. Moved: `open_with`'s Android 9 and older walk to a folder (below),
in `quirks/browse-folder-from-the-top.py`, the same Android versions as before. And the six in the core marked below, each now a package applied to every device (`when: {}`) as before,
narrowed to traits once that is proven on the devices. **The rest, 22 December:** the owner missed them in the folder:
seven of the first fifteen had been moved. All code that touches a device was read again, also for quirks that don't look
like one (a word in a list, a check of the serial, a wait): eight more packages. What stays has its reason below.

| Quirk | Where |
| --- | --- |
| Android 9 and older: their Files app crashes when asked for a folder: walked to it from the top (was `sdk >= 29` in `open_with.show_folder`) | `quirks/browse-folder-from-the-top.py` since 21 Dec |
| Android 10's folder picker hides the device's own storage until asked | `quirks/picker-show-internal-storage.py` since 21 Dec (was `app.py` `hidden`, `show_internal`) |
| Android 10's picker button says `ALLOW ACCESS TO "X"` | `quirks/picker-allow-access-button.py` since 21 Dec (was `app.py` `pick_folder`) |
| Values in single quotes in a screen's nodes (seen on Android 10) | `droid.py` `attributes`: stays in the core, it is reading XML right |
| Android 10 keeps the home screen upright after a start: the turn is set once more. Android 16 even writes the home screen's upright into the setting (Motorola, 24 Dec): what is set is what the test turned it to | `quirks/turn-again-after-start.py` since 21 Dec (was `droid.py` `start`) |
| Android 10: a tap on the middle of a file's card selects it instead of opening | `quirks/open-by-name-in-files.py` since 22 Dec (was `modules/open_with.py`) |
| Android 12: `uiautomator dump` crashes while a screen changes (20 tries) | `quirks/screen-dump-tries.py` since 21 Dec (was `droid.py` `read_screen`) |
| Android 12: a look while the app starts can hold what came before | `quirks/first-page-look-again.py` since 21 Dec (was `app.py` `fresh_start`) |
| Android 12: a just-started device leaves the shade down | `quirks/close-the-shade.py` since 21 Dec (was `droid.py` `wake`) |
| Android 8: the status bar is "another app in front" for a moment | `quirks/status-bar-for-a-moment.py` since 22 Dec (was `steps.py` `becomes`) |
| Android 8: adb can't turn Wi-Fi on or off; an emulator's root may | `quirks/wifi-needs-root.py` since 22 Dec (was `modules/around.py`) |
| Android 8: `dd` has no `conv=notrunc` | `quirks/write-over-without-dd.py` since 22 Dec (was `saved_data.py`) |
| Older Androids: the folder picker's button is SELECT | `quirks/picker-select-button.py` since 22 Dec (was a word in `app.py` `pick_folder`) |
| Android 13 and newer ask about notifications over the app | `quirks/asks-about-notifications.py` since 22 Dec (was `downloading.py`) |
| Motorola: "Waiting for the server" while the app starts is not its first page | `quirks/wait-past-the-waiting-page.py` since 22 Dec (was `app.py` `fresh_start`) |
| An emulator's battery is made up | `quirks/battery-is-made-up.py` since 22 Dec (was a check of the serial in `guards.py`) |

**Not quirks, and why they stay** (22 December):

| What | Where | Why |
| --- | --- | --- |
| Motorola: "a series card behind the bottom bar is tapped through it" (`broken-download`, 20 Dec) | nowhere | Wrong: a card's box ends at the bar, so its visible part is tapped; seen at the Moto's size on an emulator, 27 taps of 27 opened the card. Android 12 did it too on 22 Dec, on a card in full view: most likely the list was taking in the book the server had just been given (not proven: 245 more taps on five emulators, with the server changing too, lost none). `open series` tries again, and a tap that brings nothing says in the log where it went, and whether Android got it (`Dev.got`) |
| One crash heard of twice (seen on Android 10) | `modules/crash.py` | it waits for the log to be quiet, right on any slow device |
| A phone on Wi-Fi gets another name or port; " (2)" | `health.py` | the connection's, and needed before traits can be read |
| Play Protect asks during an install | `parts/device.py` `install`, `asking` | any phone with Google Play, before its traits are read |
| Values in single quotes | `droid.py` `attributes` | reading XML right |
| ALLOW, JUST ONCE, USE THIS FOLDER in capitals | `app.py`, `open_with.py` | the same words, written as older Androids do |
| `logcat -c` refused by some devices | `droid.py` `from_now` | reading from a moment on is right everywhere |
| An emulator that is worn out, or started again | `health.py`, `droid.py` `worn_out` | measured on every device; what can be started again goes by how it is connected |
| A web page's change told late to Android (a Motorola, the tablet) | `reader.py` `text_controls`, `epub-pages.yaml` | not one kind of device, and the way round it is through this app's own bar |
| `cmd package uninstall` or `pm uninstall` | `saved_data.py` | the second is tried where the first fails |

## 12. Fixes made in runs, with their reason

| When | Fix | Where | Self-test |
| --- | --- | --- | --- |
| 20 Dec | The stuck report says when the driver deals with a device itself | `remedies.py` `ITSELF`, core `dce301a7c772` | `test_todo` |
| 20 Dec | A fresh start waits for the cleared app's first page, twice | `app.py` `fresh_start`, core `d4c3befa02f8` | on devices (section 14) |
| 20 Dec | A stop from the run passing through a module's hook leaves its hooks on | `modules.py`, core `8c0ed08f19f2` | `test_modules` |
| 20 Dec | Test fixes: api-key-sign-in, awkward-names, marked-read, epub-pages, removed-downloads, find-details | project tests | the tests themselves |
| 19 Dec | `--wait` per device and cause; the app put back on an emulator before telling | `cases.news`, `get_ready` | `test_events` (`--wait`), `test_ready` (putting back) |
| 21 Dec | `--again` crashed on `only_failed` | `last_run` | `test_again` |
| 21 Dec | A killed run counted as going on for 60 s more | `cases.gone`, `run` | `test_gone` |
| 21 Dec | `--setup` wrote a device named after its own serial down a second time, and `devices.yaml` was out of order for every command after it; its report said such a device was "not in the file yet" | `inventory.known` | `test_setup` |
| 23 Dec | "The app did not crash" passed on a device that had gone: its log could not be asked | `whether_it_crashed` | `test_crash_told` |

## 13. Every function of `run.py` (now in `run.py`, `parts/` and `actions/`), and of `frame.py`

So that none is moved without a home. Of the frame: `use`, `id_of`, `code_of`, `keep`, `start`, `write`, `named`,
`part`, `current`, `own`, `load`, `in_use`, `tell`, `device_process`. Module level: `longest_wait`, `run_test`, `steps_of`, `stop_with_run`,
`left_alone`, `get_ready`, `install`, `asking`, `quoted`, `put_off`, `build`, `trouble_of`, `work`, `manifest_takes`,
`run`, `before_run`, `take_fix`, `carry_on`, `swap_core`, `launch`, `took_over`, `still_alive`, `in_words`,
`finish`, `excluded`, `absent`, `chosen`, `last_run`, `fixes_in`, `tell_run`, `taken`, `jobs_of`, `fixed`, `gone`, `add`,
`remove`, `pause`, `brief`, `setup`, `check_sanity`, `load_step`, `look`, `make_app`, `main`, `write_reports`,
`its_folder`, `changed_since`, `plan`, `parser`, `gather`, `apply`, `fits`, `flag`, `of_test`, and each package's `do`.
Classes: `Test`, `Worker`, `Association`, `Parser`.

## 14. Proven on devices only

What only means something on a real screen. A self-test would need a pretend screen, and would then prove the pretend
screen, not the driver. These are proven by the device tests and commands below, on the emulators (never risky ones on
the TCL), and are part of the comparison run of the old and the new driver (FRAME-PLAN, section 0).

| What | Why no self-test | Proven by |
| --- | --- | --- |
| `--look` | prints what the device shows | `run.py --look -d phone`: names what is on the app's page |
| `--map`, `--to` | writes what a device shows into `map.yaml` | `run.py --sanity -d phone` compares the map's pages with what is shown; `--map` itself only when a page is added |
| `--sanity` with `-d` | opens the app's pages | `run.py --sanity -d phone tablet` |
| `--sideways`, turning (`sideways`, `turn_back`) | Android turns the screen | tests `turned-device`, `open-with`; lists `pages`, `reading` (sideways entries) |
| `--stay` | finds its way in the real app | `run.py quick -d phone --stay` with the app left on another page |
| `--autopilot` restarting a real device | restarts a phone | only on the owner's say; the refusals around it are in `test_health` |
| The install question (Play Protect) | Android's own window | seen on the TCL and the Moto with `--install`; said once |
| Reading the screen (section 6): uiautomator2 and its fall-back, taps, `reveal`, `fill`, the keyboard, waking, opening the app | Android's reader and input | every device test; the quirks of section 11 by `folder-access`, `card-library`, `open-with` (Android 10), `first-start-slow` (Android 12, Moto) |
| The guards (screen on, battery, storage, clock) | the device's own settings | any full run; proven on the TCL on 17 Dec, a killed run too |
| A fresh start waits for the app's first page (20 Dec) | the app's own start | tests `fresh-start`, `first-start-slow` on the Moto and Android 12 |
