# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""gather-flags (FRAME-PLAN.md, section 3a), in the driver's own folder and not in the core (owner, 21 Dec: the flags
are what is handed into the core, so they are gathered outside it). The core loads it with driver.home.outside():
the same whichever core runs, and refused if it speaks another version of "flags" than the core. which flags there are, and what they come to for a run. They can be
given on the command line, written in a config (a list's "options", or a file named with --with), and for one test
in the test itself ("flags"). The command line wins, because it is what somebody typed and meant; then the test,
which is what is being invoked; then the configs, a later one over an earlier one. Each override is said.

A flag on the command line that the driver doesn't know, or a value it can't read, stops everything, with the nearest
flag it knows. One in a YAML file is said and left out, and everything else goes on: a file written for a newer or
an older driver still runs."""
import argparse
import difflib
import os
import re

from driver.home import HOME

SPEAKS = {'flags': 1}    # frame.py: gather(), parser(), apply(), of_test() as the core calls them
DOC = 'Runs tests on Android devices, all at the same time: python run.py tests/*.yaml -d all. See README.md.'
# the flags a config may give, with the kind of value each takes
IN_CONFIG = {'autopilot': bool, 'fast': bool, 'stay': bool, 'sideways': bool, 'restart': bool, 'app': str, 'verbose': bool,
             'recheck': int, 'recheck_failed': bool, 'pause_after_stuck': int}
IN_TEST = {'stay': bool, 'sideways': bool, 'pause_after_stuck': int}    # and those a test may give for itself: only what is read for each test


class Parser(argparse.ArgumentParser):
    def error(self, message):
        """As argparse says it, with the nearest flag the driver knows for one it doesn't."""
        unknown = re.search(r'unrecognized arguments: (.*)', message)
        if unknown:
            known = [o for action in self._actions for o in action.option_strings]
            for given in unknown[1].split():
                near = difflib.get_close_matches(given.split('=')[0], known, 1, .6) if given.startswith('-') else []
                if near: message += f'\n{given}: no such flag; did you mean {near[0]}?'
        super().error(message)


def times(said):
    """A number of times, 0 or more."""
    if not said.isdigit(): raise argparse.ArgumentTypeError(f'{said} is not a number, 0 or more')
    return int(said)


def parser():
    """The command line's flags. What each does is in association.yaml."""
    p = Parser(description=DOC)
    p.add_argument('tests', nargs='*', help='tests and lists of tests, by name or as files; or all')
    p.add_argument('-p', '--project', help='the folder with project.yaml, when there are several')
    p.add_argument('-s', '--set', metavar='NAME=value', nargs='+', action='extend', default=[], help='values for the tests, over those they have')
    p.add_argument('--setup', action='store_true', help='write the connected devices down in devices.yaml, and say what is there to test with and what is missing')
    p.add_argument('--new', metavar='FOLDER', help='make a new project to start from')
    p.add_argument('--look', action='store_true', help='print what is on the screen now, as a test can name it')
    p.add_argument('-d', '--device', '--on', nargs='+', action='extend', help='all, or devices by name or serial (SERIAL=NAME names one)')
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
    p.add_argument('--place', type=int, metavar='N', help='tests that join a run: at this place in the line of each device, not at its end. 1 is next, 2 comes after one other. One that waits already moves there')
    p.add_argument('--wait', action='store_true', help='say nothing until there is news: a test ended, passed or not, a device was started again or left, or the run is over; then tell all about it. Exit code 1 when something of it was wrong')
    p.add_argument('--brief', action='store_true', help='start here: how to work with this on one page, with the tests, steps and devices there are')
    p.add_argument('--why', nargs='*', metavar='TEST', help='all about what did not pass: what was done, the screen, the log')
    p.add_argument('--install', action='store_true', help='first put the newest version of the app on each device, with the command under "install" in devices.yaml. '
                   'In a run that is going on, with --add or --fixed: each device after the test it is in')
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
    p.add_argument('--autopilot', action='store_true', help='nobody is there: also restart real devices that are frozen, and do not wait for a person when a device keeps getting stuck')
    p.add_argument('--no-restart', dest='restart', action='store_false', help='never restart a frozen or slow device')
    p.add_argument('--check', action='store_true', help='only check the test files, without a device')
    p.add_argument('--sanity', action='store_true', help='can the driver find its way around the app, and where can\'t it? The words the tests look for are compared '
                   'with the app\'s own, without a device; with -d the pages of the map are opened and compared with it, too')
    p.add_argument('--update', action='store_true', help='with --sanity: what is there now becomes the map. The map takes what it sees for right, so read what --sanity says first: a page that is broken now would count as it should be')
    p.add_argument('--map', metavar='PAGE', help='open a page, write what is on it into the project\'s map.yaml, and say what can be tapped there')
    p.add_argument('--to', nargs='+', metavar='STEP', help='with --map: the steps that open the page, such as --to "open page: Home" "tap: Settings"; not needed for one that is in the map')
    p.add_argument('--core', nargs='?', const='', metavar='now|back|ID', help='the run that is going on takes the driver\'s code as it is now: each device ends the test it is in first. '
                   '"--core now": they stop where they are, and do that test again, or go on in it when its steps stand by themselves. Code that can not run is refused. With -d (or --on) DEVICE: only those try it, from their next test on (with now: at once), and count apart; '
                   '--core again gives it to all, "--core back" takes it back. One swap at a time')
    p.add_argument('--fallback-after', type=int, metavar='N', help='with --core -d: a device goes back to the others\' core by itself once the new one was in trouble in N tests there '
                   '(the driver\'s own trouble; a check that fails never counts), and does those tests again')
    p.add_argument('--pause-after-stuck', type=times, default=2, metavar='N', help='a device that got stuck in N tests in a row for the same reason (2 without this flag) waits, as with --pause: '
                   'its own state is probably wrong. 0: never. With --autopilot, where nobody could put it right, it stops there and the run ends without it')
    p.add_argument('--core-check', action='store_true', help=argparse.SUPPRESS)    # see core.trial()
    p.add_argument('--carry-on', action='store_true', help=argparse.SUPPRESS)    # see carry_on(): given by the launcher only
    p.add_argument('--carry-back', action='store_true', help=argparse.SUPPRESS)    # with it: the new core failed, the old one goes on
    p.add_argument('--with', dest='configs', nargs='+', action='extend', metavar='CONFIG', help='take the flags and devices of these configs (lists, or files with only options), '
                   'in order: a later one over an earlier one, the command line over them all. Their tests are not run: give a list\'s name as a test for that')
    p.add_argument('--app', help='the app ID to test')
    p.add_argument('--out', default=str(HOME / 'out'), help='the folder for results and pictures, instead of out')
    p.add_argument('--explain', action='store_true', help='say which action packages this command line calls, in order and with their versions (association.yaml), and where each flag is from, and do nothing')
    return p


def gather(argv=None):
    """The command line, as the actions read it: a.given (--set), a.reports, and a.cli, the flags that were given on
    it, which count over any YAML file."""
    p = parser()
    a = p.parse_args(argv)
    blank = vars(p.parse_args([]))
    a.cli = sorted(k for k, v in vars(a).items() if v != blank.get(k))
    a.given = {}
    for pair in a.set:
        name, is_, value = pair.partition('=')
        if not is_: raise SystemExit(f'--set takes NAME=value, not {pair}')
        a.given[name] = value
    a.last = {}
    a.reports = [kind for kind, wanted in (('html', a.report_html), ('json', a.report_json)) if wanted]
    return a, p


def fits(value, kind): return isinstance(value, kind) and not (kind is int and isinstance(value, bool))


def flag(name): return '--' + name.replace('_', '-')


def apply(a, sources):
    """Takes the flags of configs onto a: sources, [(where, {flag: value})], the weakest first. What the command line
    gave stays. What it comes to, in words: overrides, and flags left out."""
    said, taken = [], {}
    for where, given in sources:
        for name, value in given.items():
            name = str(name).replace('-', '_')
            if name not in IN_CONFIG: said.append(f'{where} gives {flag(name)}, which this driver does not take from a config: left out'); continue
            if not fits(value, IN_CONFIG[name]): said.append(f'{where}: {flag(name)}: {value!r} is not a {IN_CONFIG[name].__name__}: left out'); continue
            if name in taken and taken[name][0] != value: said.append(f'{where} gives {flag(name)} {value!r}, over {taken[name][1]}: {taken[name][0]!r}')
            taken[name] = value, where
    for name, (value, where) in taken.items():
        if name in getattr(a, 'cli', ()):
            if getattr(a, name) != value: said.append(f'the command line\'s {flag(name)} counts, not {where}: {value!r}')
            continue
        setattr(a, name, value)
    return said


def explain(a, sources, tests):
    """For --explain: each flag that was given, what it comes to, and where that is from. sources as in apply(); tests:
    [(name, file)], for the flags they give for themselves. a stays as it is."""
    from driver.valid import load
    a, cli = argparse.Namespace(**vars(a)), getattr(a, 'cli', ())
    said = apply(a, sources)
    lines = [f'{flag(name)} {getattr(a, name)!r}: the command line' for name in cli if name not in ('explain', 'tests')]
    where = {str(name).replace('-', '_'): (value, of) for of, given in sources for name, value in given.items()}
    where = {name: of for name, (value, of) in where.items() if name in IN_CONFIG and name not in cli and fits(value, IN_CONFIG[name])}
    lines += [f'{flag(name)} {getattr(a, name)!r}: {of}' for name, of in where.items()]
    for name, file in tests:
        try: own, left_out = of_test(load(file), cli)
        except Exception as e: lines.append(f'{name}: it can not be read: {type(e).__name__}'); continue
        lines += [f'{flag(k)} {v!r}: the test {name}, for itself' for k, v in own.items()] + [f'{name}: {x}' for x in left_out]
    if getattr(a, 'again', False): lines.append("--again: what else the last run was given counts too, where nothing above says otherwise")
    return lines + said


def of_test(test, cli):
    """The flags a test gives for itself ({flag: value}), without those the command line gave; and what was left out."""
    own, said, given = {}, [], (test or {}).get('flags') or {}
    if not isinstance(given, dict): return own, ['the test\'s flags are written as "stay: true": left out']
    for name, value in given.items():
        name = str(name).replace('-', '_')
        if name not in IN_TEST: said.append(f'the test gives {flag(name)}, which this driver does not take from a test: left out'); continue
        if not fits(value, IN_TEST[name]): said.append(f'the test: {flag(name)}: {value!r} is not a {IN_TEST[name].__name__}: left out'); continue
        if name in cli: said.append(f'the command line\'s {flag(name)} counts, not the test\'s {value!r}'); continue
        own[name] = value
    return own, said
