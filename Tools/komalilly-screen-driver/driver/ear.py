# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Listens to a device's log while a test runs, so that a crash, an app that ended or a device that jammed is known the
moment it happens, not when a step has waited to its end. What the app complains of is kept for the step it was in."""
import os
import re
import socket
import threading
import time
from collections import deque

# errors of everybody, and from Android itself also what it does with the apps
TAGS = ['ActivityManager:I', 'Watchdog:W', '*:E']
LINE = re.compile(r'\S+ \S+ +(\d+) +\d+ ([VDIWEF]) (.*?) *: (.*)')    # -v threadtime: when, process, thread, how bad, who, what
# Android's own parts that everything waits for when they hang
SYSTEM = r'(?:system|android|com\.android\.systemui|system_server)'
JAMMED = re.compile(rf'ANR in {SYSTEM}\b(?![.\w])|WATCHDOG KILLING|Blocked in (?:handler|monitor)')
NOISE = re.compile(r'^(?:HWUI|OpenGLRenderer|Gralloc|cr_|EGL|libc|Choreographer|gralloc|BufferQueue|Surface)|jdwp agent|ashmem')    # says it in every app's name


class Ear:
    def __init__(self, serial, pkg):
        self.serial = serial
        app = re.escape(pkg)
        self.crash = re.compile(rf'(?:Process: {app}|ANR in {app}|>>> {app} <<<)(?![.\w])')
        self.gone = re.compile(rf'(?:Process {app} \(pid (\d+)\) has died|Killing (\d+):{app}/)')
        self.born = re.compile(rf'Start proc (\d+):{app}/')
        self.pids = set()    # of the app
        self.clear()
        threading.Thread(target=self.listen, daemon=True).start()

    def clear(self):
        """A test begins: what was before says nothing of it."""
        self.crashed, self.jammed, self.ended = [], '', ''
        self.adb_ended = False    # adb's server on this computer went, and with it each device's way to a server here
        self.said = deque(maxlen=50)    # (when, what the app complained of)

    def listen(self):
        """As long as this process lives. It ends when the device goes, or its log is emptied, and is begun again."""
        told = ''
        while True:
            try:
                with self.connect() as log:
                    for line in log.makefile(encoding='utf8', errors='replace'): self.hear(line.rstrip())
            except OSError as e:
                if isinstance(e, ConnectionResetError): self.adb_ended = True    # a device that goes only ends its log
                if str(e) != told: told = str(e); print(f'    the log is not listened to: {e}')    # once, not every second
            time.sleep(1)

    def connect(self):
        """The log, straight from adb's own server. An adb program for it would go on when this process is ended."""
        link = socket.create_connection(('127.0.0.1', int(os.environ.get('ANDROID_ADB_SERVER_PORT') or 5037)), timeout=20)
        try:
            for ask in (f'host:transport:{self.serial}', 'shell:logcat -v threadtime -T 1 ' + ' '.join(f"'{t}'" for t in TAGS)):
                link.sendall(f'{len(ask.encode()):04x}{ask}'.encode())
                said = b''
                while len(said) < 4:
                    part = link.recv(4 - len(said))
                    if not part: raise ConnectionError('adb ended it')
                    said += part
                if said != b'OKAY': raise ConnectionError(f'adb said {link.recv(200)[4:].decode("utf8", "replace")}')
            link.settimeout(None)    # it may be quiet for long
            return link
        except OSError: link.close(); raise

    def hear(self, line):
        parts = LINE.match(line)
        if not parts: return
        pid, level, who, what = parts.groups()
        if self.crash.search(what): self.crashed.append(what[:200])
        elif JAMMED.search(what): self.jammed = self.jammed or what[:160]
        elif born := self.born.search(what): self.pids.add(born[1])
        elif self.gone.search(what): self.ended = what[:200]
        elif level in 'EF' and pid in self.pids and not NOISE.search(who) and not NOISE.search(what) and not what.startswith('\tat '): self.said.append((time.time(), f'{who}: {what}'[:200]))

    def since(self, when):
        """What the app complained of since then, each once."""
        return list(dict.fromkeys(what for at, what in list(self.said) if at >= when))
