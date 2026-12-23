# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""What is around an app and can go away: a memory card, the line to its server, Wi-Fi. A test takes them away and gives
them back; what it leaves behind is put right at its end, however it ended."""
import re
import socket
import threading
import time
from pathlib import Path

from driver.kit import Stuck, step

NEEDS = {
    'a memory card may be made': 'Android may put a memory card of its own making in it ("sm set-virtual-disk"), and take it out: for emulators',
    'its Wi-Fi may be turned off': 'nothing else needs it meanwhile, adb neither: for emulators',
}

CARD = 'memory card'    # how a test begins a path that is on it


# --- a memory card: Android can make one of its own, in a file, and treats it like any other


def cards(d):
    """[(its volume, its state, its name under /storage)] of every card and drive in the device."""
    said = d.sh('sm list-volumes public')
    return [(v, state, '' if name == 'null' else name) for v, state, name in re.findall(r'(public:\S+) (\S+) (\S+)', said)]


def card_state(d, volume, wanted, secs=30):
    end = time.time() + secs
    while time.time() < end:
        found = next((c for c in cards(d) if volume in (None, c[0]) and c[1] == wanted), None)
        if found: return found
        d.pause(1)
    raise Stuck(f'the memory card was not {wanted} after {secs} s; there: {cards(d) or "none"}')


def no_card(d):
    d.sh('sm set-virtual-disk false')
    d.card = None


@step('memory card', needs='a memory card may be made')
def memory_card(d, state):
    """new: puts an empty one in, and gives its folder, to keep with "save as". out: takes it out, as with "Eject"; what is
    on it stays. in: puts it back. lost: it is gone for good. A path that begins with "memory card/" is on it."""
    if state == 'new':
        no_card(d)
        # the virtual card of a test before is taken out in the background: on a busy device that takes a while
        end = time.time() + 20
        while cards(d) and time.time() < end: d.pause(1)
        if cards(d): raise Stuck('there is a card in the device already: take it out, nothing of it is to be touched')
        d.at_end['memory card'] = lambda: no_card(d)
        d.sh('sm set-virtual-disk true')
        end = time.time() + 20
        while not (disk := d.sh('sm list-disks').split()):
            if time.time() > end: raise Stuck('this Android makes no memory card of its own ("sm set-virtual-disk")')
            d.pause(1)
        d.sh(f'sm partition {disk[0]} public')
        d.card = card_state(d, None, 'mounted')
        return f'/storage/{d.card[2]}'
    if not d.card: raise Stuck('there is no memory card: the test needs "memory card: new" first')
    if state == 'lost': no_card(d)
    elif state in ('out', 'in'):
        d.sh(f'sm {"unmount" if state == "out" else "mount"} {d.card[0]}')
        card_state(d, d.card[0], 'unmounted' if state == 'out' else 'mounted')
    else: raise Stuck(f'a memory card is new, out, in or lost, not "{state}"')


# --- the line to a server on this computer


class Line:
    """Stands between the device and a server: what goes through can be slowed down, held up or cut."""

    def __init__(self, port):
        self.port, self.state, self.speed = port, 'open', None
        self.ends, self.lock, self.free = set(), threading.Lock(), 0
        self.door = socket.create_server(('127.0.0.1', 0))
        self.own = self.door.getsockname()[1]
        threading.Thread(target=self.wait_for_calls, daemon=True).start()

    def wait_for_calls(self):
        while True:
            try: device, _ = self.door.accept()
            except OSError: return    # closed
            if self.state == 'cut': device.close(); continue
            try: server = socket.create_connection(('127.0.0.1', self.port), 10)
            except OSError: device.close(); continue    # the server itself is not there: as it would be without this
            server.settimeout(None)
            with self.lock: self.ends |= {device, server}
            for a, b, slow in ((device, server, False), (server, device, True)):
                threading.Thread(target=self.carry, args=(a, b, slow), daemon=True).start()

    def carry(self, a, b, slow):
        try:
            while said := a.recv(16384):
                while self.state == 'silent': time.sleep(.2)
                if slow and self.speed: self.wait_turn(len(said))
                b.sendall(said)
        except OSError: pass    # one side is gone, or the line was cut
        for end in (a, b): self.end(end)

    def wait_turn(self, size):
        """All that comes from the server shares the one speed."""
        with self.lock:
            begins = max(self.free, time.time())
            self.free = begins + size / (self.speed * 1000)
        time.sleep(max(0, begins - time.time()))

    def end(self, it):
        with self.lock: self.ends.discard(it)
        try: it.shutdown(socket.SHUT_RDWR)    # wakes the other thread, which still waits for it
        except OSError: pass
        it.close()

    def set(self, state, speed=None):
        self.state, self.speed = state, speed
        if state == 'cut':
            for it in list(self.ends): self.end(it)


@step('line')
def line(d, state, to, speed=100):
    """The line to a server on this computer (to: "127.0.0.1:8080"). open; slow: at speed KB a second; silent: it is
    there but nothing is answered; cut: it is gone, also for what was under way. The first one of a test comes before the
    app is started: what the app has open already goes past it."""
    found = re.search(r'(?:127\.0\.0\.1|localhost):(\d+)', str(to))
    if not found: raise Stuck(f'only the line to a server on this computer can be held, with an address such as 127.0.0.1:8080, not {to}')
    if state not in ('open', 'slow', 'silent', 'cut'): raise Stuck(f'a line is open, slow, silent or cut, not "{state}"')
    port = int(found[1])
    if port not in d.lines: d.lines[port] = Line(port)
    it = d.lines[port]
    # adb ends altogether, for every device, when a device calls on a way that was just taken away ("disallowed connect",
    # 20 and 23 Dec). An app whose connection is cut calls again at once: so the way goes first, then what is open on it
    if state != 'cut': it.set(state, float(speed) if state == 'slow' else None)

    def direct():
        d.lines.pop(port, None)
        d.reach(to)    # first the new way, then the end of the old one: see above
        it.door.close()
        it.set('cut')
    d.at_end[f'line {port}'] = direct
    # without the way there the device is told at once that nobody is there, as by a computer whose server has ended
    if state == 'cut': d.adb('reverse', '--remove', f'tcp:{port}'); it.set('cut')
    else: d.reach(to)


# --- Wi-Fi


@step('wifi', needs='its Wi-Fi may be turned off')
def wifi(d, state):
    """on or off. Off, what else the device has is used: mobile data, which an emulator has too."""
    on = state in (True, 'on')
    if not on and (':' in d.serial or '_tcp' in d.serial): raise Stuck('this device is connected over the Wi-Fi that was to be turned off')
    left_off = Path(d.out, 'wifi-is-off')    # for a run that is cut off here: the next one turns it on again
    if not on:
        left_off.touch()
        d.at_end['wifi'] = lambda: wifi(d, 'on')
    switch = f'svc wifi {"enable" if on else "disable"}'
    # quirks/wifi-needs-root.py (Android 8, an emulator)
    if 'Killed' in d.sh(switch + ' 2>&1') and not d.quirk('wifi_refused', switch): raise Stuck(f'Android {d.sh("getprop ro.build.version.release").strip()} does not let adb turn Wi-Fi on or off')
    end = time.time() + 40
    while time.time() < end:
        there = 'wlan0' in d.sh('ip -4 addr show wlan0 2>/dev/null | grep inet')
        if there == on:
            if on: left_off.unlink(missing_ok=True)
            return
        d.pause(1)
    raise Stuck(f'Wi-Fi was not {"on" if on else "off"} after 40 s')


def before(d):
    """Before each test: what a run that was cut off didn't put back."""
    if Path(d.out, 'wifi-is-off').exists(): wifi(d, 'on')
