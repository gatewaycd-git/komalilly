# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""run.py --sanity and --map."""
import yaml

from driver import cases, project, sanity
from running.choosing import chosen, excluded

NEEDS = ('project',)    # from find-project (parts/association.py)

def check_sanity(a):
    its = project.Project(a.project)
    to = None
    if a.map:
        to = [load_step(x) for x in a.to or []] or its.map.pages.get(a.map, {}).get('to')
        if not to: raise SystemExit(f'"{a.map}" is not in the map yet: say how it is opened, such as --to "start point" "tap: Settings"')
        its.map.pages.setdefault(a.map, {})['to'] = to
    wrong = [*its.mistakes(), *sanity.mistakes(its)]
    if wrong: raise SystemExit('nothing was looked at:\n' + '\n'.join(wrong))
    devices = chosen(a.device, its.folder, excluded(a.exclude, its.folder)) if a.device or a.exclude or a.map else {}
    if devices and cases.running(a.out, cases.points(a.out)): raise SystemExit('a run is going on, and this would open pages in the middle of its tests: wait for its end' + ('' if a.map else ', or leave out -d'))
    app = a.app or its.app_id()
    if a.map: raise SystemExit(sanity.add_page(its, a.map, to, devices, a.out, app))
    if devices and not its.map.pages: raise SystemExit('there is no map yet: begin with run.py --map "First page" --to "start point"')
    raise SystemExit(sanity.run(its, devices, a.out, app, a.update))


def load_step(written):
    """A step as it is written in a test, from the command line."""
    try: step = yaml.safe_load(written)
    except yaml.YAMLError as e: raise SystemExit(f'--to: {written} is no step: {" ".join(str(e).split())}')
    if not isinstance(step, (str, dict)) or not step: raise SystemExit(f'--to: {written} is no step')
    return step


def do(a): check_sanity(a)
