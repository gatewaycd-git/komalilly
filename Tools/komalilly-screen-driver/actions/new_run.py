# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""A new run: from a snapshot of the driver's code, which stays the same for the run however the files are changed."""
from actions.reports import write_reports
from driver import core
from driver.home import CORE
from parts.choosing import plan
from parts.handover import from_snapshot
from parts.runner import run


def do(a):
    if not CORE and not (a.check or a.look): raise SystemExit(from_snapshot(a))
    planned = plan(a)
    if not planned: return
    code = run(*planned)
    if code == core.HANDOVER: raise SystemExit(code)    # it goes on in another core: the launcher starts that one
    write_reports(a)
    raise SystemExit(code)
