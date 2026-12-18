# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Whether a device still answers, and what can be done when it doesn't. An emulator is started again, as it was started
before. A real device is only connected again, or restarted too with --autopilot."""
import json
import os
import re
import shlex
import signal
import subprocess
import tempfile
import time

from . import disk
from .droid import ADB, ASK_ANDROID, Stuck, hangs


class Moved(Exception):
    """A phone on Wi-Fi answers by another name now: serial."""
    def __init__(self, serial): super().__init__(serial); self.serial = serial


def wireless(serial): return '_adb-tls-connect.' in serial or bool(re.fullmatch(r'\d+\.\d+\.\d+\.\d+:\d+', serial))


def phone_of(serial):
    """What stays the same of a phone on Wi-Fi when adb finds it again: its service's name without the " (2)" adb adds
    when it found it twice, or its address without the port, which is another one each time. Loopback addresses are
    emulators and others on this computer: they keep their port."""
    named = re.sub(r' \(\d+\)(?=\._adb)', '', serial)
    return named if named.startswith('127.') else re.sub(r'^(\d+\.\d+\.\d+\.\d+):\d+$', r'\1', named)


def found_again(serial, alive=lambda: None):
    """The name a phone on Wi-Fi answers by now, when it no longer does by this one ('' when it is nowhere): adb gives it
    another name, or another port, each time Wi-Fi debugging starts again. Asks adb's own search (mDNS) too, and
    connects to what it finds of this phone."""
    if not wireless(serial): return ''
    me, tried = phone_of(serial), set()
    for last in (False, True):
        listed = re.findall(r'^(.+?)\tdevice\s*$', adb_says('devices'), re.M)
        for other in listed:
            alive()
            if other != serial and (phone_of(other) == me or other in tried) and answers(other): return other
        if last: return ''
        services = re.findall(r'^(.+?)\t(_adb-tls-connect\._tcp)\t(\S+)\s*$', adb_says('mdns', 'services'), re.M)
        for name, kind, address in services:
            if me in (phone_of(f'{name}.{kind}'), phone_of(address)) and address not in listed:
                tried.add(address)
                adb_says('connect', address)
        time.sleep(3)
    return ''


def adb_says(*command):
    try: return subprocess.run([ADB, *command], capture_output=True, text=True, timeout=20, encoding='utf8', errors='replace').stdout
    except (OSError, subprocess.TimeoutExpired): return ''


def ask(serial, *command, secs=10):
    """What adb answers; None when it doesn't in time."""
    try: return subprocess.run([ADB, '-s', serial, *command], capture_output=True, text=True, timeout=secs, encoding='utf8', errors='replace').stdout
    except subprocess.TimeoutExpired: return None


def within(command, secs, alive):
    """Runs a command line; (how it ended, what it said), or None when it took longer. What it says goes to a file: a
    program it started, and that hangs, would keep a pipe open and this waiting long after the time is over."""
    own = {'creationflags': subprocess.CREATE_NEW_PROCESS_GROUP} if os.name == 'nt' else {'start_new_session': True}
    with tempfile.TemporaryFile() as said:
        p = subprocess.Popen(command, shell=True, stdin=subprocess.DEVNULL, stdout=said, stderr=subprocess.STDOUT, **own)
        end_at = time.time() + secs
        while p.poll() is None:
            alive()
            if time.time() > end_at: end_all(p.pid); return None
            time.sleep(.5)
        said.seek(0)
        return p.returncode, said.read().decode('utf8', 'replace')


def end_all(pid):
    """Ends a program that within() started, and those it started itself."""
    try:
        if os.name == 'nt': subprocess.run(['taskkill', '/F', '/T', '/PID', str(pid)], capture_output=True, timeout=30)
        else: os.killpg(pid, signal.SIGKILL)
    except (OSError, subprocess.TimeoutExpired): pass    # it went by itself


def answers(serial):
    """It answers, and not only adb for it: one that is frozen is still listed as connected. Android itself is asked: one
    that jammed still does what needs nothing of it, such as "echo"."""
    return any(not hangs(ask(serial, 'shell', ASK_ANDROID)) for _ in range(2))


def ready(serial, alive, may_restart=True, autopilot=False, command_in=None):
    """Sees to it that the device answers, or raises Stuck; True when an emulator was started again for it. alive: called
    meanwhile, this can take minutes. command_in: the file that keeps how an emulator is started, for when it is gone."""
    alive()
    if answers(serial): remember(serial, command_in); return
    print('    the device does not answer; it is connected again')
    alive()
    ask(serial, 'reconnect')
    began = time.time()
    end_at = began + 60    # it may only just be starting
    searched = False
    while time.time() < end_at:
        alive()
        if answers(serial): remember(serial, command_in); return
        if wireless(serial) and not searched and time.time() - began > 10:    # adb may have named it anew meanwhile
            searched = True
            moved = found_again(serial, alive)
            if moved: raise Moved(moved)
        time.sleep(2)
    if not serial.startswith('emulator-'):
        moved = found_again(serial, alive)
        if moved: raise Moved(moved)
        if autopilot and may_restart: restart_real(serial, alive)
        else: raise Stuck('the device does not answer: unlock it and check its cable or its Wi-Fi')
        return
    if not may_restart: raise Stuck('the emulator does not answer and may not be restarted')
    restart(serial, alive, command_in)
    return True


def remember(serial, command_in):
    """Keeps the command of an emulator that runs: once its program crashed or was closed, nothing else tells it."""
    if not command_in or not serial.startswith('emulator-'): return
    try:
        mine = processes(serial)
        if mine: disk.write_json(command_in, command_of(mine))
    except (OSError, ValueError, subprocess.SubprocessError) as e: print(f'    how {serial} was started is not known: {e}')


def command_of(mine): return next((c for _, c in mine if 'qemu' not in os.path.basename(c[0])), mine[0][1])


def remembered(command_in): return disk.read_json(command_in) if command_in else None


def restart_real(serial, alive):
    """Restarts a phone or tablet, when it can come back by itself."""
    if ':' in serial or '_tcp' in serial: raise Stuck('the device does not answer over Wi-Fi, which is off after a restart: connect it again')
    print(f'    {serial} is restarted')
    ask(serial, 'reboot', secs=30)
    time.sleep(10)    # it answers until it goes
    if not wait_for(serial, alive, 300): raise Stuck('the device does not answer, also after a restart: look at it')
    for _ in range(30):    # with a PIN nothing on it can be used until somebody types it
        if (ask(serial, 'shell', 'getprop sys.user.0.ce_available') or '').strip() != 'false': time.sleep(15); alive(); return
        alive(); time.sleep(1)
    raise Stuck('the device does not answer to more than its PIN after the restart: unlock it')


def restart(serial, alive, command_in=None):
    """Ends an emulator, if it still runs, and starts it with the same command. What is on it stays."""
    print(f'    {serial} is started again')
    mine = processes(serial)
    command = command_of(mine) if mine else remembered(command_in)
    if not command: raise Stuck('the emulator is gone, and the command it was started with is not known: start it, then say --fixed with the test it was in')
    if not mine: print('    its program had ended: it crashed, or somebody closed it')
    for pid, _ in mine: end(pid)
    for _ in range(20):    # its disk is in use until it is gone
        if not processes(serial): break
        alive(); time.sleep(1)
    time.sleep(3)
    if not any('snapshot' in part for part in command): command = [*command, '-no-snapshot-load']    # that would bring the trouble back
    own = {'creationflags': subprocess.CREATE_NEW_PROCESS_GROUP | subprocess.DETACHED_PROCESS} if os.name == 'nt' else {'start_new_session': True}
    # not in this folder, which could then not be moved or renamed as long as the emulator runs
    subprocess.Popen(command, stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, cwd=os.path.expanduser('~'), **own)
    if not wait_for(serial, alive, 300): raise Stuck('the emulator was started again but does not come up: look at its window')
    time.sleep(15)    # the rest of its start, which would slow the test down
    alive()


def launch(command):
    """Starts a device's program (an emulator) by its command in devices.yaml, apart from this run: it goes on when the
    run ends. What went wrong, or ''."""
    own = {'creationflags': subprocess.CREATE_NEW_PROCESS_GROUP | subprocess.DETACHED_PROCESS} if os.name == 'nt' else {'start_new_session': True}
    try:
        # not in this folder, which could then not be moved or renamed as long as the emulator runs
        subprocess.Popen(command, shell=True, stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, cwd=os.path.expanduser('~'), **own)
        return ''
    except OSError as e: return f'its command could not be run: {e}'


def comes_up(serial, secs):
    """Waits until a device that was started is there and done starting. True, or False after secs."""
    end_at = time.time() + secs
    while time.time() < end_at:
        try:
            if serial in connected() and (ask(serial, 'shell', 'getprop sys.boot_completed') or '').strip() == '1':
                time.sleep(15)    # the rest of its start, which would slow the first test down
                return True
        except SystemExit: pass    # adb hangs: tried again
        time.sleep(3)
    return False


def wait_for(serial, alive, secs):
    end_at = time.time() + secs
    while time.time() < end_at:
        alive()
        if (ask(serial, 'shell', 'getprop sys.boot_completed') or '').strip() == '1': return True
        time.sleep(2)
    return False


def processes(serial):
    """The programs of this emulator: [(process id, its command in parts)]."""
    port = serial.rpartition('-')[2]
    if os.name == 'nt':
        find = "Get-CimInstance Win32_Process | Where-Object { $_.Name -match '^(emulator|qemu)' } | Select-Object ProcessId,CommandLine | ConvertTo-Json"
        said = subprocess.run(['powershell', '-NoProfile', '-Command', find], capture_output=True, text=True, timeout=60).stdout
        found = json.loads(said) if said.strip() else []
        found = [(p['ProcessId'], p['CommandLine'] or '') for p in (found if isinstance(found, list) else [found])]
        split = lambda c: [a or b for a, b in re.findall(r'"([^"]*)"|(\S+)', c)]
    else:
        said = subprocess.run(['ps', '-eo', 'pid=,args='], capture_output=True, text=True, timeout=60).stdout
        found = [line.strip().split(' ', 1) for line in said.splitlines() if re.search(r'/(emulator|qemu-system)', line)]
        split = shlex.split
    all_of_them = [(int(pid), split(command)) for pid, command in found]
    mine = [(pid, c) for pid, c in all_of_them if c and '-port' in c and c[c.index('-port') + 1:][:1] == [port]]
    # started without -port, only the first one is known for sure
    starters = {tuple(c[1:]) for _, c in all_of_them}
    return mine or (all_of_them if port == '5554' and len(starters) == 1 else [])


def end(pid):
    try:
        if os.name == 'nt': subprocess.run(['taskkill', '/F', '/PID', str(pid)], capture_output=True, timeout=30)
        else: os.kill(pid, signal.SIGKILL)
    except (OSError, subprocess.TimeoutExpired): pass    # it went by itself


def connected():
    """The devices adb has, after one more try for those it lost."""
    for last in (False, True):
        try:
            said = subprocess.run([ADB, 'devices'], capture_output=True, text=True, timeout=20).stdout
            if last or not re.search(r'\t(offline|unauthorized)$', said, re.M): break
            subprocess.run([ADB, 'reconnect', 'offline'], capture_output=True, timeout=20)
            time.sleep(5)
        except subprocess.TimeoutExpired:    # adb itself hangs: it starts anew with the next command
            if last: raise SystemExit('adb does not answer; "adb kill-server" may help')
            for how in ('kill-server', 'start-server'):
                try: subprocess.run([ADB, how], capture_output=True, timeout=20)
                except subprocess.TimeoutExpired: pass
            said = ''
    return re.findall(r'^([^\t\n]+)\tdevice\r?$', said, re.M)    # a name can have spaces in it
