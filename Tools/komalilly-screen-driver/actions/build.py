# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""run.py --build: builds the app first."""
import os
import re
import subprocess
import time


def make_app():
    """Builds the app, with the command under "build" in devices.yaml. Nothing is run or told when that fails."""
    command, began = os.environ.get('SCREEN_DRIVER_BUILD'), time.time()
    if not command: raise SystemExit('--build needs the command that builds the app: "build" in devices.yaml')
    print('building the app', flush=True)
    # the devices go first: emulators on the same PC miss what a test waits for when a build takes all of it
    low = {'creationflags': subprocess.BELOW_NORMAL_PRIORITY_CLASS} if os.name == 'nt' else {'preexec_fn': lambda: os.nice(10)}
    done = subprocess.run(command, shell=True, **low, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, encoding='utf8', errors='replace')
    if done.returncode:
        said = [x[:300] for x in done.stdout.splitlines() if x.strip()]
        wrong = [x for x in said if re.match(r'e: |error\b|.*\berror:|FAILURE|\* What went wrong', x)]
        raise SystemExit('the app was not built, so nothing was run or told:\n' + '\n'.join(wrong[:15] or said[-15:]))
    print(f'built in {time.time() - began:.0f} s')


def do(a):
    """--build, once: not again in a run's own program, which the launcher started after it built."""
    if not os.environ.get('SCREEN_DRIVER_BUILT'): make_app()
