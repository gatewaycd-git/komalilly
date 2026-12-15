# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The app is made to crash, to see what it shows then."""
import re
from pathlib import Path
import time

from driver.kit import Stuck, step


@step('crash app')
def crash_app(d, _=True):
    """Android makes the app crash, as a fault in it would. This one was asked for, so it isn't held against the app;
    any other after it is."""
    d.meant_to_run = False
    with d.crash_wanted():
        pid = d.sh(f'pidof {d.pkg}').strip()
        d.sh(f'am crash {d.pkg}')
        came = False
        for _ in range(20):
            came = bool(d.crashes())
            if came: break
            time.sleep(0.5)
        # what else the log has to say of it, until it says nothing new for 1 s (longer and a notice after the restart is gone before it is looked for). A slow device writes it later than it is
        # first found, and the log listened to as it comes hears it later still: heard after it was forgotten, it
        # would count as a crash of its own (Android 10)
        said, quiet_since, end = len(d.crashes()), time.time(), time.time() + 15
        while came and time.time() < end and (time.time() - quiet_since < 1 or (d.ear and not d.ear.crashed)):
            time.sleep(0.5)
            now = len(d.crashes())
            if now != said: said, quiet_since = now, time.time()
        print(f'    · crashed: process {pid or "?"}; the log said so {said} times', flush=True)
    if not came: d.stop('the app could not be made to crash')
    d.meant_to_run = True
    # kept in a file: the device's object is made anew after a stuck test or a restart, and this module is reloaded
    try: (Path(d.out) / 'last-crash').write_text(str(time.time()), encoding='utf8')
    except OSError as e: print(f'    · when the app crashed is not kept: {e}', flush=True)


def last_crash_age(d):
    """Seconds since the app last crashed, by the device's own log (which a busy device pushes out after a while) and
    by what this run made it do; None when neither knows of one."""
    ages = []
    try: ages.append(time.time() - float((Path(d.out) / 'last-crash').read_text(encoding='utf8')))
    except (OSError, ValueError): pass    # none yet, or unreadable: the device's log may know
    try:
        now = float(d.sh('date +%s').strip())
        said = d.adb('logcat', '-d', '-b', 'crash', '-v', 'epoch')
        times = [float(m) for m in re.findall(rf'^\s*(\d+\.\d+).*(?:Process: {re.escape(d.pkg)}|>>> {re.escape(d.pkg)} <<<)', said, re.M)]
        if times: ages.append(now - max(times))
    except (Stuck, ValueError): pass
    return min(ages) if ages else None


@step('no fault shortly before')
def no_fault_shortly_before(d, seconds=125):
    """Waits until the app's last crash is so many seconds ago: the app counts one shortly before another as failing
    again at once, and then starts on Home (Recovery.SHORTLY, 2 minutes). A test that crashes it on purpose just
    before would change what this one sees."""
    # written without a value, the step is given None, True or ''; float(True) would be one second
    seconds = 125.0 if seconds is None or isinstance(seconds, bool) or str(seconds).strip() == '' else float(seconds)
    age = last_crash_age(d)
    if age is not None and age < seconds:
        print(f'    · the app crashed {int(age)} s ago: waiting {int(seconds - age)} s', flush=True)
        d.pause(seconds - age)
