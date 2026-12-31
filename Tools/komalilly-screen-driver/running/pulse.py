# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Feels an emulator's pulse while its tests run. One that freezes was only noticed when its process had been quiet for
four minutes; here after about one. It is started again then, and the test it was in is done again."""
import threading

from driver import health
from driver.droid import ASK_ANDROID, hangs

EVERY = 10    # seconds between two looks
MISSES = 3    # so many looks in a row without an answer, and it is frozen
SECS = 10    # for one answer; one that is well takes a tenth of a second, also with six devices at work


class Pulse:
    def __init__(self, serial, wanted):
        """wanted: whether its answer matters now; not when its tests are over."""
        self.serial, self.wanted = serial, wanted
        self.seen, self.missed, self.frozen = False, 0, False
        self.ended = threading.Event()

    def begin(self):
        """Its process was started, maybe with a restart of the emulator before anything else."""
        self.seen, self.missed, self.frozen = False, 0, False
        return self

    def watch(self):
        threading.Thread(target=self.go_on, daemon=True).start()
        return self

    def go_on(self):
        while not self.ended.wait(EVERY):
            try:
                if self.wanted(): self.look()
            except Exception as e: print(f'(the pulse of {self.serial} could not be felt: {type(e).__name__}: {e}; the next look comes)', flush=True)

    def look(self):
        said = health.ask(self.serial, 'shell', ASK_ANDROID, secs=SECS)
        if said is not None and not said.strip():    # adb doesn't have it: it is starting, or gone, which its process notices itself
            self.seen, self.missed = False, 0
        elif not hangs(said): self.seen, self.missed = True, 0
        elif self.seen:    # not one that never answered: that is still starting
            self.missed += 1
            # when adb on this computer hangs, all of them are without an answer, and none is to blame
            if self.missed >= MISSES and f'{self.serial}\tdevice' in health.adb_says('devices'): self.frozen = True
