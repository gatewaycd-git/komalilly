# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""What a module and a project's app.py may use of the driver: this, and of the device that each step is given what the README lists. It stays as it
is; everything else in driver/ may change at any time, so a module that uses that is out of order. See README.md, "Modules"."""
import random
import socket

from . import modules, steps
from .app import App
from .droid import Stuck
from .steps import rx, step, web

__all__ = ['App', 'Stuck', 'VERSION', 'do', 'free_port', 'rx', 'step', 'web']
VERSION = modules.KIT    # what a module says it was written for: ABOUT = {'kit': 1, ...}


def free_port():
    """A port of this computer for a server that a device reaches under the same number (d.reach). Not just any that is
    free here: from 32768 on Android gives them to its own connections and holds each for a minute after, so the device
    now and then refused the line (30 Dec)."""
    for port in random.sample(range(20000, 32000), 200):
        with socket.socket() as trial:
            try: trial.bind(('127.0.0.1', port))
            except OSError: continue
            return port
    raise Stuck('this computer has no free port between 20000 and 32000')


def do(d, name, value=None, **options):
    """Another step, by the name that tests use: how a module uses what is in another one. What that step needs of a
    device, the step that calls it has to say too."""
    found = modules.find(name)
    if not found: raise Stuck(modules.why_not(name) or f'no step is called "{name}"')
    return found(d, value, **options)
