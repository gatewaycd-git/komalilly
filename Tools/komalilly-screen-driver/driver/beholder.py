# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The beholder that idles in watch-out.py, in blocks: it hovers, looks around, blinks, and moves its eyestalks and its
little tentacles, which have eyes too. Each character is two blocks above each other."""
import math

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


def picture(tick, wide, high):
    """Rows of characters at a moment, as large as fits into wide x high, each (colour of its upper block, of its lower
    block); None where there is nothing. tick goes up by one about five times a second."""
    rows = high * 2
    size = min(rows / TALL, wide / WIDE)    # blocks for each of the measures below
    blocks = [[None] * wide for _ in range(rows)]
    middle, centre = wide / 2, rows / 2 + (1.9 + .8 * math.sin(tick * .2)) * size    # it hovers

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

    opened, at, chew = lids(tick), gaze(tick), 2 + .35 * math.sin(tick * .11)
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
    return [list(zip(blocks[j], blocks[j + 1])) for j in range(0, rows, 2)]
