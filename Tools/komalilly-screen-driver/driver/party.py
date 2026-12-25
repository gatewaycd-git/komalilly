# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The party that faces the Eye Monster in watch-out.py: four heads in blocks, who have seen a dungeon or two, and show it: each passes the time in its own way."""

WIDE, HIGH = 16, 8    # characters for each, with a block of room to move on every side; a character is two blocks above each other
COLOURS = dict(F='e8b488', f='c08858', e='181420', m='a04838', k='1c1814',
               S='b8c4d0', W='f4f4f0', d='707c90', G='e8b838', R='d83c34', r='982424',    # steel, white, gold and plumes
               v='b0a8b8', H='885430', B='784824',    # a cowl's shadow, hair and a beard
               P='5858c8', p='343480', Y='f8e060', A='e8e8f0', a='a8a8c0',    # a hat, its star, a white beard
               C='3c7444', c='24482c', M='6c2c30',    # a hood and a scarf
               N='a4a098', D='485468', Z='a06c3c', n='e8dcb8',    # grey hair, a dent, patches, a bandage
               q='c85048', u='b87c60', T='b0845c', o='e07860')    # a scar, tired eyes, stubble, a red nose
HEADS = {'Paladin': """
.....RRR......
....RRrrR.R...
...SSSSdDSd...
..SWSSGGDdSd..
..SWSSGGSSSd..
..GGGGGDGGGG..
..SNNFFFqNSd..
..SFeFFFqeFd..
..SFeFffFeqd..
..SuFFffFFud..
..SNNNNNNNNd..
..SNNNmmNNSd..
..SSdNNNNdSd..
.GSSSDGGSSSSG.""", 'Cleric': """
......WW......
....WWWWWW....
...WWWGGWWv...
..WWWGGGGWWv..
..WWvWGGWWvv..
..WnnrrnnnWv..
..WHBFFFFBHv..
..WFeFFFFeFv..
..WFeFffFeFv..
..WuBFffFBuv..
..WBNBBBBNBv..
..WBNBmWBNBv..
.WWvBNBBNBvWv.
WWWWvBGGBvWWWv""", 'Mage': """
........PPP...
......PPPp.p..
.....PPPPp....
....PPYPZZp...
...PPPPPZZp...
..PPYPPPPPPp..
pPPPPPPPPPPPpp
..NAAFFFFAAN..
..AFeFFFFeFA..
..AFeFooFeFA..
..AuAAooAAuA..
..aAAAAAAAAa..
...aAAAmAAa...
....aAA.Aa....""", 'Rogue': """
.....CCCC.....
...CCCCCCcc...
..CCCCCCZCcc..
..CCckkkZcCc..
.CCckkkkkkcCc.
.CCkHHkkkHkCc.
.CCkkkFFFFkCc.
.CCFkkkFFeFCc.
.CCfkkkfFeFCc.
.CCuFkFfFFqCc.
.CCTTFFFFqTCc.
..CTTTmmmTTc..
..CCMMMMMMCc..
.CCCCMMMMCCCc."""}


# What changes in a face, by its row from the top, 0 first
FACES = {
    'Paladin': {
        'weary': {7: '..SFuFFFquFd..'},    # the lids half down
        'down': {7: '..SFuFFFquFd..', 8: '..SFBFffFBqd..'},
        'firm': {6: '..SFNNFFNNSd..', 11: '..SNNmmmmNSd..'},
        'aside': {7: '..SFFeFFqFed..', 8: '..SFFefffFed..'}},
    'Cleric': {
        'worried': {6: '..WHFBFFBFHv..', 7: '..WBeFFFFeBv..', 11: '..WBNBmBBNBv..'},
        'left': {6: '..WHFBFFBFHv..', 7: '..WeFFFFeFFv..', 8: '..WeFFffeFFv..', 11: '..WBNBmBBNBv..'},
        'right': {6: '..WHFBFFBFHv..', 7: '..WFFeFFFFev..', 8: '..WFFeffFFev..', 11: '..WBNBBmBNBv..'},
        'kind': {7: '..WFBFFFFBFv..', 8: '..WBFBffBFBv..', 9: '..WoBFffFBov..', 11: '..WBmWmWWmBv..'}},
    'Mage': {
        'mumbles': {12: '...aAAmmAAa...'},
        'crossed': {8: '..AFFeFFeFFA..', 9: '..AFFeooeFFA..'},
        'apart': {8: '..AeFFFFFFeA..', 9: '..AeFFooFFeA..', 12: '...aAAmmAAa...'},
        'knows': {3: '....PPWPZZp...', 5: '..PPWPPPPPPp..', 7: '..AAAFFFFAAA..', 8: '..AFWFFFFWFA..', 12: '...aAmmmmAa...'}},
    'Rogue': {
        'narrow': {7: '.CCFkkkFHHFCc.'},
        'left': {7: '.CCFkkkFeFFCc.', 8: '.CCfkkkfeFFCc.'},
        'soft': {7: '.CCFkkkFeFFCc.', 8: '.CCfkkkfeFFCc.', 10: '.CCTTFFFmqTCc.', 11: '..CTTmmmTTTc..'}}}
# How a head moves: (to the right, down) by a block, each place for two moments, over and over
MOVES = {'breathes': ((0, 0), (0, 0), (0, 0), (0, 1), (0, 1), (0, 1)), 'sinks': ((0, 1),), 'stands tall': ((0, 0), (0, -1), (0, -1), (0, -1), (0, -1), (0, -1)),
         'trembles': ((0, 0), (1, 0)), 'leans left': ((-1, 0), (-1, 0), (-1, 1)), 'leans right': ((1, 0), (1, 0), (1, 1)), 'sways': ((-1, 0), (0, -1), (1, 0), (0, -1)),
         'wobbles': ((-1, 0), (0, 1), (1, 0), (0, 1)), 'nods': ((0, 0), (0, 1), (0, -1), (0, 1), (0, 0), (0, 0)), 'hops': ((0, 0), (0, -1)),
         'lurks': ((0, 1), (0, 1), (0, 1), (-1, 1), (-1, 1), (0, 1), (1, 1), (1, 1)), 'hat': ((0, 1), (-1, 1), (1, 1))}
# How each passes the time: (its face, None for the usual one; for how long; its move), over and over
MOODS = {
    'Paladin': (('weary', 16, 'breathes'), ('aside', 7, 'leans right'), ('weary', 6, 'breathes'), ('down', 8, 'sinks'), ('weary', 2, 'breathes'),
                ('firm', 20, 'stands tall')),    # resigned, but strong
    'Cleric': (('worried', 8, 'trembles'), ('left', 5, 'leans left'), ('right', 5, 'leans right'), ('left', 3, 'leans left'), ('worried', 6, 'trembles'),
               ('kind', 20, 'sways'), (None, 6, 'nods')),    # unsure, but means well
    'Mage': (('mumbles', 8, 'wobbles'), ('crossed', 8, 'wobbles'), ('apart', 6, 'leans right'), ('mumbles', 8, 'hat'), (None, 3, 'hops'),
             ('knows', 18, 'nods')),    # bumbling, but wise
    'Rogue': ((None, 16, 'lurks'), ('narrow', 6, 'lurks'), ('narrow', 8, 'breathes'), ('left', 6, 'leans left'), ('soft', 14, 'nods'),
              ('narrow', 12, 'stands tall'))}    # keeps to the dark, and watches over the others
# What flutters, by its row from the top, half of the time
FLUTTERS = {'Paladin': {0: '....RRR.......', 1: '...RRrrRR.....'}, 'Mage': {0: '.......PPP....', 1: '......PPPpp...'}}
SHADOW = dict(F='6a4a3c', f='4c3428', T='4a362c', u='503628', q='70302c', m='42201e', M='3c1c20', H='38241a', e='f0f0b0')


def mood(name, tick):
    """Its face, its move, and for how long already."""
    at = (tick + 19 * list(HEADS).index(name)) % sum(long for _, long, _ in MOODS[name])
    for face, long, move in MOODS[name]:
        if at < long: return face, move, at
        at -= long


# How each looks when an Eye Monster is beaten
HAPPY = {'Paladin': 'firm', 'Cleric': 'kind', 'Mage': 'knows', 'Rogue': 'soft'}


def head(name, tick, happy=False):
    """Its rows of characters at a moment, each (colour of its upper block, of its lower block); None where there is nothing.
    happy: an Eye Monster was just beaten, and everyone hops."""
    face, move, since = (HAPPY[name], 'hops', tick + list(HEADS).index(name)) if happy else mood(name, tick)
    number = list(HEADS).index(name)
    changed = (FLUTTERS.get(name, {}) if (tick + number) // 3 % 2 else {}) | FACES[name].get(face, {})
    if face == 'mumbles' and since % 4 < 2: changed = {j: row for j, row in changed.items() if j < 2}    # its mouth goes
    rows = [changed.get(j, row) for j, row in enumerate(HEADS[name].split())]
    if (tick + 17 * number) % 43 < 2:    # it blinks
        rows = [''.join(c if c != 'e' else 'F' if rows[(j + 1) % len(rows)][i] == 'e' else 'B' for i, c in enumerate(row)) for j, row in enumerate(rows)]
    if move == 'hat': rows = ['.' * len(rows[0])] * 2 + rows[:7] + rows[9:]    # it slips over the eyes
    colours = COLOURS | (SHADOW if move == 'lurks' else {})
    if face == 'kind' and since // 2 % 2: colours |= dict(G='fff4a8', W='fffce0')    # the sign on the cowl lights up
    if face == 'knows' and since // 2 % 2: colours |= dict(Y='ffffff')    # so do the stars
    right, down = MOVES[move][since // 2 % len(MOVES[move])]
    blocks = [[None] * WIDE for _ in range(HIGH * 2)]
    for j, row in enumerate(rows):
        for i, c in enumerate(row): blocks[j + 1 + down][i + 1 + right] = colours.get(c)
    return [list(zip(*blocks[j:j + 2])) for j in range(0, len(blocks), 2)]
