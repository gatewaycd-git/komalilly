# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The beholder that idles in watch-out.py: it hovers, looks around, blinks and waves its eyestalks."""
import math

TALL, SMALL = 14, 7    # the rows each size takes
BODY = r'''
       _.-~"""""""""""~-._
    .-'    .---------.    '-.
   /     .'           '.     \
  |     (               )     |
  |      '.           .'      |
   \       '---------'       /
   |  .___________________.  |
    \  \/\/\/\/\V/\/\/\/\/  /
     '-. '-/\/\/V\/\/\-' .-'
       '~-...._______....-~'
'''.strip('\n').split('\n')
SMALL_BODY = r'''
     .-~"""""""""~-.
   /   (           )   \
  |     '---------'     |
   \   \/\/\/V\/\/\/   /
    '~-...._____....-~'
'''.strip('\n').split('\n')
LOOKS_AT = (0, 0, 3, 3, -3, 0, -2, -3, 0, 2, 0, 1, -3)    # places to the right of straight on, one after another


def gaze(tick):
    """Where it looks: a while at each place, and over to the next one step by step."""
    n, since = divmod(tick, 12)
    before, to = LOOKS_AT[(n - 1) % len(LOOKS_AT)], LOOKS_AT[n % len(LOOKS_AT)]
    return before + max(-since - 1, min(since + 1, to - before))


def picture(tick, high):
    """Rows of (character, colour) at a moment; tick goes up by one about five times a second."""
    tall = high >= TALL
    body, stalk = (BODY, 3) if tall else (SMALL_BODY, 2)
    middle = 16 if tall else 13
    rows = [[(' ', None)] * 35 for _ in range(TALL if tall else SMALL)]
    down = round(.5 + .5 * math.sin(tick * .22)) if tall else 0    # it hovers

    def put(x, y, text, colour):
        for i, c in enumerate(text):
            if 0 <= y + down < len(rows) and 0 <= x + i < 35: rows[y + down][x + i] = (c, colour)

    # the eyestalks, each in its own time
    for i, (root, tip) in enumerate(((10, 5), (13, 10), (16, 16), (19, 22), (22, 27)) if tall else ((9, 5), (13, 13), (17, 21))):
        tip += round(1.4 * math.sin(tick * .17 + i * 1.9))
        for y in range(1, stalk):
            x = round(tip + (root - tip) * y / stalk)
            put(x, y, '|' if abs(root - tip) < 2 else '\\' if root > tip else '/', 'own 4')
        put(tip, 0, '-' if (tick + i * 13) % 41 < 2 else 'o' if i % 2 else 'O', 'yellow')
    for y, line in enumerate(body, stalk):
        for x, c in enumerate(line):
            if c != ' ': put(x, y, c, None if c in '/\\V' and y >= stalk + (7 if tall else 3) and 5 < x < len(line) - 3 else 'own 4')
    # the great eye, closed for a moment now and then, sometimes twice
    shut = tick % 47 < 2 or tick % 141 in (4, 5)
    at = middle + gaze(tick)
    if tall:
        if shut: put(middle - 7, stalk + 3, '~' * 15, 'own 4')
        else:
            put(at - 1, stalk + 2, '.-.', 'green')
            put(at - 2, stalk + 3, '( ', 'green'); put(at, stalk + 3, '@', 'bold'); put(at + 2, stalk + 3, ')', 'green')
            put(at - 1, stalk + 4, "'-'", 'green')
    elif shut: put(middle - 5, stalk + 1, '~' * 11, 'own 4')
    else: put(at - 1, stalk + 1, '(', 'green'); put(at, stalk + 1, '@', 'bold'); put(at + 1, stalk + 1, ')', 'green')
    return rows
