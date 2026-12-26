Uses an Android app the way a person would, on many phones, tablets and emulators at once, and says what it did wrong,
with pictures and logs. Tests are YAML files; run.py does them. What a run finds is in the folder out. This page says
what to reach for when; the README has the rest.

A RUN IS STEERED WHILE IT GOES ON

It is not a batch job that you start and wait for. While it goes on you can add tests, change their order, take some
out, put another app on the devices, correct a test, change the driver itself, and look into each failure as it comes.
Each device ends the test it is in, then does as it was told, and nothing is lost by it. So:

- Never say "the run has to finish first", and never stop a run to start it again. Look in the table below.
- Never watch it with a loop of your own (sleep, grep). That is what --wait is for.
- Never leave a failure for the end of the run. Runs take hours; a fix can be tested in the one that is going on.

I WANT TO...  (each after "python run.py"; a list's name can stand wherever a test's does)

    BEFORE AND AFTER A RUN
    test something, on every device or some     TESTS -d all            TESTS -d phone tablet
    do only what didn't pass the last time      --again
    go on with a run that was cut off           --resume

    WHILE IT GOES ON
    know when something happens                 --wait
    know all about what didn't pass             --why                   --why TEST
    say that I corrected a test                 --fixed TEST            without a name: all that failed; -d DEVICE: only there
    say that I corrected the app                --fixed TEST --install  --fixed TEST --build builds it first
    test another app, though nothing failed     --add TESTS --next --install     also tests that had passed
    run more tests                              --add TESTS             at the end of each device's line
    ... as the next ones, or as the third       --add TESTS --next      --add TESTS --place 3
    ... on a device that isn't in the run yet   --add TESTS -d DEVICE
    move a test that still waits                --add TEST --next       --add TEST --place 3
    take tests out                              --remove TESTS          --remove TESTS -d DEVICE
    end it early, with no test cut off          --remove all
    have the devices to myself for a while      --pause, then --resume  each also with -d DEVICE
    give it the driver's code as it is now      --core                  in the middle of the tests: --core now
    ... on one device first                     --core -d DEVICE        then --core for all, or --core back

    AT ANY TIME
    check tests without a device                TESTS --check
    know what a command would do                COMMAND --explain       it does nothing
    see the screen in the words of a test       --look -d DEVICE        a device that is free or paused
    know which words of the tests are gone      --sanity                after a change to the app; needs no device
    hand on a report of the last run            --report-html           for programs: --report-json
    show the run to a person                    python watch-out.py     in a window of its own

THE ROUND OF WORK

1. Start the run in the background, without a time limit: it ends with the program that started it.
2. python run.py --wait, also in the background. It ends as soon as there is news, and tells all of it.
3. A failure? Look at its picture, then decide: is the app wrong, or the test? Correct it, and say --fixed.
4. --wait again, until it says "the run is over". Go by those words: it also ends each time a test passed.

WHAT TRIPS PEOPLE

- --wait tells how each test ended on each device, all about each failure, which devices were restarted or left, and
  the end. Its exit code is 1 when something it told was wrong, else 0. Nothing is lost between two calls, or when your
  shell ends one. Use one at a time: what one has told, another doesn't tell again.
- --fixed without a name is for what failed or got stuck, on every device where it did; -d narrows it to some. A test
  you name is done again where it failed; if it failed nowhere, once more wherever it is over, also when it passed.
- --install and --build use the commands under "install" and "build" in devices.yaml. A run has one app: the other
  devices get it too, and what passed with the old one is checked again at the end. --recheck-failed leaves that out.
- When what you change counts: modules/, quirks/ and running/ by themselves, soon after you save them. A test,
  project.yaml and app.py with your next --fixed, or --add TEST --next for a test that still waits. driver/, parts/ and
  run.py with --core. frame.py with the next run.
- --core refuses code that can't run, and a second change while one is on its way. The run then goes on as it was.
- --autopilot is for a run that nobody looks at: it restarts real devices too, and ends without the tests of a device
  that waits for a person. A list can have it in its options.
- A run keeps the environment it was started in. Passwords go there, never into a file.
- There is one run in a folder. A second one beside it needs --out FOLDER, on each of its commands, and other devices.

LEAVE THE DEVICES TO THE DRIVER

It starts a frozen, slow or crashed emulator again and does the test once more, finds a phone on Wi-Fi that goes by
another name now, opens the app again after a crash, and starts its own process again when that hangs. Don't restart
anything by hand while it is at it. What is left for you, or for a person:

- A device that got stuck in two tests in a row for the same reason waits. Put it right, then --fixed, and
  --resume -d DEVICE.
- One that left the run comes back with --fixed, once it is well.
- One that asks about an install has to be answered on its screen, within 200 s. --wait tells of it.

RULES

- FAIL: the app did wrong. STUCK: the test could not get on, and that says nothing about the app.
- Never loosen a check to make it pass. Change a test only when the picture shows that the app is right.
- Don't read logs or results of what passed; --wait and --why have what is needed.
- "has: [test server]" or "has: [an app that may be cleared]" is written down for a device in devices.yaml only when the
  person whose it is said so. Ask.

A NEW DEVICE, OR A NEW TEST

- python run.py --setup writes the connected devices down in devices.yaml, and says what is missing, and which tests
  each can't do and why.
- A new test goes into the project's tests. --check it, and run it on one device before all.
- Find things by their words. Wait for something, not for seconds. Say with "check" what should be true.
- A test can do more than tap: clear the app's data, make it crash, turn the device, change files under the app, take
  away a memory card or Wi-Fi, slow down or cut the line to a server on this computer. All steps are listed below.
- No step does what is needed? Plug one in: a Python file in modules/, also during a run. README, "Modules".
- Many tests need the same steps? Make them one step of the project. README, "Your own project".
