# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Runs tests on Android devices, all at the same time: python run.py tests/*.yaml -d all. See README.md."""
import argparse
import os
import sys

from driver import cases, core, inventory, project
from actions.add import add
from actions.brief import brief
from actions.build import make_app
from actions.fixed import fixed
from actions.pause import pause
from actions.remove import remove
from actions.reports import write_reports
from actions.sanity import check_sanity
from actions.setup import setup
from actions.swap import swap_core
from driver.home import CORE, HOME
from parts.choosing import plan
from parts.handover import carry_on, from_snapshot
from parts.runner import run

HERE = HOME    # the driver's own folder, also when this runs from a snapshot of its code (driver/core.py)


MOST_RECHECKS = 6


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('tests', nargs='*', help='tests and lists of tests, by name or as files; or all')
    p.add_argument('-p', '--project', help='the folder with project.yaml, when there are several')
    p.add_argument('-s', '--set', metavar='NAME=value', nargs='+', action='extend', default=[], help='values for the tests, over those they have')
    p.add_argument('--setup', action='store_true', help='write the connected devices down in devices.yaml, and say what is there to test with and what is missing')
    p.add_argument('--new', metavar='FOLDER', help='make a new project to start from')
    p.add_argument('--look', action='store_true', help='print what is on the screen now, as a test can name it')
    p.add_argument('-d', '--device', nargs='+', action='extend', help='all, or devices by name or serial (SERIAL=NAME names one)')
    p.add_argument('-x', '--exclude-devices', dest='exclude', nargs='+', action='extend', metavar='DEVICE',
                   help='leave these alone, by name, group or serial, whatever -d or a list says; without -d: all the others')
    p.add_argument('--fast', action='store_true', help='stop on all devices at the first check that does not pass')
    p.add_argument('-v', '--verbose', action='store_true', help='print every check as it comes, not only the to-do list and the result')
    p.add_argument('--again', action='store_true', help='only what did not pass the last time, where it did not')
    p.add_argument('--fixed', nargs='*', metavar='TEST', help='tell the run that is going on that these tests (or all that failed) have a fix: '
                   'each device does them again after the test it is in')
    p.add_argument('--add', nargs='+', metavar='TEST', help='give the run that is going on more tests or lists, as starting them does, too. -d: only these devices, also such as are not in it yet')
    p.add_argument('--remove', nargs='+', metavar='TEST', help='take tests or lists out of the run that is going on, where they have not begun yet. -d: only on these devices')
    p.add_argument('--pause', action='store_true', help='let each device end the test it is in, then wait. -d: only these devices')
    p.add_argument('--resume', action='store_true', help='go on after --pause with what is left, or with a run that was cut off. -d: only these devices')
    p.add_argument('--next', action='store_true', help='tests that join a run: before those that are still to come, not after them')
    p.add_argument('--wait', action='store_true', help='say nothing until something new did not pass or the run is over; then tell all about it')
    p.add_argument('--brief', action='store_true', help='start here: how to work with this on one page, with the tests, steps and devices there are')
    p.add_argument('--why', nargs='*', metavar='TEST', help='all about what did not pass: what was done, the screen, the log')
    p.add_argument('--install', action='store_true', help='first put the newest version of the app on each device, with the command under "install" in devices.yaml')
    p.add_argument('--recheck', nargs='?', type=int, const=1, metavar='TIMES', help='what passes after a fix has to pass once more at the end, or so many '
                   'times; with --install also all that passed with the app before (that always has to once)')
    p.add_argument('--recheck-failed', action='store_true', help='after a fix with --install, check again only what had failed, not all that had passed: '
                   'sooner done, but it does not say whether the new app broke something else. For the whole run, or with --fixed')
    p.add_argument('--build', action='store_true', help='first build the app, with the command under "build" in devices.yaml, then --install')
    p.add_argument('--report-html', action='store_true', help='write a report for people when the run is over: one page, in the folder reports. '
                   'Without tests: of the last run')
    p.add_argument('--report-json', action='store_true', help='the same report for programs; both can be given')
    p.add_argument('--from', dest='first', default='1', help='start each test at this step, or "failed": where it failed')
    p.add_argument('--stay', action='store_true', default=os.environ.get('SCREEN_DRIVER_STAY') == '1',
                   help="don't restart the app for each test: look where it is, and go to the start from there")
    p.add_argument('--sideways', action='store_true', help='with the devices turned on their side')
    p.add_argument('--autopilot', action='store_true', help='nobody is there: also restart real devices that are frozen, and go on with a run that was cut off')
    p.add_argument('--no-restart', dest='restart', action='store_false', help='never restart a frozen or slow device')
    p.add_argument('--check', action='store_true', help='only check the test files, without a device')
    p.add_argument('--sanity', action='store_true', help='can the driver find its way around the app, and where can\'t it? The words the tests look for are compared '
                   'with the app\'s own, without a device; with -d the pages of the map are opened and compared with it, too')
    p.add_argument('--update', action='store_true', help='with --sanity: what is there now becomes the map. The map takes what it sees for right, so read what --sanity says first: a page that is broken now would count as it should be')
    p.add_argument('--map', metavar='PAGE', help='open a page, write what is on it into the project\'s map.yaml, and say what can be tapped there')
    p.add_argument('--to', nargs='+', metavar='STEP', help='with --map: the steps that open the page, such as --to "open page: Home" "tap: Settings"; not needed for one that is in the map')
    p.add_argument('--core', nargs='?', const='', metavar='now', help='the run that is going on takes the driver\'s code as it is now: each device ends the test it is in first. '
                   '"--core now": they stop where they are, and do that test again from its start. Code that can not run is refused')
    p.add_argument('--core-check', action='store_true', help=argparse.SUPPRESS)    # see core.trial()
    p.add_argument('--carry-on', action='store_true', help=argparse.SUPPRESS)    # see carry_on(): given by the launcher only
    p.add_argument('--carry-back', action='store_true', help=argparse.SUPPRESS)    # with it: the new core failed, the old one goes on
    p.add_argument('--app', help='the app ID to test')
    p.add_argument('--out', default=str(HERE / 'out'), help='the folder for results and pictures, instead of out')
    a = p.parse_args()
    sys.stdout.reconfigure(encoding='utf8')
    if a.core_check: core.check(); return
    a.given = {}
    for pair in a.set:
        name, is_, value = pair.partition('=')
        if not is_: raise SystemExit(f'--set takes NAME=value, not {pair}')
        a.given[name] = value
    a.last = {}
    if a.carry_on:    # before all else: what the command line says beside it was done when the run began
        a.reports = [kind for kind, wanted in (('html', a.report_html), ('json', a.report_json)) if wanted]
        code = carry_on(a)
        if code != core.HANDOVER: write_reports(a)
        raise SystemExit(code)
    if a.pause and a.resume: raise SystemExit('--pause or --resume, not both')
    if (a.pause or a.resume) and (a.tests or a.again or a.fixed is not None or a.add or a.remove or a.exclude):
        raise SystemExit('--pause and --resume are given by themselves, or with -d for some of the devices')
    if a.pause or a.resume:
        told = cases.points(a.out)
        if cases.running(a.out, told): pause(a, a.pause); return
        # nothing to do is no mistake: it is said, and that is all
        if a.pause: print('no run is going on, so there is nothing to pause'); return
        if not told: print('nothing is paused: there was no run yet'); return
        if told[-1].get('event') == 'done': print('nothing is paused: the last run is over; --again does what did not pass'); return
        a.again = True    # the run is gone: what it wrote down is enough to go on from
    inventory.Devices(its_folder(a)).to_environment()
    if a.recheck is not None and not 0 <= a.recheck <= MOST_RECHECKS: raise SystemExit(f'--recheck takes how many times, {MOST_RECHECKS} at most; for more, start it again')
    a.install = a.install or a.build
    if a.install and not os.environ.get('SCREEN_DRIVER_INSTALL'): raise SystemExit('--install needs a command with {serial} in it: "install" in devices.yaml')
    if a.build and not os.environ.get('SCREEN_DRIVER_BUILT'): make_app()
    if a.core is not None: swap_core(a); return
    if a.exclude and (a.fixed is not None or a.wait or a.why is not None or a.new or a.brief or a.setup):
        raise SystemExit('--exclude-devices goes with the start of a run, --look, --add or --remove')
    a.reports = [kind for kind, wanted in (('html', a.report_html), ('json', a.report_json)) if wanted]
    if a.reports and (a.fixed is not None or a.add or a.remove or a.wait or a.why is not None or a.new or a.brief or a.setup or a.look or a.check):
        raise SystemExit('--report-html and --report-json go with the start of a run, or by themselves for the last one')
    if a.reports and not a.tests and not a.again: write_reports(a); return
    if a.fixed is not None: fixed(a); return
    if a.remove: remove(a); return
    if a.add:
        if not cases.running(a.out, cases.points(a.out)): raise SystemExit('no run is going on: start one with these tests')
        if not add(a, a.add): raise SystemExit('the run ended just then: start one with these tests')
        return
    if a.wait: raise SystemExit(cases.wait(a.out))
    if a.why is not None: print(cases.why(a.out, a.why)); return
    if a.new: project.make(a.new); return
    started_with = a.project or os.environ.get('SCREEN_DRIVER_PROJECT')
    a.project = None if a.again and not started_with else project.find(started_with, HERE).resolve()
    if a.brief: brief(a); return
    if a.setup: setup(a); return
    if a.update and not (a.sanity and (a.device or a.exclude)): raise SystemExit('--update goes with --sanity and -d: the map is made from what is on a device')
    if a.sanity or a.map: check_sanity(a); return
    if not (a.check or a.look) and cases.running(a.out, cases.points(a.out)):    # one run in a folder: what comes meanwhile joins it
        if a.again: raise SystemExit('a run is going on: --fixed does again what failed in it, --add gives it more')
        if a.tests and add(a, a.tests):
            if a.reports: print('a report of the whole run, when it is over: run.py ' + ' '.join(f'--report-{kind}' for kind in a.reports))
            return
    # a new run: from a snapshot of the driver's code, which stays the same for the run however the files are changed
    if not CORE and not (a.check or a.look): raise SystemExit(from_snapshot(a))
    planned = plan(a)
    if not planned: return
    code = run(*planned)
    if code == core.HANDOVER: raise SystemExit(code)    # it goes on in another core: the launcher starts that one
    write_reports(a)
    raise SystemExit(code)


def its_folder(a):
    """The project this is about, before anything is done: the last run's for what goes on with that one. None when it
    isn't clear, which is said where it matters."""
    points = cases.points(a.out) if a.fixed is not None or a.add or a.remove or a.again else None
    if points and not a.project: return points[0].get('options', {}).get('project')
    try: return project.find(a.project or os.environ.get('SCREEN_DRIVER_PROJECT'), HERE)
    except SystemExit: return None


if __name__ == '__main__': main()
