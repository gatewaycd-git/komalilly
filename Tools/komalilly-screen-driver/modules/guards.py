# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Guards: what gets in a run's way on any device, whatever the app, looked at by themselves. No steps, only hooks.

- The screen stays on while the device is in a run: a screen that goes off halfway through a test makes it fail for
  nothing. What it was before is written down in the device's folder first, and put back when the device leaves the
  run; a run that was cut off before that leaves it there, and the next run puts it back.
- Room: under 200 MB free nothing can be trusted (copies, downloads, the app's own database), so the device is not used;
  under 1 GB that is said.
- Charge, on real devices: under 10 % and not charging the device is not used, it would go off during a test; under
  20 % that is said.
- Clock: two minutes or more away from this computer's and secure connections fail, which is said.

Rather than set anything back to what it thinks is right, this only says so, or stops: the settings on a device are its
owner's."""
import json
import os
import re
import time
from pathlib import Path

from driver.kit import Stuck

ABOUT = {'kit': 1, 'uses': [], 'hooks': ['before', 'joins', 'leaves']}

KEPT = 'guards.json'    # in the device's folder of results: what the screen settings were before
AWAKE = 30 * 60 * 1000    # how long the screen stays on without a touch, in ms
TOO_LITTLE_ROOM, LITTLE_ROOM = 200, 1024    # MB
TOO_LITTLE_CHARGE, LITTLE_CHARGE = 10, 20    # %
CLOCK_OFF = 120    # s


def joins(d):
    """The device is ready. Gives what is worth knowing, or ''; a Stuck when the device can't be used."""
    keep_awake(d)
    return '; '.join(x for x in (room(d), charge(d), clock(d)) if x)


def before(d):
    """Before each test, the two that change during a run. Stuck: this test can't be done on it."""
    room(d)
    charge(d)


def leaves(d):
    """What the screen was like before the run, back again."""
    kept = Path(d.out, KEPT)
    was = read(kept)
    if not was: return
    put(d, 'system screen_off_timeout', was.get('timeout'))
    put(d, 'global stay_on_while_plugged_in', was.get('stay_on'))
    kept.unlink(missing_ok=True)


def keep_awake(d):
    kept = Path(d.out, KEPT)
    if not read(kept):    # what a run that was cut off wrote down is what it was before that run: it stays
        was = {'timeout': d.sh('settings get system screen_off_timeout').strip(),
               'stay_on': d.sh('settings get global stay_on_while_plugged_in').strip()}
        write(kept, was)
    now = d.sh('settings get system screen_off_timeout').strip()
    if not now.isdigit() or int(now) < AWAKE: d.sh(f'settings put system screen_off_timeout {AWAKE}')    # never shorter than it is
    d.sh('settings put global stay_on_while_plugged_in 7')    # on a charger, a cable or wireless


def put(d, setting, value):
    if value in (None, '', 'null'): d.sh(f'settings delete {setting}')    # it wasn't set: Android's own default again
    elif re.fullmatch(r'-?\d+', value): d.sh(f'settings put {setting} {value}')


def room(d):
    """How much room there is on /data; a Stuck when too little."""
    said = d.sh('df /data').strip().splitlines()
    numbers = re.findall(r'\s(\d+)\s', said[-1] + ' ') if said else []
    if len(numbers) < 3: return ''    # a df that answers otherwise: nothing to go by, nothing to say
    free = int(numbers[2]) // 1024    # its third number is what is available, in 1 KB blocks
    if free < TOO_LITTLE_ROOM: raise Stuck(f'the device has {free} MB free: make room on it (old apps, files, an emulator wiped) and start it again')
    return f'it has only {free} MB free' if free < LITTLE_ROOM else ''


def charge(d):
    """On a real device: its charge; a Stuck when it would go off."""
    if d.quirk('battery_is_made_up'): return ''    # quirks/battery-is-made-up.py
    said = d.sh('dumpsys battery')
    level = re.search(r'\blevel: (\d+)', said)
    if not level: return ''
    level, charging = int(level.group(1)), bool(re.search(r'(AC|USB|Wireless|Dock) powered: true', said))
    if level < TOO_LITTLE_CHARGE and not charging: raise Stuck(f'its battery is at {level} % and not charging: plug it in')
    return f'its battery is at {level} %' + ('' if charging else ', not charging') if level < LITTLE_CHARGE else ''


def clock(d):
    said = d.sh('date +%s').strip()
    if not said.isdigit(): return ''
    off = int(said) - time.time()
    if abs(off) < CLOCK_OFF: return ''
    return f"its clock is {abs(off) / 60:.0f} min {'ahead' if off > 0 else 'behind'}: secure connections to servers on the internet fail"


def read(path):
    try:
        found = json.loads(path.read_text(encoding='utf8'))
        return found if isinstance(found, dict) else {}
    except (OSError, ValueError): return {}


def write(path, value):
    """All of it or nothing: a run cut off while it is written must not leave half the settings to put back."""
    path.parent.mkdir(parents=True, exist_ok=True)
    part = path.with_name(f'.{path.name}.{os.getpid()}.part')
    with open(part, 'w', encoding='utf8') as f:
        json.dump(value, f)
        f.flush()
        os.fsync(f.fileno())
    os.replace(part, path)
