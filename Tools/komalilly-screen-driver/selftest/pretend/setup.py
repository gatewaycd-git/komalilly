# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""A copy of the driver that sees three pretend devices, for selftest/test_pretend.py: fast, slow and hang (and one
written down that is never there, gone), with the made-up project beside it. Only the copy is changed, never the driver's own files. Each change must fit the code as it
is: one that doesn't stops everything, so the copy can never go on to the real devices (work/sdt.sh once did)."""
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
HOME = HERE.parent.parent
DEVICES = ('fast', 'slow', 'hang')

# (file, what is there, what it becomes): times made short, and the devices made up
CHANGES = [
    ('running/worker.py', 'QUIET = 240    #', 'QUIET = 6    #'),
    ('parts/tests.py', 'STEP = 300    #', 'STEP = 18    #'),    # the slow device's longest step takes 12 s
    ('driver/health.py', 'def connected():\n', f'def connected():\n    return {list(DEVICES)!r}\n'),
    ('driver/health.py', 'def answers(serial):\n', 'def answers(serial):\n    return True\n'),
]
MODULES_ASK = '  # --- asked for by modules'    # in quirks.yaml: what follows is left out of the copy


class DoesNotFit(Exception):
    """A change no longer fits the driver's code: the pretend copy is not made."""


def copy():
    """The folder of a pretend copy, made anew."""
    root = Path(tempfile.mkdtemp(prefix='pretend-'))
    from driver import core
    for name in (*core.FILES, *core.OUTSIDE_FILES): shutil.copy(HOME / name, root / name)
    shutil.copy(HOME / 'BRIEF.md', root / 'BRIEF.md')
    # not modules/: a pretend device must never meet them
    for folder in (*core.FOLDERS, *(f for f in core.OUTSIDE_FOLDERS if f != 'modules')): shutil.copytree(HOME / folder, root / folder, ignore=shutil.ignore_patterns('__pycache__'))
    for name, there, becomes in CHANGES:
        path = root / name
        text = path.read_text(encoding='utf8')
        if text.count(there) != 1: raise DoesNotFit(f'{name}: "{there.strip()}" is there {text.count(there)} times, not once')
        path.write_text(text.replace(there, becomes), encoding='utf8')
    # the copy has no modules/: the quirks only modules ask for would do nothing, and its core would be refused
    chosen = (root / 'quirks.yaml').read_text(encoding='utf8')
    if chosen.count(MODULES_ASK) != 1: raise DoesNotFit(f'quirks.yaml: "{MODULES_ASK}" is not there once')
    (root / 'quirks.yaml').write_text(chosen.partition(MODULES_ASK)[0], encoding='utf8')
    shutil.copytree(HERE, root / 'projects' / 'pretend', ignore=shutil.ignore_patterns('__pycache__', 'setup.py'))
    # gone: written down here, never connected
    (root / 'devices.yaml').write_text('devices:\n' + ''.join(f'  {d}: {{serial: {d}}}\n' for d in (*DEVICES, 'gone')), encoding='utf8')
    return root


def environment(root):
    """No setting of this computer's reaches the copy; installing only writes down where it would have."""
    env = {k: v for k, v in os.environ.items() if not k.startswith('SCREEN_DRIVER_')}
    env.update({'PYTHONDONTWRITEBYTECODE': '1', 'SCREEN_DRIVER_PROJECT': 'pretend',
                'SCREEN_DRIVER_DEVICES': ' '.join(f'{d}={d}' for d in DEVICES),
                'SCREEN_DRIVER_INSTALL': f'echo {{serial}}>>"{root / "installed"}"'})
    return env


def run_py(root, *args, timeout=180, wait=True, more=None):
    """run.py of the copy; (exit code, what it said), or the program when not waited for. more: settings besides."""
    command = [sys.executable, '-u', str(root / 'run.py'), *args]
    env = {**environment(root), **(more or {})}
    if not wait:
        return subprocess.Popen(command, cwd=root, env=env, stdin=subprocess.DEVNULL,
                                stdout=open(root / 'run.txt', 'w', encoding='utf8'), stderr=subprocess.STDOUT)
    done = subprocess.run(command, cwd=root, env=env, capture_output=True, text=True, encoding='utf8',
                          errors='replace', timeout=timeout, stdin=subprocess.DEVNULL)
    return done.returncode, done.stdout + done.stderr


if __name__ == '__main__':    # by hand: python selftest/pretend/setup.py ARGS... runs them on a fresh copy
    place = copy()
    print(f'copy: {place}')
    code, said = run_py(place, *sys.argv[1:])
    print(said)
    print(f'exit {code}')
