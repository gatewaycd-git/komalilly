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
        self.adb('reverse', f'tcp:{found[1]}', f'tcp:{line.own if line else found[1]}')

    def pick_folder(self, *path):
        """In Android's folder picker, from wherever it opened, down path to its last folder. With "memory card" as its
        first part it is on that."""
        names = {self.sh('getprop ro.product.model').strip(), self.sh('settings get global device_name').strip(),
                 self.sh('settings get secure bluetooth_name').strip(), 'Internal storage', 'Internal shared storage'}
        if path[0] == 'memory card': path, names = path[1:], {'SD card', 'Virtual SD card', self.card[2] if self.card else ''}
        picker = lambda s: 'documentsui' in s.pkg
        top = lambda s: [n for n in s.nodes if n.label and n.y < s.H * .22 and n.cls != 'EditText']
        use = '^(USE THIS FOLDER|Use this folder|SELECT|Select|ALLOW ACCESS TO ".*"|Allow access to ".*")$'    # the last: Android 10

        def deepest(s):
            """How far down path the folder shown is (0: somewhere else, or at the top)."""
            shown = {n.label for n in top(s)}
            return max((i + 1 for i, p in enumerate(path) if p in shown), default=0)

        def rows(s): return [n.label for n in s.nodes if n.label and n.y >= s.H * .22]
        esc = lambda n: '^' + re.escape(n) + '$'

        def down(s=None):
            s = self.still(); nxt = path[deepest(s)]
            s, n = self.reveal(None, test=lambda s: next((n for n in s.nodes if n.label == nxt and n.y >= s.H * .22), None))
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

        def hidden(s):
            """Android 10 and older hide the device's own storage among the places until it is asked for (it is then
            shown from there on)."""
            return picker(s) and s.find('^Open from$') and not roots(s) and s.find('^More options$')

        def show_internal():
            self.tap('^More options$', expect=None); time.sleep(1)
            s = self.still()
            if not s.find('^Show internal storage$'):
                self.back()
                why = 'it is shown, yet not among the places' if s.find('^Hide internal storage$') else 'nor has a way to show it'
                self.stop(f"the picker doesn't list the device's own storage: {why}", s)
            self.tap('^Show internal storage$', expect=None); time.sleep(1.5)

        self.go(lambda s: not picker(s) and s.pkg == self.pkg, self.anywhere + [
            ('that folder', lambda s: picker(s) and deepest(s) == len(path), lambda: (self.tap(use), time.sleep(1.5))),
            ('access is asked', lambda s: s.find('^(ALLOW|Allow)$'), lambda: self.tap('^(ALLOW|Allow)$')),
            ('the list of places', lambda s: picker(s) and (s.find('^Open from$') or not s.find('^(List view|Grid view)$')) and roots(s), choose_root),
            ("the device's own storage hidden", hidden, show_internal),
            ('a folder on the way', lambda s: picker(s) and (deepest(s) or at_top(s)), down),
            ('another folder', picker, to_top),
        ])

    def notices(self):
        """The short messages shown since the test began, oldest first, as the app logs them: they can come and go
        between two looks, and are in a window that the slow screen reader leaves out."""
        tags = self.project.notices['tags']
        log = self.adb('logcat', '-d', '-T', self.since, '-v', 'raw', '-s', *(f'{tag}:I' for tag in tags))
        return [n.strip() for n in re.findall(self.project.notices['pattern'], log)]


# --- the steps that need to know the app


@step('fresh start', needs='an app that may be cleared')
def fresh_start(d, _):
    """Clears the app's data and opens it, as after installing it."""
    # clearing ends the app: what the log says of that isn't the app failing. start() says it runs again
    d.meant_to_run = False
    d.sh(f'pm clear {d.pkg}')
    d.start()
    # a cleared app begins at its first page; until then the screen can still show the old one, or the app's own
    # "Waiting for the server" while it starts (a Motorola, 20 Dec): what came before is not the first page
    first = lambda s: d.first(s) or s.pkg in PICKERS
    d.until(first, 30, 'the first page of a cleared app')
    # a look taken while the app starts can still hold what came before (Android 12, 20 Dec): once it is still, again
    if not first(d.still()): d.until(first, 30, 'the first page of a cleared app')


@step('open page')
def page(d, name):
    """Opens a page as the project's map says (map.yaml, made with run.py --map)."""
    to = d.project.map.pages.get(name, {}).get('to')
    if not to: raise Stuck(f'the map has no page "{name}"; there are {", ".join(d.project.map.pages) or "none"}')
    d.test.run(to)


@step('home')
def home(d, _): d.home()


@step('pick folder')
def pick_folder(d, path): d.pick_folder(*path.split('/'))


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
