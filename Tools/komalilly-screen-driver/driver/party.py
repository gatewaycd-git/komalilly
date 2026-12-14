# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The party that faces the beholder in watch-out.py: four heads in blocks, who have seen a dungeon or two, and blink now and then."""

WIDE, HIGH = 14, 7    # characters for each; every character is two blocks above each other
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


def head(name, tick):
    """Its rows of characters at a moment, each (colour of its upper block, of its lower block); None where there is nothing."""
    blinks = (tick + 17 * list(HEADS).index(name)) % 59 < 2
    rows = HEADS[name].split()
    if blinks: rows = [''.join('B' if c == 'e' and rows[j - 1][i] == 'e' else 'F' if c == 'e' else c for i, c in enumerate(row)) for j, row in enumerate(rows)]
    rows = [[COLOURS.get(c) for c in row] for row in rows]
    return [list(zip(*rows[j:j + 2])) for j in range(0, len(rows), 2)]
