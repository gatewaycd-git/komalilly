# komalilly-screen-driver

Uses an app on an Android device the way a person would, and checks what it does. It reads what is on the
screen, finds buttons and fields by their words, and makes sure each step worked before taking the next. It isn't tied
to a screen size, an orientation or an Android version: the same steps run on a phone, a tablet, Android 8 and
Android 16.

**It only needs `adb`.** Any phone or tablet with USB or wireless debugging turned on will do. Emulators are one way
to get devices you don't own, not a requirement.

The driver itself knows no app. What is about one is in a **project folder**: which app it is, what its screens look
like, its tests. Komalilly's is [`projects/komalilly`](projects/komalilly/README.md); [make your own](#your-own-project)
for another app, here or in that app's repository.

> Tests do what they say: clear an app's data, change and delete files. Use a test copy of the app, and a device or an
> account where nothing can be lost.

**In a hurry, or a model?** `python run.py --brief` is all you need to start: what to reach for when, the round of work and
the rules on one page ([`BRIEF.md`](BRIEF.md)), then the tests, steps and devices there are.

## What it can do

**A run isn't a batch job you start and wait for. You steer it while it goes on.** Each device ends the test it is in and
then does as it was told, so there is no need to wait for the end of a run, or to stop it and start it again.

| While a run goes on | How | More |
| --- | --- | --- |
| add tests, at the end, next, or as the third in line; also for a device that isn't in the run yet | `--add TESTS`, with `--next`, `--place 3` or `-d DEVICE` | [More tests, another order](#more-tests-another-order-or-fewer) |
| take tests out | `--remove TESTS` | the same |
| have a corrected test done again | `--fixed TEST` | [A fix](#a-fix-while-the-run-goes-on) |
| put another app on the devices, after a fix or without one | `--fixed TEST --install`, `--add TESTS --next --install`; `--build` builds it first | [Another app](#another-app-in-the-middle-of-a-run) |
| change the driver's own code, on all devices or on one first, and go back | `--core`, `--core -d DEVICE`, `--core back` | [Changing the driver](#changing-the-driver-during-a-run) |
| change or add a step of your own | save the file in `modules` | [Modules](#modules) |
| have the devices to yourself for a while | `--pause`, `--resume` | [A break](#a-break) |
| be told when something happens, and see all about a failure | `--wait`, `--why` | [Being told](#being-told-when-something-happens) |
| see it all on one screen | `python watch-out.py` | [Watching a run](#watching-a-run) |

| In a test | More |
| --- | --- |
| tap, hold, type, scroll, go back, turn the device, wait for something, and check what is there or isn't, by the words on the screen | [Writing a test](#writing-a-test) |
| clear the app's data, end it, make it crash, or leave it for another app | the same |
| put files on the device, run commands there, ask a server | the same |
| take away and give back a memory card, Wi-Fi, or the line to a server on this computer; slow that line down | [What is around the app](#what-is-around-the-app) |
| open files from another app, also in the awkward ways some apps send them | [Files from another app](#files-from-another-app) |
| run in variations: other values, on its side, as part of lists | [Lists of tests](#lists-of-tests) |

| By itself | More |
| --- | --- |
| keeps a test away from a device that isn't meant for it, and says why | [Your devices](#your-devices) |
| starts emulators that aren't running, once `devices.yaml` allows it | the same |
| starts a frozen, slow or crashed emulator again and does the test once more, and finds a phone on Wi-Fi under its new name | [When something hangs or ends](#when-something-hangs-or-ends) |
| ends a step at once when the app crashed, and doesn't blame the app for a slow device | [What the driver notices](#what-the-driver-notices-during-a-test) |
| keeps a to-do list, and a history that gives a first guess at what is to blame | [Results](#results) |
| goes on after a run was cut off, with what is left | [A break](#a-break) |

Without a run: check tests with no device (`--check`), print the screen in the words a test can use (`--look`), find words that
are gone from the app ([`--sanity`](#the-map)), write [reports](#reports), and say what a command line would do without doing it
(`--explain`).

## What you need

- Python 3.9 or newer, with the packages in `requirements.txt`.
- `adb`, from Google's [platform tools](https://developer.android.com/tools/releases/platform-tools). It is looked for
  in `ADB`, then on the `PATH`, then in `ANDROID_HOME` and `ANDROID_SDK_ROOT`.
- The app, installed on the device (`adb install <apk>`).
- What the project asks for; see its README.

## A real device

1. In Settings > About, tap the build number seven times to show Developer options.
2. There, turn on **USB debugging** and plug the device in, or use **Wireless debugging** and
   `adb pair <address>:<port>`, then `adb connect <address>:<port>`.
3. Accept the question on the device. `adb devices` lists it as `device`.

Leave the screen unlocked while a test runs: it uses the real screen.

## Emulators (optional)

With [Android Studio](https://developer.android.com/studio), use its Device Manager. Without it, get the
[command line tools](https://developer.android.com/studio#command-line-tools-only), put `cmdline-tools/latest/bin`,
`platform-tools` and `emulator` on the `PATH`, and then:

```sh
sdkmanager "platform-tools" "emulator"
sdkmanager "system-images;android-36;google_apis;x86_64"
sdkmanager "system-images;android-31;google_apis;x86_64"
sdkmanager "system-images;android-26;default;x86_64"

avdmanager create avd -n phone    -d pixel_7      -k "system-images;android-36;google_apis;x86_64"
avdmanager create avd -n tablet   -d pixel_tablet -k "system-images;android-36;google_apis;x86_64"
avdmanager create avd -n android12 -d pixel_2     -k "system-images;android-31;google_apis;x86_64"
avdmanager create avd -n android8 -d pixel_2      -k "system-images;android-26;default;x86_64"

emulator -avd phone -port 5554 &
emulator -avd tablet -port 5556 &
emulator -avd android12 -port 5558 &
emulator -avd android8 -port 5560 &
```

- On a Mac with Apple silicon, use `arm64-v8a` in place of `x86_64`.
- The emulator needs the processor's virtualization: `emulator -accel-check` says whether it can use it.
- The app has to be built for the emulator's processor (`x86_64` on most PCs).
- `adb devices` calls them `emulator-5554` and so on. Each takes about 2 GB of memory; run as many as fit.

These four are a small phone, a tall phone and a tablet, on the oldest Android the app supports, one in between and a
recent one.

## Your devices

```sh
python run.py --setup
```

writes the devices that are connected down in `devices.yaml`, and says what there is to test with and what is missing: which
tests each device can do, why it can't do the others, which settings and commands aren't there yet. Do it again after
plugging in another one; what is in the file stays as it is. The file stays on this computer (git leaves it out).

```yaml
install: adb -s {serial} install -r app.apk    # for --install
build: ./gradlew assembleDebug                 # for --build
values:                          # settings the tests ask for; passwords stay in the environment
  NOTES_SERVER: 127.0.0.1:8080

groups:
  emulators:
    has: [test server, an app that may be cleared]

devices:
  phone:
    serial: emulator-5554
    groups: emulators
  tablet:
    serial: [R52N, adb-R52N-x._adb-tls-connect._tcp]    # by cable and by Wi-Fi
    has: []                      # somebody's own: only tests that need nothing run there
    never: [replaced-file]       # a test or a step that must not run there, whatever the device has
```

**A device that isn't running can be started by the run.** Give it the command that starts it, and the switch that allows it:

```yaml
  phone:
    serial: emulator-5554
    start: X:/Android/Sdk/emulator/emulator.exe -avd phone_api35 -port 5554
    may be started: yes          # without it the command is never used: the device is only named as missing
```

When a run begins and such a device isn't there, it is started, apart from the run (it goes on when the run ends), and the
others begin meanwhile. Once it is done starting it joins the run with its tests. One that isn't up after 6 minutes is
named, and the run goes on without it. When none of the devices is there, the run waits for the first one. An emulator's
command needs its `-port`, so that it comes up with the serial written here. A device asked for by its name (`-d phone
tablet`) that isn't there doesn't stop the others either: it is named as not tested.

**A name with spaces.** A phone on Wi-Fi is named by adb after its service, and when adb found it twice it adds " (2)":
`adb-R52N-x (2)._adb-tls-connect._tcp` is still the device written down as `adb-R52N-x._adb-tls-connect._tcp`. In the
`install` command `{serial}` comes in quotes when it has a space in it.

**A test only runs where it has what it needs.** What that is the driver finds in its steps: `fresh start` needs `an app that
may be cleared`, a `web` step that changes something needs a `test server`, `memory card` needs `a memory card may be made`. A test can add to it with `needs: [a pen]`, a
project's own step with `@step('empty the bin', needs='test server')`, and `project.yaml` explains the words under `needs`.

**Another answer for one app.** A `devices.yaml` in the project's folder goes on top of this one: what it says about a device,
a group or a command replaces what is said here, and the rest stays, point by point. Devices that are only in that one
are added. So a device can have a test server for one app and
not for another, and each app its own `install` and `build`:

```yaml
install: adb -s {serial} install -r notes.apk
devices:
  tablet:
    has: [test server]           # its serial, and what must never run there, still come from the other file
```

A device nobody wrote anything down for has nothing, so such tests never reach it by mistake. The run says what it leaves
out and why, and the viewer shows `· no run` there. What a group and its device say adds up, and so do bans in the environment
(`SCREEN_DRIVER_NEVER="tablet=replaced-file,fresh start; phone=..."`).

## Running it

```sh
pip install -r requirements.txt
python run.py                               # says which tests and lists there are
python run.py replaced-file                 # one test, on the only device connected
python run.py replaced-file moved-files     # several
python run.py reading -d phone tablet       # a list of tests, on two devices
python run.py all -d all --autopilot        # every test on every device, with nobody there
python run.py missing-file -s READING_MODE=Continuous    # with a value of your own
```

Tests and lists are found by their name in the project's `tests` and `lists`, or given as files. What a project needs to
know, such as a test server and its account, it takes from the environment or from `--set`. Nothing of it is stored in
the repository or printed.

| Option | What it does |
| --- | --- |
| `-p FOLDER` | the project, when there are several: a name in `projects`, or any folder with a `project.yaml`. Also `SCREEN_DRIVER_PROJECT`. Started inside such a folder, it is that one |
| `-s NAME=value` | values for the tests (`--set`), over those they have |
| `-d all`, `-d phone tablet` | which devices: all, or by name, group or serial; `-d SERIAL=NAME` gives one a name for this run |
| `-x tcl`, `--exclude-devices tcl` | leave these alone, whatever `-d` or a list says; without `-d`: all the others |
| `--fast` | stop on all devices at the first check that doesn't pass |
| `-v` | print every check as it comes; without it only the to-do list and the result (all of it is in `out` either way) |
| `--again` | only what didn't pass the last time, on the devices where it didn't. A run that was cut off goes on where it was |
| `--autopilot` | for when nobody is there: frozen real devices are restarted too, and the run doesn't wait for a person ([more](#when-something-hangs-or-ends)) |
| `--fixed [TEST ...]` | tells a run that is going on that these tests, or all that failed or got stuck, have a fix; with `-d` only for those devices. A test named that didn't fail is done once more all the same ([more](#a-fix-while-the-run-goes-on)) |
| `--add TEST ...` | the same as starting them while a run is going on ([more](#more-tests-another-order-or-fewer)), but never starts a run of its own |
| `--remove TEST ...` | takes tests or lists out of the run that is going on, on all devices or those given with `-d`: the ones they haven't begun, and those that wait to be checked again. What was done stays, with its result |
| `--pause` | each device ends the test it is in, then waits; with `-d` only these devices ([more](#a-break)) |
| `--resume` | goes on after that with what is left, also when the run was ended meanwhile |
| `--core [now]` | gives a run that is going on the driver's code as it is now, see [Changing the driver during a run](#changing-the-driver-during-a-run) |
| `--core -d DEVICE...` | the same for some devices first, on trial; `--on` says the same as `-d` |
| `--fallback-after N` | with it: a device goes back to the others' code by itself once the new one was in trouble in N tests there |
| `--core back` | takes a trial back, or gives the run the code it had before |
| `--next` | they come before all a device still has to do, also what it does again after a fix, right after the test it is in. One that is waiting already moves to the front |
| `--place N` | they come at this place in each device's line: `--place 1` is `--next`, `--place 2` comes after one other, and so on. The test a device is in doesn't count; a place past the end is the end. One that is waiting already moves there: `--add moved-files --place 3` |
| `--wait` | says nothing until there is news (a test ended, passed or not; a device was restarted or left; the run is over), then tells all about it and ends ([more](#being-told-when-something-happens)) |
| `--why [TEST ...]` | all about what didn't pass, now or after the run |
| `--install` | puts the newest version of the app on each device first (with `--add` or `--fixed`: [after the test it is in](#another-app-in-the-middle-of-a-run)), with the command under `install` in `devices.yaml` |
| `--recheck [TIMES]` | what passes after a fix has to pass once more at the end, or so many times, 6 at most. For the whole run, or with `--fixed`. `--install` with `--fixed` always does this, once at least, and also for what had passed with the app before |
| `--recheck-failed` | after a fix with `--install`, only what had failed is checked again, not all that had passed. Sooner done, but the run then doesn't say whether the new app broke something else. For the whole run, or with `--fixed` |
| `--build` | builds the app before that, with the command under `build` in `devices.yaml`. `--fixed TEST --build` does it all after a fix; when the build fails, its errors are printed and the run is told nothing. It runs with a low priority; a build tool that works in a process of its own has to be told too (Gradle: `--priority=low`) |
| `--pause-after-stuck N` | a device that got stuck in N tests in a row for the same reason waits, as with `--pause`, and the others go on: its own state is probably wrong (signed in somewhere else, a window in the way). The to-do list says so. Put it right, then `--fixed` and `--resume -d DEVICE`. Without the flag N is 2; `0` is never. With `--autopilot` nobody could put it right, so the run ends without the rest of its tests. Also in a list's options, or in a test's own `flags` |
| `--no-restart` | never restart a device, not even an emulator |
| `--report-html` | writes a report for people when the run is over: one page that can be handed on (see [Reports](#reports)). Without tests: of the last run |
| `--report-json` | the same report for programs. Give one of them, both, or neither: then no report is written |
| `--check` | only check the test files; no device is needed |
| `--explain` | say what this command line would do, and where each flag is from, without doing it; with `-d` also what is special about these devices |
| `--with CONFIG ...` | the flags and devices of a config, without its tests; see [Lists of tests](#lists-of-tests) |
| `--from 7`, `--from failed` | start at that step, with the screen as it is now; or each device where it stopped |
| `--stay` | don't restart the app for each test (below) |
| `--sideways` | with the devices turned on their side; they are turned back after |
| `--app ID` | another app ID than the project's |
| `--map PAGE` | open a page, with `--to` and the steps that lead there, and write what is on it into the project's map; see [The map](#the-map) |
| `--sanity` | can the driver still find its way around the app? See [The map](#the-map) |
| `--look` | print what is on the screen now, as a test can name it; for writing tests. While a run goes on, only on a device that isn't in it, is through, or is paused, and refused on others: it wakes the device and closes its notification shade |
| `--brief` | start here: how to work with this, with the tests, lists, steps, modules and devices there are |
| `--setup` | write the connected devices down, and say what is missing; see [Your devices](#your-devices) |
| `--new FOLDER` | make a new project to start from |
| `--out FOLDER` | where results, logs and pictures go, instead of the folder `out` here. Commands for a run that was started with it (`--wait`, `--fixed` and so on) need it too |

`-d` takes the names and groups in [`devices.yaml`](#your-devices), or serials. `-d all` is every device that is connected.
A device that is in the file but not connected doesn't stop the others, whether it was asked for by its name, as one of a
group or with `all`; only when none is there nothing is run. The run says first `not connected, so not tested: tcl`, again
in its last line (`not-connected=tcl`), and the reports have it too.
`-x` (`--exclude-devices`) takes the same names and leaves those out of this one run, with nothing to change in the file. It
goes with the start of a run, `--add`, `--remove`, `--look`, `--sanity` and `--map`; not with `--core`: name the devices that
are to try new code with `-d`.

All devices start together, each in a process of its own. A test that doesn't pass holds nothing up: the device goes on
with its next one, and the others don't notice. Only tests marked `one device at a time`, which change the server, wait
for each other, and only `--fast` stops everybody.
What doesn't pass is printed at once, with its picture, so it can be looked into while the rest goes on.

## Steering a run that is going on

Commands for a run are given in another window, while it goes on. The run has to stay open in its own: when the program that
started it ends, the run is cut off (`--resume` goes on with it).

### More tests, another order, or fewer

There is one run in a folder, and what is started while it goes on joins it:

```
python run.py replaced-file -d phone                # the run
python run.py missing-file moved-files -d tablet    # joins it, with a device that wasn't in it
python run.py reading                               # for all its devices: what each doesn't have yet
```

Each device gets the tests it doesn't have already, and those it can do; free devices begin at once, the others after
the test they are in (`--next`), at a place further on in their line (`--place 3`, as the viewer counts them), or at their
end. What a device has had in this run is only done again with `--fixed`, or with `--add` and `--install` (another app).
What was started by mistake, or isn't wanted any more, is taken out again with `--remove moved-files -d tablet`; a test in the
middle of its steps goes to its end, and one whose file was deleted is left out when its turn comes. The viewer follows all of
it: devices and tests appear and go as they do here, within a second or so, without starting it again. A test that hasn't
begun shows its place in that device's own order (`next`, `2nd`, `3rd`), which needn't be the order of the rows: what failed on
two devices and has no fix yet is done last by the others.

### A break

`--pause` lets every device end the test it is in, and then nothing is done until `--resume`: the devices are
free meanwhile. Nothing is lost or done twice, which is why it is better than ending the run. With `-d tablet` only that
one rests. What is told to a paused run (`--fixed`, more tests) is done after `--resume`. `--wait` says when everything
rests. A run that was ended while it was paused, or in the middle of its tests, goes on with `--resume` too: a new run is
started then, with all that hasn't passed, also the tests that hadn't begun. With nothing to pause or to resume, both only say so.
To end a run early without cutting a test off, take out what it hasn't begun: `--remove all`.

### What a run keeps from its start

A run works with the environment it was started in. A test that needs something set since then isn't added, and that is said:
it comes with the next run.
Options such as `--autopilot` and `--fast` stay as the run was started with. A value (`-s`) that differs from the run's makes
it another test, with the value in its name. The command says what it added and ends; the run goes on in its own window. When
it ended in just that moment, that is noticed, and these tests are a run of their own. Two runs side by side need a folder
each (`--out`) and different devices.

### A fix while the run goes on

Correct the test or the app and say so from another window:

```
python run.py --fixed replaced-file              # the test was corrected
python run.py --fixed replaced-file --install    # the app was: each device gets the new version first
```

Each device finishes the test it is in, goes back to that one if it had failed there, and then goes on where it was. What
passes now is ticked off on the to-do list. Nothing is done again that nobody said has a fix, with one exception: with `--install` the app is another one, so what
had passed before is checked once more at the end (`✓ ↻ again` in the viewer, grey-blue there and in its bars: what passed stays counted meanwhile); with `--recheck-failed` only what had failed. A run only counts as passed when
everything passed with the app that is on the devices now. `--install` needs the
command that installs the app on one device: `install: adb -s {serial} install -r app.apk` in `devices.yaml`.
No device waits for the others: one that is through with its tests goes straight on to what it has to check again, and one
that has nothing left takes whatever is added to the run. Tests that only one device may do at a time are left for later while
another device is at one.
When the run is over, `--again` does the same.

`--fixed` without a name takes what failed or got stuck, on every device where it did; `-d` narrows it to some. A test that is
named is done again where it failed. When it failed nowhere, it is done once more wherever it is over, so a test that passed can
be seen again: `--fixed reading -d phone`. One that is still to come is read afresh and done in its turn. A name the run doesn't
have is refused, with the names it has. It also brings back a device that left the run, once that is well again (with `-d` only
those named; with `--install` all of them, as a run has one app).

### Another app in the middle of a run

`--install` (or `--build`) with `--add` swaps the app without a test having failed:

```
python run.py --add swiped-two-pages reader --next --install                     # these next, with the new app
python run.py --add swiped-two-pages --next --install --recheck-failed -d phone  # and what passed before isn't done again
```

Each device finishes the test it is in, gets the new app, and does these tests, also when they had passed or failed in this
run already; then it goes on with what it has left. No test is cut off or begun again for it. All devices of the run that
have something left to do get the app, with `-d` too, which only says who does the tests: a run has one app. As after a fix,
what had passed with the app before is checked once more at the end, unless `--recheck-failed` is given.

### Being told when something happens

`python run.py --wait` sleeps until there is news, for a person or a program that sees to the fixes, so nobody has to look
again and again. Then it tells all that is new since the last time, and ends:

- how each test ended on each device, also one that passed
- each check that failed or got stuck, once for each device and cause, and again if it comes back after a fix
- a device that was started again, given up, or left the run; trouble with a module, or with new driver code on trial
- a device that asks about an install: it has to be answered on its screen, within 200 s
- new driver code that failed, and which one the run goes on in
- that everything is paused, that the run was cut off, or that it is over

It ends with 1 when something in that was wrong, and with 0 otherwise, so 0 doesn't mean that the run is over: that is said
in words, `the run is over: PASSED`. What comes while no `--wait` is there, the next one tells. Use one at a time: they share
what was told already. Without a run it waits ten minutes for one to start.

A failure is told with everything about it. `--why` prints the same for all that is still open, or for the tests named,
at any time:

```text
[ ] android8, moto: a page that isn't loaded yet says why (missing-file 9) → correct the app or the test
  FAIL on android8, moto: missing: ["~couldn't be read"]; there: []
  passed on: phone; not there yet: tablet
  app: 1.0.0 2026-12-12 09:56:59; test: .../tests/missing-file.yaml
  what was done: ...          the last eight steps
  on the screen: ...          its words
  the app's log: ...          its last warnings, errors and notices
  picture: out/android8/missing-file-09-FAIL-a-page-that-isn-t-loaded-yet-says-why.png
```

So one round of work is: `--wait`, correct it, `--fixed`, and `--wait` again, until the run is over.

### Working on a test

It goes quickest with `--fast`: a wrong step ends the run everywhere within seconds. Change the test,
then `--again`, or `--from failed` to go on from that screen.

**`--stay`** (or `SCREEN_DRIVER_STAY=1`) leaves the app running between tests. The driver looks where it is (an open
book, a folder picker, a dialog, a book's page, outside the app, ...), writes that in its log, and finds its way to the
start from there. Without it the app is ended and opened again before each test.

## What the driver notices during a test

**Worn-out devices.** After some hours an emulator's own services can take its whole processor: everything takes ten times
as long, and what should pass fails. Before each test the driver closes the app and looks whether the emulator is at rest; if
not, it is started again first. When four looks at the screen in a row take over 4 s each, the test goes no further: that says
nothing of the app, so the device is started again and does the test once more. `--no-restart` turns both off; a real device
isn't restarted for this.

**"… isn't responding".** Android's window about an app that hangs or keeps stopping lies over everything and takes the taps
meant for the app. The driver knows it in every language, and who it is about. Another app's is closed, and the test goes
on; the fourth one in a test means that the device can't keep up. The tested app's own is a `FAIL`. Android's own (`Process
system`, the system bars) means that the device jammed: it is started again and does the test once more. A command that the
device never answers counts as that too. After a jam the restart comes first, before anything is installed or looked at.

**Late steps.** The driver remembers how long each step mostly takes. One that takes over twice that, and 10 s more, is looked
into while it is going on (after 30 s where it isn't known yet, and every 30 s from then): when the app has crashed or is gone
the test ends there, and doesn't wait for what can't come. The device is started again and does the test once more, and what
comes of that counts, when Android itself hangs (it can do so in part: taps arrive, but no job is begun any more), when a look
at the screen takes over 2 s, or when the step goes far beyond its usual time. Each such look is in the device's log, as
`late: 41 s, mostly 12 s; looked into`.

**Listening to the log.** While a test runs the driver also follows the device's own log, so it needn't wait to find out: when
the app crashes, hangs or is ended, the step stops there, within about five seconds; when Android's own parts jam (its screen
bars, or its watchdog), the device is started again and does the test once more. What other apps say is left out. A check that
didn't pass also tells what the app complained of since its step began (`the app's log meanwhile: ...`).

A test that failed on two devices and has no fix yet goes to the end on the others: what may well pass comes first.
It is still done there, as it says whether only some devices have the fault.

## Lists of tests

A list is a YAML file in the project's `lists`, run by its name. It can hold tests, other lists, and the same test
several times in different variations:

```yaml
name: Reading, in every way
devices: [phone, tablet]          # when -d doesn't say otherwise
options: {autopilot: true}        # as on the command line: autopilot, fast, stay, sideways, restart, app, verbose,
                                  # recheck, recheck_failed, pause_after_stuck
with: [emulators]                 # other configs: their options and devices first, this one's over them
values: {BOOK: Alpha 01}          # for all its tests
tests:
  - replaced-file
  - missing-file: {values: {READING_MODE: Continuous}}
  - missing-file: {sideways: true}
  - downloads                     # another list
```

`python run.py reading` runs that, `python run.py reading -d moto` the same on another device, and
`python run.py reading --again` only what didn't pass. In the results a variation has its values in its name:
`missing-file (Alpha 01, Continuous)`.

A value is taken from the nearest place that has it: the variation in the list, then the list's `values`, then `--set`, then
the test's own `values`, then the environment. So `-s BOOK="Beta 02"` doesn't change a book that the list names.

**Configs.** A list is also a config: its `options` are flags, written in YAML. A file in `lists` with only
`options` (and `devices`, `with`) is a config and nothing else. `run.py reading --with emulators` takes the flags and
devices of `emulators` without its tests; several can be given, a later one over an earlier one. A test can give
flags for itself too, under `flags:` (for now `stay`, `sideways` and `pause_after_stuck`, the flags that are read for each
test).

What counts when a flag is given in several places: the command line, which is what somebody typed and meant; then
the test, which is what is being invoked; then the configs. Each override is said. A flag on the command line that
the driver doesn't know stops everything, with the nearest one it knows (`--fixd: no such flag; did you mean
--fixed?`); one in a YAML file is said and left out, and the rest goes on, so a file written for a newer or an older
driver still runs. The flags are declared in `gather_flags.py`; when that file is changed during a run, it counts from
the next test on.

## Watching a run

```sh
python watch-out.py
```

in a window of its own shows the run as it goes, for people. Start it before, during or after a run; it goes on with
the next one. It reads the folder `out` beside it, wherever it is started from, or another one with `--out FOLDER`, and needs no
packages.

It works like `top` and its relatives: one screen with everything, and every key does something at once.

```text
╭─ komalilly-screen-driver · run of 10:33 ─────────────────────────── running · 3 min 46 s ─╮
│ tests 1/3 done on 2 devices · now moved-files, missing-folder                              │
│ [||||||||||||||||||||||||||                      47%]  ✓ 34 passed  ✗ 0 failed  ? 0 stuck  │
╰────────────────────────────────────────────────────────────────────────────────────────────╯
╭─ devices ──────────────────────────────────────────────────────────────────────────── ← → ─╮
│ DEVICE      TESTS  PROGRESS            ✓  ✗  ?  TIME  TEST            NOW                  │
│ all                                   34  0  0                                             │
│ phone       1/3    [||||||||      48%] 5  0  0     4  moved-files     open series: Gamma   │
│ android8    2/3    [||||||||||||||81%] 9  0  0    12  missing-folder  wait for: ~Can't fi… │
╰────────────────────────────────────────────────────────────────────────────────────────────╯
╭─ ¹tests ─────────────────────────────────────╮╭─ ³check ──────────────────────────── PASS ─╮
│ TEST            PHONE      ANDROID8          ││ ✓ the moved book kept its reading place    │
│ missing-file    ✓ passed   ✓ passed          ││ moved-files step 12 · phone, Android 16    │
│ moved-files     … running  ✓ passed          ││ o picture: moved-files-12-the-moved-...png │
╰──────────────────────────────────────────────╯╰────────────────────────────────────────────╯
╭─ ²checks ─────────────────────────── newest ─╮╭─ ⁴log · all ─────────────────────── [ ] ───╮
│ TIME      DEVICE     CHECK                   ││ phone    10:36:35 1. add local library: ...│
╰──────────────────────────────────────────────╯╰────────────────────────────────────────────╯
╭─ ⁵to do ───────────────────────────────────────────────────────────────────────── 1/2 done ─╮
│ [✗] android8: the moved book kept its reading place (moved-files 12) → correct the app or t… │
│ [✓] phone: could get on with the test (moved-files 3) → start the test server                │
╰────────────────────────────────────────────────────────────────────────────────────────────╯
1-5 Boxes  ←→ Device  ↑↓ Check  Tab Next box  G Newest  f Not passed  o Picture  p Hold  ? Help  q Quit
```

**What the run itself says** is in the checks list too, between the checks, as it happened: in red with `!` when the
driver had trouble (new driver code refused or failed, a device given up), in yellow with `!` what is worth knowing (a
device started again, a module that was left out, the run back on its old driver code), and in grey with `·` the news
(a fix came, tests added, a device joined, new driver code taken over). Choose one and the box beside it says all of it.
`f` leaves the news out and keeps the rest. While the run switches to new driver code the top says so, and while it is
on its old code because the new one was refused or failed the top is yellow, until new code takes over.

**The arrows** at the right end of a box's top and bottom line are on the boxes that scroll: `▲` and `▼`, solid, where
there is more above or below; `△` and `▽`, an outline, where that is the end.

The bar at the top shows how much of all tests passed (green), failed (red) and is stuck (orange); whatever there is of one
gets a bar at least. A device's bar is red while something that failed is open on it, orange while only stuck tests are, and green again once
they passed after a fix. `✗` and `?` count what is still open, `✓` every check that passed.
`100%` stands there only when nothing is left; `↻ 31` beside it is how many that passed are still to be done again.

Where the tests don't all fit, those that are over make room for the others: what runs now, waits, didn't pass or has to be
done again stays in view. In the to-do list, what a run before left open in a test that this run doesn't do is grey, below this
run's own, and isn't counted.

| Key | |
| --- | --- |
| `1` to `5` | show or hide a box: tests, checks, the chosen check, the log, the to-do list |
| `←` `→` or `h` `l` | one device, or all of them. Every box goes with it, also the to-do list. The log is that device's, or all of them run together as it happens, each line with its device's name |
| `↑` `↓` or `k` `j`, `PgUp` `PgDn` | choose a check: the box beside it says why, and has its picture |
| `Tab` | `↑` `↓` go through the tests, all of them, also where the box is too small; again: through the to-do list, with why and the picture in the box of the chosen check; again: back to the checks |
| `g`, `G` | the first check; the newest, which is followed from then on |
| `f` | only what didn't pass |
| `[` `]` | the log, up and down |
| `o` | open the chosen check's picture |
| `p` | hold the screen still; the run goes on |
| `?`, `q` | help; quit, the run goes on |

The viewer only reads, so it can be closed and started again at any time and shows the whole run again. When the run
has ended before its time, it says so.

`--plain` writes a line for each check instead, and `--plain --once` stops when the run is done.

## Writing a test

Every test file is checked before any device is touched, and nothing runs while there is a mistake in one: a step or
an option that doesn't exist, one that is missing or there twice, a `${NAME}` without a value, a wrong pattern, number or
colour, a file that isn't there. The same goes for `project.yaml` and lists. `python run.py all --check` does only that.

A test is a YAML file in the project's `tests`: a name, and steps that are done in order.

```yaml
name: A book's file is replaced while it is read
values:
  book: Alpha 01
steps:
  - run: parts/changed-files-library.yaml      # the steps of another file first
  - open series: Alpha
  - read: ${book}
  - turn to page: 5
  - push: comics/new/Alpha 01.cbz
    to: ${library}/Alpha/${book}.cbz
  - notice: ~was replaced
    within: 90
    check: says that the file was replaced
  - page is: 3 / 3
    check: goes on with the new file, on its last page
afterwards:
  - leave reader
```

- **A step** is one line: what to do, and with what. Anything more about it goes under it, in line with the first word.
  A step that needs nothing is a word by itself (`- home`), with a colon when something goes under it (`- page:`).
- **Naming something on the screen:** its whole label (`Add`), `~` and a part of it (`~was replaced`), or a pattern
  between slashes (`/^Alpha \d+$/`).
- **Values:** `${name}` is filled in from `values`, from what an earlier step kept, then from the environment.
  `${name:-something}` has something to use when there is none.
- **Quotes** are needed around anything with `[ ] { } # : ` in it, as always in YAML: `"/^(Got it|OK)$/"`.
- **`afterwards`** is done at the end even when the test failed: for putting things back.
- **Don't count on a clean start.** The app remembers the last run: a book opens where it was left, so `turn to page`
  rather than `turn pages`.
- **Check for what is there,** not for what isn't, where you can: "page 3 of 3 is shown" says more than "no error".
- **Wait for something,** not for a number of seconds: a pass is then as quick as the app is.
- **`one device at a time: true`** at the top is for a test that changes the server.
- **`each step by itself: true`** at the top is for a long test whose steps don't need each other, such as a walk past
  many pages. When it is cut off (new driver code, an emulator that hung, a device that was too slow) or did not pass and
  has a fix now, it goes on with the steps it still owes, and what passed in it stays. A step under which
  **`every time: true`** stands is done in any case, in its place: what brings the app to where the others need it, such as
  a sign-in or a choice of language. It begins at its first step all the same when the app is another one since, or
  crashed in it. Any other test always begins at its first step: what a device is like halfway through is anybody's guess.

Three things can go under any step:

| | |
| --- | --- |
| `check` | what is being checked, in words: the name of this check in the results |
| `save as` | keeps what the step found, for `${name}` further on |
| `optional: true` | a check that may fail |

Steps for any app; those marked ✓ are checks. A project adds its own.

| Step | With it | What it does |
| --- | --- | --- |
| `start point` | | where every test begins: the app opened anew, or with `--stay` found back to |
| `start app`, `leave app`, `end app` | | opens it; goes to the device's home screen; ends it, with all it had in memory |
| `home` | | the app's first page, from wherever it is, as `project.yaml` describes it |
| `open page: name` | | opens a page of [the map](#the-map) |
| `fresh start` | | clears the app's data and opens it |
| `tap: label` | `then: label`, `number: 2`, `below: label`, `within: 10` | taps it; `then` is what has to come; `number` which one, -1 the last; `below` the first one under that label, where every card has the same button |
| `hold: label` | `then: label`, `number: 2`, `within: 10` | keeps a finger on it, which in most lists chooses it; `then` is what has to come |
| `nowhere: label` ✓, `nowhere: [labels]` ✓ | `within: 10` | none of it on the whole page, scrolled from end to end; `do not see` and `wait until gone` only look at what is shown just now |
| `switch: label` | `to: true` | turns the switch or box beside that label on or off; nothing when it is that already |
| `fill: field label` | `value:`, `secret: true` | types into that field and reads it back; `secret` for passwords: the value is in no log |
| `back` | | the back button |
| `wait for: label` ✓ | `within: 15` | waits until it is there |
| `wait until gone: label` ✓ | `within: 30` | waits until it isn't |
| `see: [labels]` ✓, `do not see: [labels]` ✓ | | all there (scrolling to look); none there |
| `count: label` ✓ | `expected: 2` | how many there are |
| `picture: name` | | keeps a picture of the screen |
| `crash app` | | Android makes the app crash, as a fault in it would; this one isn't held against the app, any other is |
| `no fault shortly before` | | waits until the app's last crash is over two minutes old, or as many seconds as are given: for an app that treats two crashes close together as something else |
| `turn device: sideways` | | or `upright`, or `by itself` |
| `go:` | `until: label`, `when: [{see:, do: []}]` | does the steps of whichever screen is shown, until it is there |
| `push: file` | `to: path` | copies a file or folder from here to the device |
| `shell: command` | | runs it on the device |
| `mostly: "#aa1e1e"` ✓ | `within: 15` | at least a third of the middle of the screen has that colour: which page is shown, where there are no words |
| `output: command` ✓ | `expected:`, `within: 0` | what a command on the device prints |
| `pick folder: Folder/Inner` | | in Android's folder picker, from wherever it opened; `memory card/Folder` is on the card (below) |
| `notice: label` ✓, `no notice: label` ✓ | `within: 15` | a short message at the bottom of the screen, since the last `notice` step |
| `reach: 127.0.0.1:8080` | | makes this computer's address reachable from the device, under the same address |
| `web: address` | `method:`, `user:`, `password:`, `send:`, `pick: content.0.id`, `expected:`, `within: 0` | asks a server, from this computer; a check ✓ with `expected`, the value `pick` must have |
| `repeat: 4` | `do: []` | the same steps again |
| `run: file` | | the steps of another test file |
| `wait: seconds` | | only when there is nothing to wait for |

### What is around the app

It can be taken away and given back. However a test ends, all of it is put right after it.

| Step | With it | What it does |
| --- | --- | --- |
| `memory card: new` | `save as: card` | puts an empty memory card in, one that Android makes itself, and keeps its folder (`/storage/1A2B-3C4D`) |
| `memory card: out`, `in`, `lost` | | takes it out, as "Eject" does, and puts it back with all that is on it; `lost`: it is gone for good |
| `line: open` | `to: 127.0.0.1:8080` | the line to a server on this computer. `open` comes first in the test, before the app is started |
| `line: slow` | `to:`, `speed: 60` | so many KB a second: time to do something during a download |
| `line: cut`, `line: silent` | `to:` | nobody is there any more, and what was under way ends; or the server is there but doesn't answer |
| `wifi: off`, `on` | | only the other network is left, mobile data on an emulator. Android 8 and older allow it on an emulator only |

`memory card` needs `a memory card may be made` under `has`, `wifi` needs `its Wi-Fi may be turned off`; both are meant for
emulators. A device with a card of somebody's in it is refused, and so is Wi-Fi that `adb` itself comes over.
A real card that is pulled out without "Eject" can lose what was being written just then: that is not what `out` does.

```yaml
steps:
  - line: open
    to: 127.0.0.1:8080
  - start app
  - line: slow
    to: 127.0.0.1:8080
    speed: 60
  - tap: Download
  - line: cut
    to: 127.0.0.1:8080
  - wait for: ~Can't reach the server
    check: says that the server is gone
```

### Files from another app

| Step | With it | What it does |
| --- | --- | --- |
| `open with app: Folder/file` | `named: My app` | taps that file of the device's storage in Android's Files app, and chooses the app under test; `named` is what Android calls it there (`Komalilly` when not given) |
| `files app is shown` ✓ | `within: 8` | the app under test closed, and Android's Files app is there again |
| `back in files` ✓ | | one Back leads from the app under test to the Files app |
| `send to app: file` | `way: stream`, `type:`, `named:` | another app hands the app under test a file of the project. `way`: `whole` (it can be read anywhere), `stream` (only from beginning to end), `slow` (that, after 6 seconds), `unnamed` (it says no name), `gone` (it isn't there any more) or `refused` |

`send to app` needs `a helper app may be installed` under `has`. The helper app is built when a test first needs it, with a JDK
and the Android SDK, and is taken off the device after the test. When there are several builds of the app on an emulator,
`open with app` switches the others off for that moment; on a real device it stops there when Android offers several by the
same name, so as not to open the file in somebody's own.

### Short messages

`notice` finds the message in the app's log when `project.yaml` says how, so none is missed between two looks, and then
on the screen.

## Your own project

```sh
python run.py --new ../my-app/ui-tests      # or projects/my-app here
python run.py -p ../my-app/ui-tests --look  # what is on the screen, to fill it in from
python run.py -p ../my-app/ui-tests first
```

Only the app's ID has to be in `project.yaml`. Each of the rest takes work out of the tests:

```yaml
name: Notes
app: ${APP_ID:-com.example.notes}

settings:                          # what it needs from the environment, said when it is missing
  NOTES_PASSWORD: the test account's password

home: [My notes, New note]         # labels that are only all there on the first page: now every test finds home

screens:                           # screens the back button doesn't get away from, or where a fresh install begins
  - name: the welcome page
    see: Get started               # a label, or a list that all has to be there; or "field:" for a text field
    start: true
  - name: a tip
    see: "/^(Got it|OK)$/"
    anywhere: true                 # can come up over any screen
    do: [tap: "/^(Got it|OK)$/"]

steps:                             # your own steps, made of others
  log in:                          # - log in: anna
    with: {password: }             #   password: ...        empty: it has to be given; otherwise what it is when not
    do:
      - fill: Name
        value: ${value}            # what is after the colon
      - fill: Password
        value: ${password}
        secret: true
      - tap: Log in
        then: My notes

notices:                           # when the app logs its short messages: where, with the message in brackets
  tags: [NotesMessages]
  pattern: "Shown: (.*)"

advice:                            # for the to-do list: what to do about trouble, by what it says
  HTTP Error 401: correct NOTES_PASSWORD
```

Where that isn't enough, its steps go into [modules](#modules) in the project's folder `modules`, one file for each part of
the app. They are Python:

```python
"""Lists: their order."""
from driver.kit import rx, step

@step('sort by')                   # - sort by: Title
def sort_by(d, what):
    d.tap('^Sort$', expect=rx(what))
    d.tap(rx(what))
    return bool(d.until(rx(f'Sorted by {what}'), 5, '')), 'it is not sorted'    # (ok, why not): a check
```

What `d`, the device, can do is listed under [Modules](#modules).

A project can have an **`app.py`** too, for what several of its modules go by, and for screens that words can't describe:

```python
from driver import kit

class App(kit.App):
    DATE = r'^\d+ \w+ \d{4}$'       # a module has this as d.DATE
    def own_screens(self):
        return [*super().own_screens(), ('a full screen photo', lambda s: s.pkg == self.pkg and not s.labels(), self.back)]
```

## The map

`map.yaml` in the project says which pages the app has, how each is opened and what is on it. It is made from the app as it
runs, one page at a time. You, or a model, say what to open next, as only a reader knows which button had better be left alone:

```sh
python run.py --map Home --to "start point" -d phone
python run.py --map Settings --to "open page: Home" "tap: Settings" -d phone tablet
```

Each call scrolls through the page on every device given, writes its words down, and prints what can be tapped there and
what can be tapped but has no name, with a picture. Words that weren't there each time (the name of a book) are kept apart. A
test opens a page of the map with `open page: Settings`.

**What has no name in the app gets one in the map**, under `named`, by where it is; the app isn't changed for it. Tests use
that name like any other label. A screen reader still has none for it, so it stays listed.

```yaml
named:
  read badge: {at: top right, size: 48 x 48}    # in what holds it; "inside: a word" when that isn't enough
```

**`run.py --sanity`** compares, in a second and without a device, every label the tests look for with the words of the map. When
the app's source is at hand it takes those too, from the files under `texts` in `project.yaml`; `other words` there are
those that belong to somebody else, each with whose they are. With `-d` it opens each page of the map as well and
says what is gone or new there, what it may be called now, and which tests look for it.

`--sanity --update` takes over what is there now. The map takes what it sees for right, so read first what `--sanity` says:
a page that is broken at that moment would count as it should be. It is no test: it tells whether tests can find
their way, not whether the app does what it should.

## Modules

What the driver can't do yet can be plugged in, for every project or for one: a Python file in the folder `modules` here, or
in a project's `modules`. It brings steps of its own, and from then on tests can use them, also in a run that is going on:
put the module there, then the test, then start the test. `modules/around.py` is one (memory card, line and Wi-Fi), and an
example to go by.

```python
"""Battery: what a test can do with it."""
from driver.kit import Stuck, step

NEEDS = {'a battery that may be faked': 'Android may be told another charge there'}    # what a device must have for it

@step('battery', needs='a battery that may be faked')    # - battery: 5
def battery(d, percent):
    d.at_end['battery'] = lambda: d.sh('dumpsys battery reset')    # done after the test, however it ends
    d.sh(f'dumpsys battery set level {int(percent)}')
    if f'level: {percent}' not in d.sh('dumpsys battery'): raise Stuck('the charge did not change')

def before(d): d.sh('dumpsys battery reset')    # before each test; there is after(d) too. Both can be left out
```

A step gives back nothing, something for `save as`, or `(ok, why not)`, which makes it a check. `raise Stuck(why)` when it
can't do its work. `python run.py --brief` lists the modules there are, with their steps.

**Hooks** are functions the driver calls by themselves; a module has those it needs, and steps or not:

| Hook | When | A `Stuck` from it |
| --- | --- | --- |
| `before(d)`, `after(d)` | before and after every test, on its device | makes that test `STUCK` |
| `joins(d)` | when a device is ready for the run, and again each time it was started again: do what it does so that twice is as good as once | the device leaves the run, with why |
| `leaves(d)` | when the device leaves the run, however it ends; and before a new version of the module takes its place, or when it is taken away | is said, and the rest is put back all the same |
| `before_run(run)` | once, in the run's own program, before any device begins: `run.values`, `run.devices` (name: serial), `run.tests` (device: test names), `run.needs` (what any of its tests needs of a device), `run.project`, `run.out` | nothing is run, and that says why |

What `joins` gives back, a line of text, is what is worth knowing: it goes in the run's record, and `watch-out.py` has
it in its checks list. Anything else a hook does wrong leaves that module's hooks out from then on (its steps stay), and
says so. What a hook needs to put back after a run that was cut off it writes down in `d.out`, and the next run finds it.

What a run depends on that isn't the driver's (a server, an account, a file) is the project's business: it goes in a
module of the project's, never in the driver. `projects/komalilly/modules/server.py` is one: its `before_run` asks the
test server, when a test needs one, and with it down nothing is run.

**`ABOUT`** says what a module goes by; it can be left out, and is best written:

```python
ABOUT = {'kit': 1, 'uses': ['settings page'], 'hooks': ['joins', 'leaves']}
```

`kit` is the version of `driver.kit` it was written for (`kit.VERSION`): another one and the module is out of order,
and says so. `uses`: the steps of other modules it calls with `do()`. A new version whose `uses` aren't there yet waits,
and the version before stays in use, until a module that has them comes; so two modules changed together are taken
together, never one without the other. `hooks`: the hooks it has; when the file has others, it is out of order.

**What a module may use** is the same for all of them, and stays as it is when the driver changes inside:

| | |
| --- | --- |
| from `driver.kit` | `step` (names a step), `rx` (a label as tests write it, as a pattern), `Stuck`, `web` (asks a server), `do`, `free_port` (for a server on this computer that a device reaches), and `App` for an `app.py` |
| of the device, `d` | finding: `look()`, `still()` (once nothing moves), `until(what, seconds, its name)`, `reveal(label)` (scrolls to it), `main(screen)` (whether it is a main page), `where()` |
| | doing: `tap(label, expect=...)`, `fill(label, text)`, `back()`, `xy(x, y)`, `go(goal, ways)` (with `anywhere`, what can come at any time), `home()`, `reach(address)`, `pick_folder(...)`, `sh(command)` on the device, `adb(...)`, `pause(seconds)`, `stop(why)` |
| | knowing: `pkg`, `serial`, `out` (its folder of results), `test.file(name)`, `at_end` (what is put back after the test) |
| of another module | its steps, by their names: `do(d, 'settings page', 'Reading')`. What that step needs of a device, the step that calls it says too |

Nothing else of the driver, and no other module directly: such a module is out of order, and `--check` says which line it
is. So each module can be changed, taken away or be broken without the others.

**A module can be changed while a run goes on.** Save the file, and each device takes the new version between two of its
tests; nothing has to be told or started again. Which version is which is known by its content, so there is no number to
raise.

| When a new version is saved | |
| --- | --- |
| while a test uses the module | that test goes on with the version it began with, to its last step: a device has it in its memory, and swaps nothing while a test runs |
| that test doesn't pass | it is done again at once, with the new version: that it failed says nothing of that one. Once for each new version, and only tests that used the module. What passed isn't repeated |
| the new version is out of order, or is only half saved yet | the one before stays in use, and the run says so. A device whose process was started again meanwhile doesn't have that one any more: there the tests that use it are `STUCK` |
| the file is deleted | its steps are gone from the next test on; what its `joins` did is put back with its `leaves` |
| it has hooks | the old version's `leaves` comes first, then the new one's `joins`, between two tests |
| its `ABOUT` says it uses steps that aren't there yet | it waits, the version before stays in use, and the run says so once; it is taken as soon as they are there |
| a device has no test left | it is through, and looks no more: `--fixed TEST` brings it back |

The devices try a new version one after the other, behind a lock: the first does it, the others wait that second and go
by what came of it. For a moment one can be a version ahead of another, so each test's line in `out/points.jsonl` has the
versions it went by. A module's own variables begin anew with a new version; keep what has to last on `d`.
This is for modules only. A changed test, `project.yaml` or `app.py` counts from `--fixed` on.

**A module can only harm the tests that use it.** The others go on, on that device too:

| What is wrong | What comes of it |
| --- | --- |
| it can't be loaded: a slip of the pen, a package that isn't there, it never comes to an end, it ends the program | none of its steps count; a test that uses one is `STUCK`, with the module, the mistake and its line. It is tried in a program of its own first, for 20 s at most |
| it uses the inside of the driver, or another module directly | the same, with the line |
| it has a step the driver or another module has already | the same: what tests use already never changes its meaning |
| it can't say what a step needs of a device | tests with that step run on no device |
| a step goes wrong | the test is `STUCK`, and says why |
| a step hangs, or ends the program | the device's process is started again and does the test once more; the second time that test is `STUCK` and the device goes on with the next |
| one of its hooks goes wrong | that is said, in the device's log and the run's record, and none of its hooks is done any more; the tests go on |

The same holds for a project's `app.py`: what its modules miss of it says so, and the rest goes on. Its steps may take the
place of the driver's. And it holds for a test file that is in no
order: with `--check` its mistakes are listed, in a run it is `STUCK` and the others are done.
A module is a program that runs on this computer as you: only use one you have read.

## Results

A run prints little: the to-do list, and one last line. Everything else is in the folder `out`.

```text
[✗] android8: a page that isn't loaded yet says why (missing-file 9) → correct the app or the test
[✓] moto: could get on with the test (changed-while-away 2) → start the test server
DONE FAILED checks=43 failed=1 stuck=0 results=out/results.json
```

The list is kept by the tool itself (`out/todo.json`). What doesn't pass goes on it, with the devices and what to do in
a few words; it is ticked off once the check passes on all of those devices, in this run or a later one. What was ticked
off leaves the list with the next run. What the driver can advise is in `running/remedies.py`, one line each, and in the
project's `advice`.

`[✗]` (red) failed, `[ ]` in orange is stuck, `[✓]` (green) passed. With a recheck there is a box for each time a check
has to pass: `[✓][ ]` passed and will be checked again, `[✓][✓]` passed again too. The box that is next in line is blue in
the viewer, with its text.

`DONE` always has this form. The command ends with 0 for `PASSED`, 1 for `FAILED`, 2 for `STUCK`.

With `-v` each check is printed the moment it is made. When it didn't pass, why follows:

```text
10:25:12 PASS [android12, Android 12] replaced-file step 8: says that the file was replaced
10:26:17 FAIL [android8, Android 8.0.0] missing-file step 9: a page that isn't loaded yet says why
    why: missing: ["~couldn't be read"]; there: []
    picture: out/android8/missing-file-09-FAIL-a-page-that-isn-t-loaded-yet-says-why.png
```

There are three results:

| | |
| --- | --- |
| `PASS` | seen on the device. That something is *not* there only passes on a screen of the app with words on it. |
| `FAIL` | the app did wrong. It is looked at again before it's said. |
| `STUCK` | the test could not get on: a screen it doesn't know, a command that failed, no server. It says nothing about the app; the test, the driver or the device needs a look. Also when the device was so slow that a notice could come and go unseen. If the app crashed, it's a `FAIL`. |

In the folder `out`:

- **`points.jsonl`**: the checks as they come, one JSON object per line. Its first line has `"event": "started"` with
  the devices and tests, its last `"event": "done"` with the result; `begins` and `ends` are a test on a device (`goes_on` in it: the steps that were done before it was cut off). `watch-out.py` reads this. A check:
  ```json
  {"at": "10:25:12", "device": "android12", "serial": "emulator-5558", "android": "12", "screen": "1080 x 1920", "app": "1.0.0 2026-12-12 09:56:59", "test": "replaced-file", "step": 8, "check": "says that the file was replaced", "result": "PASS", "why": "", "picture": "out/android12/replaced-file-08-says-that-the-file-was-replaced.png"}
  ```
- **`PICTURE.png.txt`** beside the picture of a check that didn't pass: the steps, the screen's words and the app's log
  of that moment.
- **What is private is in none of them** (`driver/private.py`): not in the logs, the reasons, the names of pictures, or what
  the app itself logged. `***` stands for values named like a password, a key or a token, for what `fill` types with
  `secret: true`, for sign-in headers and cookies, for sign-in data inside an address, and for email addresses; `(serial)`
  for a real device's own number. Three exceptions: a picture shows what was on the screen; `points.jsonl` and
  `results.json` name each device by its serial number, which the run needs to find it again; and a value of three
  letters or fewer isn't hidden, nor a made-up password of plain words that stands in the test file itself. A secret that a step kept with `save as` isn't written down either, so a test that is to
  go on in the middle after its process ended begins again at its first step. Look through the folder before you give it away.
- **`history.jsonl`**: what came of each check in all runs, with the app and the state of the test it was made with.
  `--why` and `--wait` make a first guess at the cause from it: the app, the test or the tool changed since it last passed,
  only this device, comes and goes, or never passed yet. It only says where to look first. A step that took three times
  as long as it mostly does, and 20 seconds more at least, is told as `slow on …`; no test fails by it.
- **`todo.json`**: the to-do list, with why and the last picture of each.
- **`results.json`**: the whole run at its end (the tool itself goes on from it; a report to keep is better made with `--report-json`):
  ```json
  {
    "result": "FAILED", "checks": 43, "failed": 1, "stuck": 0, "to_do": [ ... ],
    "devices": [
      {
        "device": "android12", "serial": "emulator-5558", "android": "12", "screen": "1080 x 1920", "app": "1.0.0 ...",
        "finished": true, "why": "",
        "tests": [
          {
            "test": "A book's file is replaced while it is read", "name": "replaced-file", "file": ".../replaced-file.yaml", "values": {}, "sideways": false,
            "passed": true, "stopped": false, "step": 12, "seconds": 122, "kept": {},
            "checks": [ { "step": 8, "check": "says that the file was replaced", "result": "PASS", "why": "", "picture": "..." } ]
          }
        ]
      }
    ]
  }
  ```
  `finished` is false when a device didn't get to the end, and `why` says what went wrong; `stopped` is a test that
  was cut off by `--fast`; `step` is where `--from failed` goes on; `kept` is what `save as` kept.
- **A folder for each device** with the pictures and `log.txt`, every step with its time.
- **`reports`**: the reports that were asked for. The next run clears away the rest, these stay.

### Reports

`--report-html` and `--report-json` write `out/reports/DATE_TIME.html` and `.json` when the run is over; by themselves
(`python run.py --report-html`) they do so for the last run, or the one that is going on. A run that was cut off has a
report as well. Both say the same:

- what it came to, when, and how many tests (one for each device) and checks passed, failed, got stuck, didn't finish or were not run
- what didn't pass: why, and in the page also the picture, the steps, the screen's words and the app's log
- each test on each device, with its time and how many tries it took; only the last try counts
- the devices, with Android version, screen and version of the app, and those that weren't connected. No serial numbers
- what was wrong with the devices, and what the tool did about it

The page is a single file, with its pictures in it. They show the app as it was, with whatever is in it: look before
handing one on. In the JSON `format` is 1; it goes up when something in it is renamed or removed:

```json
{
  "format": 1, "app": "Komalilly", "result": "FAILED", "began": "2026-12-12T16:52:05", "ended": "2026-12-12T17:03:14", "seconds": 669,
  "tests": { "all": 20, "passed": 19, "failed": 1, "stuck": 0, "not_finished": 0, "not_run": 0 },
  "checks": { "all": 120, "passed": 119, "failed": 1, "stuck": 0 },
  "devices": [ { "name": "phone", "android": "16", "screen": "1080 x 2400", "app": "...", "connected": true, "finished": true, "why": "" } ],
  "results": [
    { "name": "missing-downloads", "title": "Downloaded books deleted with another app",
      "devices": { "phone": { "result": "passed", "tries": 1, "seconds": 225, "checks": [ { "step": 7, "check": "...", "result": "PASS", "why": "", "picture": "..." } ] } } }
  ],
  "trouble": [ { "at": "16:54:16", "device": "tablet", "what": "the device was too slow", "done": "started again" } ]
}
```

`result` is `PASSED`, `FAILED`, `STUCK`, `CUT OFF` or `RUNNING`.

## Changing the driver during a run

A run takes the driver's own code (`run.py`, `frame.py`, `driver/` and `parts/`) as it is when it starts, and keeps it: it runs from a
snapshot in `out/core/`, and the files can be changed meanwhile without any device getting half of it. To give the
run that is going on the code as it is now:

```sh
python run.py --core        # each device ends the test it is in; then the run goes on in the new code
python run.py --core now    # each device stops where it is, does what its test has under afterwards, and
                            # does that test again in the new code: from its first step, or from where it was when
                            # its steps stand by themselves ("each step by itself")
```

What passed is never done again; what a device was in the middle of is. Modules, `quirks.yaml` with `quirks/`, and
`gather_flags.py` are not part of the snapshot: they are taken between tests by themselves (see [Modules](#modules)).
Commands read `association.yaml` and `actions/` each time. A change to `frame.py` comes with the next run.
A changed one that can't be used is said, and the version before stays in use. The run's own packages, `running/`, are
taken by themselves too, and at once: no device has to stop for it. The run copies the whole folder, checks it, and goes
on with it between two of its decisions. One that can't be used, or that breaks in use, leaves the run with those it had,
and the run says so. And `watch-out.py` always runs as it is.

### On some devices first

`python run.py --core -d phone` gives the new code to the phone only, from its next test on;
with `--core now -d phone` it stops where it is, and the others don't notice:

- The others keep the code they have, and so does the run itself. What the phone does meanwhile is counted apart: it says
  something about the new code, not yet about the app. A run that ends with a device still on trial isn't `PASSED`; its
  last line says `on-trial=phone`.
- `python run.py --core` gives the code on trial to all devices. What the phone did in it stays done.
- `python run.py --core back` takes it back. The phone does the tests it did in it again, in the code of the others.
- With `--fallback-after 3` the phone goes back by itself once the new code was in trouble in three tests there. Trouble is
  the driver's own: an error in it, a device's process that hangs or ends, or `STUCK` in a test that passes on another
  device. A check that fails (`FAIL`) never counts: that is the app's or the test's. A phone that can't go on with the
  new code at all goes back at once.
- One change at a time: until each device has the code, or it was taken back, another `--core` is refused and says why.
  `--core back` always works, also without a trial: then the run goes back to the code it had before.

Code that can't run never reaches the run. Each snapshot is copied into a folder of its own, every part of it is
loaded in a program of its own, and only then does the folder get its name, in one step: a folder in `out/core/` is
always whole. Code that fails that is refused, with where and why, and the run goes on as it was.

**New code that fails anyway** (it loads, but breaks while it takes the run over, or later in it) ends, and the run
goes back to the code it had, which goes on from where the run is. Only when that fails too does the run stop; then
`--resume` goes on with it.

**What ran where** is in `out/manifest.json` while the run goes on: the driver code it ran in, from when and how it
came, what was refused or failed, and each device's module, part and quirk versions with each change. `--again` and `--resume` say what
is another version now than at the end of the run they go on from.

**Everything is written down** in `points.jsonl`, for `watch-out.py` and anything else that reads it:

| Line | Says |
| --- | --- |
| `core refused` | new code was tried and could not run (`why`); the run never had it |
| `core` | the run hands over: `from`, `to`, `kind` (`between tests` or `now`), `cut`: the test each device was stopped in |
| `carried on` | the code `core` has taken over, `from` which; `again`: what each device does again from its start; `left`: what each still has to do; `back`: true when it is the run's old code, because the new one failed |
| `core failed` | the new code `to` couldn't take over or broke later (`why`); `back_to` the code the run goes on in, or empty when the run stopped |

`started` and each `begins` carry the `core` they ran in.

A run is started by a small program that stays (the *launcher*: `run.py` in the driver's folder). It starts the run
from its snapshot, and from the next one when the run hands over. If the launcher is closed, the run cuts itself off
as any other run would, and `--resume` goes on.

**Every file is written whole or not at all** (`driver/disk.py`): a file is written beside its place and then swapped
in, in one step, keeping the last version as `NAME.bak` where it matters; a line is added in one write; and what more
than one program writes to is locked by the system, so that a lock a crashed program held is free again at once. A
reader never sees half a file, and takes the `.bak` if it finds one damaged.

## When something hangs or ends

The tool looks after its devices before and during a run (`driver/health.py`):

| What is wrong | What it does |
| --- | --- |
| a device doesn't answer | connects it again; an emulator that still doesn't answer is ended and started with the same command, also when its program crashed or its window was closed |
| that doesn't help | the device leaves the run, which `--wait` says; the others go on, and it comes back with the next `--fixed` |
| the app crashed | the test fails, with that. Android's window about it is closed, the app opened again, and the next test goes on. If it doesn't stay open, the device leaves the run: every test after it would fail, and say nothing new |
| Android itself hangs ("Process system isn't responding"), or a command has no answer | starts an emulator again, before anything else |
| an emulator is so slow that a look at the screen takes over four seconds | starts it again; this happens to emulators that run for many hours |
| either of these during a test | the same, and then the test once more: what came of it says nothing about the app |
| a notification's banner lies over the app | it gets 8 s to go by itself, and is then pushed up, as a person would; the log says so |
| the notification shade is down | it is closed at once, before the next look; the log says so |
| the device asks about an install (Play Protect: "Send app for a security check?") | the run says so at once, in its window and `watch-out.py`: somebody answers it on the device. The install waits for that, 200 s at most; nothing in the driver answers for you |
| a phone on Wi-Fi answers by another name, or port | adb names it anew each time Wi-Fi debugging starts again. After 10 s without an answer the driver looks for it (adb's list, and adb's search for phones on the network), connects to it, and goes on with it under its new name; the run's record says so. `devices.yaml` needs only one of its names |
| an emulator freezes: Android on it gives no answer three times in a row, asked every ten seconds | notices it after about a minute, starts the emulator again, and does the test it was in again |
| an emulator is slow to answer, worn out or jammed as a test ends | starts it again before the next test, so that none is spoiled |
| a device's process gives no sign for four minutes, or ends by itself | starts it again, with the test it was in and those after it; after four minutes without a sign an emulator is started again first. The second time in the same test that one is `STUCK` and the device goes on with the next; a device that doesn't even get to a test is given up, and the others go on |

What is on an emulator stays. A real device is only connected again, unless the run has `--autopilot`: then it is
restarted as well, if it is on a cable (over Wi-Fi it would not come back). One with a PIN needs somebody to type it
after that; it is given up, and the others go on.

**`--autopilot`** is for a run nobody watches: it restarts real devices too and never waits for anybody.

- **A run that is cut off** (its window closed, the computer restarted) stops its devices, which first do what their test
  has under `afterwards` if they still can. `python run.py --resume` goes on from there, on the same devices.
- **A step that never ends** is stopped after five minutes (or twice what it says with `within`): the test counts as
  stuck, and the device goes on with the next one.
- **What must never happen on a device** is written down once, see [Your devices](#your-devices). No command or list gets
  past it, and it is looked at again before each test.
- **A device left on its side** by such a run is turned back by the next one, and Wi-Fi it left off is turned on.
- **An emulator it started again** is nobody's child: it goes on when the run ends, and doesn't hold this folder.

## How it is put together

| | |
| --- | --- |
| `run.py` | starts it all: `gather_flags.py` gathers the flags (command line, configs, tests), `association.yaml` says what they do |
| `frame.py` | loads the parts in the version the run is to use (`out/versions.yaml`), and keeps every version given (`out/parts/`), so that going back is one line; starts the run and each device's process in the core it is to use, and keeps core swaps to one at a time. It is not in the core snapshot: a run copies it once as it starts (`out/frame/`) |
| `parts/` | the core elements (split out of `run.py` on 21 December 2026; see `FRAME-PLAN.md`): `device.py` is a device's process, getting the device ready; `tests.py` does one test's steps; `quirks.py` finds what a device needs besides; `association.py` follows `association.yaml`. Tests are read at the start: one that was changed during a run is done as it is now with `--fixed` |
| `running/` | the run's own packages, not in the core snapshot: `runner.py` runs the devices side by side and writes the results; `worker.py` is a device's process as the run sees it, and the order of its work; `told.py` is what commands tell a run that is going on; `handover.py` hands a run to new code (`--core`); `choosing.py` says what runs where; `trial.py` says what counts as trouble of code on trial; `remedies.py` keeps the to-do list; `history.py` knows how long each step mostly takes, and what came of each check before; `report.py` writes the reports |
| `quirks.yaml`, `quirks/` | what one kind of device needs besides the core: small packages, chosen by a device's traits (its Android version, its maker, whether it is an emulator, and its screen: `width`, `height`, `dp`). The driver reads them from the device; nothing has to be written down for it, and a trait it doesn't say fits no quirk. The core asks with `d.quirk('hook', ...)`; a device with no package for that hook gets the core's own way. One that is changed during a run counts from each device's next test on; what can't be used leaves the version before. Each device's log says its traits and quirks at its start; `run.py --explain -d NAME` says them without a run |
| `association.yaml` | what a command line does: which action packages each combination of flags calls, in order, and which combinations are refused. The only place where flags and actions meet. `run.py ... --explain` shows what a command line calls, with the version of each, and where each flag is from (the command line, a list, a test), without doing it. A name under `packages` stands for a list; when one of it fails the rest is not done, unless it is written `{do: [a, b], when one fails: go on}` |
| `actions/` | the action packages, one file each, with `do(a)`; what one hands to those after it on `a` it names in `GIVES`, and what it needs from one before it in `NEEDS`, which is checked before anything is done: `fixed`, `add`, `remove`, `pause`, `swap` (`--core`), `brief`, `setup`, `sanity`, `build`, `reports`, `new-run` and the rest |
| `watch-out.py` | shows a run to people, from what `run.py` writes. It only reads: it writes nothing anywhere |
| `driver/core.py` | the snapshot a run runs from, and handing a run over to new code (`--core`) |
| `driver/home.py` | where the driver's folder is, also for a run that runs from a snapshot |
| `driver/disk.py` | every file written whole or not at all, lines added in one write, locks |
| `driver/droid.py` | the device. `Screen` is what is shown now, read with `uiautomator2`, which puts a small helper on the device (in `/data/local/tmp`) and answers in a fraction of a second; without it the device's own `uiautomator` is used, several times slower. `Dev` finds something by its words, scrolls it into view, keeps clear of the keyboard, acts, and checks. `go` recognises which screen is shown, does that screen's step, and repeats until the goal is there |
| `driver/app.py` | an app as `project.yaml` describes it |
| `driver/steps.py` | the steps |
| `driver/kit.py` | what modules may use: the one door between them and the driver |
| `driver/modules.py` | plugs in what lies in `modules`, and keeps what is wrong with it from the rest |
| `modules/whole_page.py` | the step for a page longer than the screen |
| `modules/hold.py` | the step for keeping a finger on something |
| `modules/around.py` | the steps for a memory card, the line to a server and Wi-Fi |
| `modules/crash.py` | the step that makes the app crash, to see how it gets over it |
| `modules/guards.py` | no steps, only hooks: the screen stays on during a run (its owner's setting is put back after it, also after a run that was cut off), and a device with too little room, a battery about to go off or a clock that is wrong is stopped or said |
| `modules/open_with.py` | the steps for files opened from another app: Android's Files app, or `sender/` |
| `sender/` | a small app that sends a file to the app under test in the ways other apps do: as a stream, slowly, without a name, or not at all. `make.py` builds it when a test first needs it (a JDK and the Android SDK), and it is taken off the device after the test |
| `driver/ear.py` | follows the device's log during a test |
| `driver/project.py`, `lists.py`, `valid.py` | read the project, the lists and the tests, and find what is wrong with them |
| `driver/atlas.py`, `labels.py`, `sanity.py` | the map; the words the tests look for; `--map` and `--sanity` |
| `driver/health.py`, `cases.py` | look after the devices; tell all about what didn't pass |
| `driver/inventory.py` | reads `devices.yaml`: which devices there are, and which tests may run there |
| `projects/` | one folder for each app |

When the driver meets a screen it doesn't know, or a step changes nothing three times, it stops with a picture. It
doesn't tap on and hope. Recognise screens by words or kinds of elements, never by position.

## Self-tests

The driver's own tests, in `selftest`, need no device:

```
python selftest/run_all.py                                # all of them side by side, under a minute
python -m unittest discover selftest                     # the same one after the other, about three minutes
SELFTEST_QUICK=1 python -m unittest discover selftest    # without whole runs, about half a minute
```

The quick ones before every commit to the driver, all of them before a merge. `test_pretend` runs whole runs on
pretend devices (`selftest/pretend`): a copy of the driver that sees three made-up devices, in a folder of its own, so
it can never reach a real one. `INVENTORY.md` lists everything the driver does and which self-test covers it;
`test_inventory` fails when a flag, an event, an instruction or a function of `run.py` isn't written down there.

## Limits

- A test names things by the words on the screen, so the app has to be in the language the test was written in, and
  the device in English.
- Android only, 7 or newer.
- Something shown for less than about a second can be missed; `notice` has the app's log for that.
