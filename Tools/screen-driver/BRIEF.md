A debug box for the GUI of Android apps, for a model or a person who has never seen it. Tests are YAML files; run.py does
them on many devices at once; everything it finds is in the folder out. The README has the rest, when you need it.

THE ROUND OF WORK
1. python run.py TESTS -d all --autopilot      start it in the background; it needs nobody
2. python run.py --wait                        also in the background. It ends when something needs you, and says all
                                               about it: what was done, the screen, the app's log, the picture
3. decide: is the app wrong, or the test?      look at the picture before you decide
4. correct it, then say so:
     python run.py --fixed TEST                the test was corrected
     python run.py --fixed TEST --install      the app was: build it first, or give --build for that too
   each device goes back to that test after the one it is in. The run isn't stopped for it
   more to test meanwhile? python run.py --add TEST, at the end of what each device has; with --next right away
5. --wait again, until "the run is over: PASSED"

RULES
- FAIL: the app did wrong. STUCK: the test could not get on, and that says nothing about the app.
- Never loosen a check to make it pass. Change a test only when the picture shows that the app is right.
- Don't read logs or results of what passed; --wait and --why have what is needed.
- Don't stop a run to start it again: it goes on with everything else while you work.
- Frozen, slow and lost devices are seen to by the tool. A device that was given up is for a person.

A NEW TEST
- python run.py --look -d DEVICE prints what is on the screen, in the words a test can use.
- Put the file in the project's tests, then: python run.py NAME --check, and run it on one device before all.
- Find things by their words. Wait for something, not for seconds. Say with "check" what should be true.
- A step that many tests need goes into the project (project.yaml, or app.py when it takes code).
