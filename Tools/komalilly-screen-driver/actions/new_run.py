# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""A new run: from a snapshot of the driver's code, which stays the same for the run however the files are changed."""
import frame
from actions.reports import write_reports
from driver import core
from driver.home import CORE
from running.choosing import plan
from running.runner import run

NEEDS = ('project',)    # from find-project (parts/association.py)

def do(a):
    if not CORE and not (a.check or a.look): raise SystemExit(frame.launch(a))
    planned = plan(a)
    if not planned: return
    code = run(*planned)
    if code == core.HANDOVER: raise SystemExit(code)    # it goes on in another core: the launcher starts that one
    write_reports(a)
    raise SystemExit(code)
