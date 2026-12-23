# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Runs tests on Android devices, all at the same time: python run.py tests/*.yaml -d all. See README.md."""
import os
import sys
from pathlib import Path

# the frame (frame.py) is not in the core: a run uses the copy it made as it started, anything else the driver's own.
# Last, so that nothing else is taken from there. Nothing of the driver is loaded up here: a device's process reads
# this file too, before it knows which core it runs in (frame.py device_process)
sys.path.append(os.environ.get('SCREEN_DRIVER_FRAME') or os.environ.get('SCREEN_DRIVER_HOME') or str(Path(__file__).resolve().parent))


def ended_from_outside(kind, e, trace):
    """In a device's process, which reads this file first: when the run was ended from outside just as this process was
    starting, it can't take over what the run hands it, and Python would say so with pages of its own code (21 Dec)."""
    from driver.cases import lives
    if issubclass(kind, (OSError, EOFError)) and lives(os.getppid()) is False:
        print("the run was ended from outside while a device's process was starting: --resume goes on with it", file=sys.stderr, flush=True)
    else: sys.__excepthook__(kind, e, trace)


if __name__ == '__mp_main__': sys.excepthook = ended_from_outside


def main():
    from driver.home import outside
    from parts import association
    a, p = outside('gather_flags').gather()    # the flags: gather_flags.py, in the driver's folder, not in the core
    sys.stdout.reconfigure(encoding='utf8')
    association.run(a, p)    # what they do: association.yaml


if __name__ == '__main__': main()
