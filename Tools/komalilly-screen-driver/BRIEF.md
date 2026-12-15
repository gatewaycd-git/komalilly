A debug box for the GUI of Android apps, for a model or a person who has never seen it. Tests are YAML files; run.py does
them on many devices at once; everything it finds is in the folder out. The README has the rest, when you need it.

FIRST TIME HERE, OR A NEW DEVICE
  python run.py --setup                        writes the connected devices down in devices.yaml and says what is missing, and
                                               which tests each device can't do and why. A device gets "has: [test server]" or
                                               "has: [an app that may be cleared]" only when the person whose it is said so: ask

THE ROUND OF WORK
1. python run.py TESTS -d all --autopilot      start it in the background; it drives itself, but is watched (RULES)
2. python run.py --wait                        also in the background. It ends when something needs you, and says all
                                               about it: what was done, the screen, the app's log, the picture
3. decide: is the app wrong, or the test?      look at the picture before you decide
4. correct it, then say so:
     python run.py --fixed TEST                the test was corrected
     python run.py --fixed TEST --install      the app was: build it first, or give --build for that too
   each device goes back to that test after the one it is in. The run isn't stopped for it
   more to test meanwhile? Just start it: python run.py TESTS -d DEVICES joins the run that is going on; with --next it
   comes before what each device still has. --remove TESTS -d DEVICES takes out what they haven't begun
5. --wait again, until "the run is over: PASSED"

RULES
- A run is watched from start to end, never left to itself: each FAIL or STUCK is looked into the moment it comes, and
  corrected while the run goes on (--fixed). Tests, steps and modules can be changed during a run; the devices take the
  new ones from their next test. Waiting for the end to look wastes the hours the run takes.
- FAIL: the app did wrong. STUCK: the test could not get on, and that says nothing about the app.
- Never loosen a check to make it pass. Change a test only when the picture shows that the app is right.
- Don't read logs or results of what passed; --wait and --why have what is needed.
- Don't stop a run to start it again: it goes on with everything else while you work. For a break: --pause (each device ends
  the test it is in), and --resume goes on with the rest, also when the run was ended meanwhile.
- Frozen, slow and lost devices are seen to by the tool. A device that was given up is for a person.

A REPORT, when somebody wants one
  python run.py --report-html --report-json     of the last run, or given with the start of one; see README, "Reports"

AFTER A CHANGE TO THE APP
  python run.py --sanity -d DEVICE               which words the tests look for are gone from the app; README, "The map"

A NEW TEST
- python run.py --look -d DEVICE prints what is on the screen, in the words a test can use.
- Put the file in the project's tests, then: python run.py NAME --check, and run it on one device before all.
- A memory card, the line to the server and Wi-Fi can be taken away and given back: README, "What is around the app".
- Find things by their words. Wait for something, not for seconds. Say with "check" what should be true.
- What it needs of a device (a test server, an app that may be cleared) is found in its steps; needs: [...] at the top adds
  to it. "run.py --setup" shows which devices can do it.
- No step does what is needed? Plug one in: a Python file in modules/ (README, "Modules"; modules/around.py is an example).
  If it goes wrong only the tests that use it are stuck. Changed during a run it counts from each device's next test on,
  and what had failed with the version before is done again by itself.
- A step that many tests need goes into the project: project.yaml, or a module in its folder modules when it takes code.
  A module imports driver.kit only, and uses other steps with do(d, 'name of the step', ...). See README.md, "Modules".
