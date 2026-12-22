# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""run.py --report-html and --report-json."""
from pathlib import Path

from driver import cases, project


def write_reports(a):
    """Those asked for, of the last run in the folder. What goes wrong here doesn't change what the run came to."""
    if not a.reports: return
    from running import report    # here: the run's packages may be others by now than when it began (frame.py)
    points = cases.points(a.out)
    if not points: raise SystemExit('there is no run to report on')
    folder = points[0].get('options', {}).get('project')
    try: name = project.Project(folder).said.get('name') or Path(folder).name
    except (Exception, SystemExit): name = 'The app'    # moved or changed since
    try:
        for path in report.write(a.out, name, a.reports): print(f'report: {path}', flush=True)
    except OSError as e: print(f'the report could not be written: {e}', flush=True)


def do(a):
    """Reports by themselves: of the last run."""
    write_reports(a)
