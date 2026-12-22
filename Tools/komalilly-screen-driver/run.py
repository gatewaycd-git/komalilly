# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Runs tests on Android devices, all at the same time: python run.py tests/*.yaml -d all. See README.md."""
import argparse
import os
import sys

from driver.home import HOME
from parts import association

HERE = HOME    # the driver's own folder, also when this runs from a snapshot of its code (driver/core.py)



def parser():
    """The command line's flags. What each does is in association.yaml."""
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
    p.add_argument('--explain', action='store_true', help='say which action packages this command line calls, in order (association.yaml), and do nothing')
    return p


def main():
    p = parser()
    a = p.parse_args()
    sys.stdout.reconfigure(encoding='utf8')
    a.given = {}
    for pair in a.set:
        name, is_, value = pair.partition('=')
        if not is_: raise SystemExit(f'--set takes NAME=value, not {pair}')
        a.given[name] = value
    a.last = {}
    a.reports = [kind for kind, wanted in (('html', a.report_html), ('json', a.report_json)) if wanted]
    association.run(a, p)    # what the command line does: association.yaml

if __name__ == '__main__': main()
