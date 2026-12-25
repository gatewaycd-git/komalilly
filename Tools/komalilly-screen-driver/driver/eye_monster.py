# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The Eye Monster that idles in watch-out.py, in blocks: it hovers, looks around, blinks, and moves its eyestalks and its
little tentacles, which have eyes too. Each character is two blocks above each other."""
import math
import random
import time

TALL, WIDE = 35, 46    # all of it, in the measures that are used here: its body is 24 wide and 18 high
SKIN = ('f0b890', 'd89070', 'b86c50', '904838', '642c28')    # from the light to the shadow
WHITE, VEIN, IRIS, RIM, PUPIL, MOUTH, TOOTH = 'f4ecd8', 'd8a898', '70d050', '2c7838', '100808', '380c10', 'f8f0c8'
LOOKS_AT = (0, 0, 3, 3, -3, 0, -2, -3, 0, 2, 0, 1, -3)    # places to the right of straight on, one after another
STALKS = ((-11, -11.5, .6), (-6, -14.5, .3), (0, -15.5, 0), (6, -14.5, .3), (11, -11.5, .6))    # where each ends, and how much it bends
ARMS = ((-1, .15, 9), (-1, .7, 8), (1, .15, 9), (1, .7, 8), (-1, 1.2, 5.5), (1, 1.2, 5.5))    # side, where on the body (down), how long


def gaze(tick):
    """Where it looks: a while at each place, and over to the next one step by step."""
    n, since = divmod(tick, 12)
    before, to = LOOKS_AT[(n - 1) % len(LOOKS_AT)], LOOKS_AT[n % len(LOOKS_AT)]
    return before + max(-since - 1, min(since + 1, to - before))


def lids(tick):
    """How far its eye is open: closed for a moment now and then, sometimes twice."""
    k = tick % 47 if tick % 141 > 8 else tick % 5
    return {0: .5, 1: 0, 2: .5}.get(k, 1)


def picture(tick, wide, high, dying=0.0, scale=1.0):
    """Rows of characters at a moment, as large as fits into wide x high, each (colour of its upper block, of its lower
    block); None where there is nothing. tick goes up by one about five times a second. dying: how far it is through
    its death, 0 to 1; scale: how large it is while it boops in."""
    rows = high * 2
    size = min(rows / TALL, wide / WIDE) * scale    # blocks for each of the measures below
    blocks = [[None] * wide for _ in range(rows)]
    if size <= .02: return [list(zip(blocks[j], blocks[j + 1])) for j in range(0, rows - 1, 2)]
    middle, centre = wide / 2, rows / 2 + (1.9 + .8 * math.sin(tick * .2)) * size    # it hovers
    if dying:
        middle += math.sin(dying * 90) * size * (1 - dying)    # it shudders
        centre += max(0, dying - .35) / .65 * rows * .3    # and sinks

    def dot(x, y, across, colour):
        """A round spot, one block at least."""
        x, y, r = middle + x * size, centre + y * size, across * size / 2
        near = [(i, j) for j in range(math.floor(y - r), math.floor(y + r) + 1) for i in range(math.floor(x - r), math.floor(x + r) + 1)
                if math.hypot(i + .5 - x, j + .5 - y) <= r] or [(math.floor(x), math.floor(y))]
        for i, j in near:
            if 0 <= j < rows and 0 <= i < wide: blocks[j][i] = colour

    def limb(points, n, across):
        """From the body to its end, thinner on the way, with an eye there that looks around and blinks in its own time."""
        for lit in (0, 1):    # its shadow side, then the rest
            for i, (x, y) in enumerate(points):
                thick = across * (1 - .5 * i / len(points))
                dot(x - .25 * lit, y - .25 * lit, thick * (1 - .35 * lit), SKIN[3 - lit - (lit and i > len(points) * .7)])
        x, y = points[-1]
        dot(x, y, 3.5, SKIN[2])
        if (tick + n * 13) % 41 < 2: dot(x, y, 2.6, SKIN[1]); return
        dot(x, y, 2.8, WHITE)
        at = gaze(tick + n * 5)
        dot(x + .55 * ((at > 0) - (at < 0)), y, 1.3, PUPIL)

    for n, (side, down, long) in enumerate(ARMS):    # behind the body
        x, y, points = side * 11 * math.cos(down), 8.5 * math.sin(down), []
        for i in range(40):
            on = i / 39
            turn = down * .6 + on * 1.1 * math.sin(tick * .23 + n * 1.7 - on * 3.2) - on * on * .9    # the end curls most
            points.append((x, y))
            x, y = x + side * math.cos(turn) * long / 39, y + math.sin(turn) * long / 39
        limb(points, n + 5, 2.1)
    for n, (x, y, bend) in enumerate(STALKS):
        x += 1.1 * math.sin(tick * .16 + n * 1.9)
        y += .6 * math.sin(tick * .21 + n * 2.3)
        root = x * .5
        limb([(root + (x - root) * (i / 39) ** (1 + bend), -7 + (y + 7) * i / 39) for i in range(40)], n, 2.2)

    opened, at, chew = (0 if dying else lids(tick)), gaze(tick), (.6 if dying else 2 + .35 * math.sin(tick * .11))
    for j in range(rows):
        for i in range(wide):
            x, y = (i + .5 - middle) / size, (j + .5 - centre) / size
            if (x / 12) ** 2 + (y / 9) ** 2 > 1: continue
            # light from the upper left, in steps
            colour = SKIN[min(4, int(math.hypot((x + 4) / 12, (y + 4.5) / 9) * 2.9))]
            eye = (x / 7) ** 2 + ((y + 2) / 4.4) ** 2
            if eye <= 1.35: colour = SKIN[3]
            if eye <= 1:
                if abs(y + 2) > 4.4 * opened: colour = SKIN[2] if abs(y + 2) > .6 else SKIN[4]
                else:
                    iris = math.hypot(x - at, y + 2)
                    slit = (abs(x - at) / .95) + (abs(y + 2) / 2.5) ** 2 < 1
                    colour = PUPIL if slit else IRIS if iris < 2.5 else RIM if iris < 3.2 else VEIN if eye > .8 else WHITE
            if abs(x) < 7.5:
                half, line = chew * math.sqrt(1 - (x / 7.5) ** 2), 4.9 - x * x * .022
                if abs(y - line) <= half:
                    # the teeth: points from above, and between them from below
                    upper, lower = y - line + half, line + half - y
                    colour = TOOTH if upper < 2 * abs(x % 2 - 1) or lower < 1.7 * (1 - abs(x % 2 - 1)) else MOUTH
            blocks[j][i] = colour
    if dying: blocks = dies(blocks, dying)
    return [list(zip(blocks[j], blocks[j + 1])) for j in range(0, rows - 1, 2)]


def mix(colour, other, part):
    a, b = bytes.fromhex(colour), bytes.fromhex(other)
    return bytes(round(x + (y - x) * part) for x, y in zip(a, b)).hex()


def dies(blocks, dying):
    """First it flashes red with each blow it took, then it greys and crumbles away, block by block."""
    crumbled = max(0, dying - .35) / .65
    flash = dying < .35 and int(dying * 24) % 2
    out = []
    for j, row in enumerate(blocks):
        out.append([None if c is None or (j * 7919 + i * 104729) % 997 / 997 < crumbled
                    else mix(c, 'ff3020', .55) if flash else mix(c, '4a4038', crumbled * .8) for i, c in enumerate(row)])
    return out


LIFE = 25    # blows it takes
DIES, CHEERS, BOOPS, MARK = 2.4, 4.0, .8, 1.2    # seconds: its death, the party's joy, the next one booping in, a -1


class Fight:
    """Space in the Eye Monster's look: each blow a red -1 (damage) somewhere around it; after LIFE of them it dies, the party gets
    10 EXP each and is glad for a while, and the next one boops in."""

    def __init__(self):
        self.hits, self.marks, self.died, self.born = 0, [], None, None

    def hit(self, now=None):
        now = now or time.time()
        if self.died is not None: return    # it is dying, or already gone
        self.hits += 1
        self.marks.append((random.uniform(.1, .82), random.uniform(.15, .8), now))    # across, down, when
        if self.hits >= LIFE: self.died = now

    def update(self, now):
        self.marks = [m for m in self.marks if now - m[2] < MARK]
        if self.died is not None and now - self.died > DIES + CHEERS: self.hits, self.died, self.born = 0, None, now

    def dying(self, now):
        """0 while it lives; then up to 1 as it dies, and 1 while it is gone."""
        return 0.0 if self.died is None else min(1.0, (now - self.died) / DIES)

    def cheering(self, now):
        """How long the party has been glad, in seconds; None while it isn't."""
        return None if self.died is None or now - self.died < DIES * .6 else now - self.died - DIES * .6

    def scale(self, now):
        """How large it is: from nothing, a little too large, then as it is."""
        if self.died is not None and now - self.died >= DIES: return 0.0
        if self.born is None or now - self.born >= BOOPS: return 1.0
        t = (now - self.born) / BOOPS - 1
        return 1 + 2.7 * t ** 3 + 1.7 * t ** 2    # an ease that overshoots, then settles
