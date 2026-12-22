# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""--carry-on (the launcher gives it, never a person): the run that is going on, in this core from here on."""
from actions.reports import write_reports
from driver import core
from running.handover import carry_on


def do(a):
    code = carry_on(a)
    if code != core.HANDOVER: write_reports(a)
    raise SystemExit(code)
