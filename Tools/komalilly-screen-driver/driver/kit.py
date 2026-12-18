# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""What a module and a project's app.py may use of the driver: this, and of the device that each step is given what the README lists. It stays as it
is; everything else in driver/ may change at any time, so a module that uses that is out of order. See README.md, "Modules"."""
from . import modules, steps
from .app import App
from .droid import Stuck
from .steps import rx, step, web

__all__ = ['App', 'Stuck', 'VERSION', 'do', 'rx', 'step', 'web']
VERSION = modules.KIT    # what a module says it was written for: ABOUT = {'kit': 1, ...}


def do(d, name, value=None, **options):
    """Another step, by the name that tests use: how a module uses what is in another one. What that step needs of a
    device, the step that calls it has to say too."""
    found = modules.find(name)
    if not found: raise Stuck(modules.why_not(name) or f'no step is called "{name}"')
    return found(d, value, **options)
