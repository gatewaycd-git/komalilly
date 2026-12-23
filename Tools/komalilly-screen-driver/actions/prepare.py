# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""What every command but --pause, --resume and --core-check needs first: the settings of devices.yaml, and the
values of --recheck and --install in order."""
import os

from driver import cases, inventory, project
from driver.home import HOME

MOST_RECHECKS = 6


def do(a):
    inventory.Devices(its_folder(a)).to_environment()
    if a.recheck is not None and not 0 <= a.recheck <= MOST_RECHECKS: raise SystemExit(f"--recheck takes how many times, {MOST_RECHECKS} at most; for more, start it again")
    a.install = a.install or a.build
    if a.install and not os.environ.get("SCREEN_DRIVER_INSTALL"): raise SystemExit("--install needs a command with {serial} in it: \"install\" in devices.yaml")


def its_folder(a):
    """The project this is about, before anything is done: the last run's for what goes on with that one. None when it
    isn't clear, which is said where it matters."""
    points = cases.points(a.out) if a.fixed is not None or a.add or a.remove or a.again else None
    if points and not a.project: return points[0].get("options", {}).get("project")
    try: return project.find(a.project or os.environ.get("SCREEN_DRIVER_PROJECT"), HOME)
    except SystemExit: return None
