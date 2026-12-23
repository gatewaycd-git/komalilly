# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Which project a command is about, once the commands that need none are past."""
import os

from driver import project
from driver.home import HOME

GIVES = ('project',)    # a.project: the folder of the project

def do(a):
    started_with = a.project or os.environ.get("SCREEN_DRIVER_PROJECT")
    a.project = None if a.again and not started_with else project.find(started_with, HOME).resolve()
