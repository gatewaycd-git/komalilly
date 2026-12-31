# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""An app as its project.yaml describes it: its screens, the way home from each, its notices. A project that needs
more makes its own class App(driver.app.App) in its app.py."""
import re
import time

from .droid import PICKERS, TOO_SLOW, Dev, Over, Stuck
from .steps import becomes, rx, several, step

PERM = ('com.android.permissioncontroller', 'com.google.android.permissioncontroller', 'com.android.packageinstaller',
        'com.google.android.packageinstaller')


class App(Dev):
    def __init__(self, serial, pkg, out, stop, project):
        super().__init__(serial, pkg, out, stop)
        self.project = project
        self.notices_seen = 0
        # what can come up over any screen: (name, how it is recognised, the way on)
        self.anywhere = [
            ('a permission is asked', lambda s: s.pkg in PERM and s.find('^(Allow|ALLOW|While using the app)$'),
             lambda: self.tap('^(Allow|ALLOW|While using the app)$')),
            *self.described(anywhere=True),
        ]

    def begin(self):
        super().begin()
        self.notices_seen = 0

    def read_screen(self):
        """With the names that the project's map gives to what has none."""
        s = super().read_screen()
        if self.project.map.named: self.project.map.give_names(s, self.dp())
        return s

    def dp(self):
        """Pixels of the screen to one of Android's own."""
        if not self.density: self.density = float(re.findall(r'\d+', self.sh('wm density'))[-1]) / 160
        return self.density
    density = None

    # --- its screens
    def described(self, anywhere=False):
        """The screens in project.yaml, in their order."""
        return [(screen['name'], self.known(screen), lambda screen=screen: self.way_back(screen))
                for screen in self.project.screens if bool(screen.get('anywhere')) == anywhere]

    def known(self, screen):
        """How to recognise it: every label under "see" is there, and the field under "field"."""
        labels, field = [rx(x) for x in several(screen.get('see') or [])], screen.get('field')
        return lambda s: s.has(*labels) and (not field or s.field(rx(field)))

    def way_back(self, screen):
        if screen.get('do'): self.test.run(screen['do'])
        else: self.back()

    def own_screens(self): return self.described()

    def screens(self):
        """Every screen it can be on, the surest first. The last ones are the same in any app."""
        back = self.back
        return self.anywhere + [
            ("the device's folder picker", lambda s: 'documentsui' in s.pkg, back),
            ('outside the app', lambda s: s.pkg != self.pkg, self.start),
            *self.own_screens(),
            ('a dialog or sheet', lambda s: s.find('^(Cancel|Close|Done|Drag handle|Close sheet)$'), back),
            ('a page inside the app', lambda s: s.pkg == self.pkg, back),
        ]

    def main(self, s):
        """It is home: all labels under "home" are there. Without them, anywhere in the app counts."""
        return s.pkg == self.pkg and s.has(*(rx(x) for x in self.project.home))

    def first(self, s):
        """It is where the app begins before it is set up: a screen with "start: true"."""
        return any(self.known(screen)(s) for screen in self.project.screens if screen.get('start'))

    def where(self):
        s = self.look()
        name = next((n for n, known, _ in self.screens() if (s.find(known) if isinstance(known, str) else known(s))), 'nowhere known')
        return f"{name} ({', '.join(s.labels()[:6]) or 'no words on it'})"

    def start(self):
        """Opens it, and waits for its first page: going back while it starts would leave it again."""
        super().start()
        self.until(lambda s: self.main(s) or self.first(s) or s.pkg in PICKERS, 30, 'the first page')

    def home(self):
        """Home, from wherever it is."""
        if not self.project.home: raise Stuck('project.yaml does not say what home looks like ("home:")')
        if self.look().pkg not in (self.pkg, *PICKERS): self.start()
        return self.go(self.main, self.screens())

    def to_start(self):
        """Home, or where the app begins before it is set up."""
        self.go(lambda s: self.main(s) or self.first(s), self.screens())

    # --- the device around it
    def reach(self, address):
        """Makes an address of this computer ("127.0.0.1:8080") reachable from the device, under the same address."""
        found = re.search(r'(?:127\.0\.0\.1|localhost):(\d+)', str(address))
        if not found: return
        line = self.lines.get(int(found[1]))    # a test holds it, see around.py
        port, to = f'tcp:{found[1]}', f'tcp:{line.own if line else found[1]}'
        for again in (True, False):
            self.adb('reverse', port, to)
            if f'{port} {to}' in self.adb('reverse', '--list'): return
            # An emulator's adb may refuse it for good ("more than one device/emulator", Android 8, 24 Dec) until it is
            # started anew. Nothing was said of it, and the app's tests failed for want of a server
            if again: self.sh('su 0 setprop ctl.restart adbd'); time.sleep(5); self.adb('wait-for-device', timeout=60)
        raise Stuck(f'the device can\'t be given a line to {address} on this computer: "adb reverse" does not take')

    def pick_folder(self, *path):
        """In Android's folder picker, from wherever it opened, down path to its last folder. With "memory card" as its
        first part it is on that."""
        names = {self.sh('getprop ro.product.model').strip(), self.sh('settings get global device_name').strip(),
                 self.sh('settings get secure bluetooth_name').strip(), 'Internal storage', 'Internal shared storage'}
        if path[0] == 'memory card': path, names = path[1:], {'SD card', 'Virtual SD card', self.card[2] if self.card else ''}
        picker = lambda s: 'documentsui' in s.pkg
        top = lambda s: [n for n in s.nodes if n.label and n.y < s.H * .22 and n.cls != 'EditText']
        labels = ['USE THIS FOLDER', 'Use this folder', *(x for more in self.quirks_every('picker_use_labels') for x in more)]
        use = '^(' + '|'.join(labels) + ')$'    # more from quirks/picker-allow-access-button.py (Android 10), picker-select-button.py

        def deepest(s):
            """How far down path the folder shown is (0: somewhere else, or at the top)."""
            shown = {n.label for n in top(s)}
            return max((i + 1 for i, p in enumerate(path) if p in shown), default=0)

        def rows(s): return [n.label for n in s.nodes if n.label and n.y >= s.H * .22]
        esc = lambda n: '^' + re.escape(n) + '$'

        def down(s=None):
            s = self.still(); depth = deepest(s); nxt = path[depth]
            find = lambda s: next((n for n in s.nodes if n.label == nxt and n.y >= s.H * .22), None)
            # it opens in the folder used last, which can be beside the one wanted: up to the one they share (27 Dec)
            at = depth and not find(s) and next((n for n in top(s) if n.label == path[depth - 1]), None)
            if at: self.touch(at.x, at.y); time.sleep(1.5)
            s, n = self.reveal(None, test=find)
            if not n: self.stop(f'the picker has no folder {nxt}', s)
            self.touch(n.x, n.y); time.sleep(1.5)

        def to_top():
            s = self.still(); at = next((n for n in top(s) if n.label in names and n.w), None)
            if at and not at_top(s): self.touch(at.x, at.y); time.sleep(1.5); return
            if s.find('^Show roots$'): self.tap('^Show roots$')
            else: self.stop('the picker shows no way to the top folder', s)

        def at_top(s):
            """The device's own folder is shown: its name on top with no other folder after it."""
            ups = [n for n in top(s) if n.label in names]
            return bool(ups) and bool({'Android', 'DCIM', 'Download', path[0]} & set(rows(s)))

        def roots(s):
            row = next((n for n in s.nodes if n.label in names and n.x < s.W * .7), None)
            return s.find('^(Recent|Downloads|Open from)$') and row
        def choose_root():
            s = self.still(); n = roots(s); self.touch(n.x, n.y); time.sleep(1.5)

        def answer():
            """Allows it for the last folder of path only. Android's question names the folder: on a wide screen the first
            row of the list is as high up as the shown folder's own name, and the folder above was given (24 Dec, a tablet)."""
            s = self.still()
            asked = next((m[1] for n in s.nodes if (m := re.search(r' to access files in (.+)\?$', n.label or ''))), path[-1])
            if asked == path[-1]: self.tap('^(ALLOW|Allow)$'); return
            self.tap("^(CANCEL|Cancel|DON.T ALLOW|Don.t allow)$"); time.sleep(1.5)
            row = next((n for n in self.still().nodes if n.label == path[-1]), None)
            if not row: self.stop(f'the picker gave {asked}, not {path[-1]}, and shows no {path[-1]}')
            self.touch(row.x, row.y); time.sleep(1.5)

        # on a phone the menu of places slides over the folder, and the button under it can't be tapped (Android 10, 30 Dec)
        covered = lambda s: picker(s) and s.find('^Open from$') and s.find('^Show roots$') and deepest(s) == len(path)
        self.go(lambda s: not picker(s) and s.pkg == self.pkg, self.anywhere + [
            ('the menu of places over that folder', covered, self.back),
            ('that folder', lambda s: picker(s) and deepest(s) == len(path), lambda: (self.tap(use), time.sleep(1.5))),
            ('access is asked', lambda s: s.find('^(ALLOW|Allow)$'), answer),
            ('the list of places', lambda s: picker(s) and (s.find('^Open from$') or not s.find('^(List view|Grid view)$')) and roots(s), choose_root),
            *(way for ways in self.quirks_every('picker_ways', picker, roots) for way in ways),    # quirks/picker-show-internal-storage.py
            ('a folder on the way', lambda s: picker(s) and (deepest(s) or at_top(s)), down),
            ('another folder', picker, to_top),
        ])

    def notices(self):
        """The short messages shown since the test began, oldest first, as the app logs them: they can come and go
        between two looks, and are in a window that the slow screen reader leaves out."""
        tags = self.project.notices['tags']
        log = self.sh(f"logcat -d -T '{self.since}' -v raw -s " + ' '.join(f"'{tag}:I'" for tag in tags))
        return [n.strip() for n in re.findall(self.project.notices['pattern'], log)]


# --- the steps that need to know the app


@step('fresh start', needs='an app that may be cleared')
def fresh_start(d, _):
    """Clears the app's data and opens it, as after installing it."""
    # clearing ends the app: what the log says of that isn't the app failing. start() says it runs again
    d.meant_to_run = False
    d.sh(f'pm clear {d.pkg}')
    d.start()
    # a cleared app begins at its first page: quirks/wait-past-the-waiting-page.py (a Motorola), first-page-look-again.py (Android 12)
    d.quirks_every('first_page_shown', lambda s: d.first(s) or s.pkg in PICKERS)


@step('open page')
def page(d, name):
    """Opens a page as the project's map says (map.yaml, made with run.py --map)."""
    to = d.project.map.pages.get(name, {}).get('to')
    if not to: raise Stuck(f'the map has no page "{name}"; there are {", ".join(d.project.map.pages) or "none"}')
    d.test.run(to)


@step('home')
def home(d, _): d.home()


@step('pick folder')
def pick_folder(d, path):
    # it can take a moment to open; looked at before that, the app's own page counted as "picked" (Android 12, 27 Dec)
    if not d.until(lambda s: 'documentsui' in s.pkg, 15, 'the picker'): d.stop("Android's folder picker did not open")
    d.pick_folder(*path.split('/'))


@step('reach')
def reach(d, address): d.reach(address)


@step('notice')
def notice(d, text, within=15):
    """A short message at the bottom of the screen that wasn't there at the notice step before this one. The app's log
    says that it was sent, so that none is missed between two looks; then it has to be on the screen too. An app
    without "notices" in project.yaml is only looked at."""
    if not d.project.notices: return becomes(d, lambda s: (s.find(rx(text)), f'not in {within} s; there: {s.labels()}'), within)
    end = time.time() + within
    while True:
        new = d.notices()[d.notices_seen:]
        said = next((i for i, n in enumerate(new) if re.search(rx(text), n)), None)
        if said is not None:
            d.notices_seen += said + 1
            # uiautomator alone can't see the window it is in
            began = time.time()
            shown = not d.reader or d.until(lambda s: s.find(rx(text)), 2, '')
            took = time.time() - began
            if not shown and took > 2 + TOO_SLOW:    # one look can take 20 s, and the message is gone by then
                raise Over(f'the device was too slow to tell: {took:.0f} s for a look at a message that is there for a few')
            return bool(shown), 'the app sent it, but it was not on the screen'
        if time.time() > end: return False, f'not in {within} s; it said {new}'
        d.pause(.2)


@step('no notice')
def no_notice(d, text):
    """No such message since the last notice step. One must have been read in this test: that the log can be."""
    if not d.project.notices: raise Stuck('project.yaml does not say how notices are read ("notices:")')
    if not d.notices_seen: raise Stuck('put a notice step before this one')
    new = d.notices()[d.notices_seen:]
    return not any(re.search(rx(text), n) for n in new), f'it said {new}'
