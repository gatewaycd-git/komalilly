# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The party that faces the beholder in watch-out.py: four heads in blocks, that blink now and then."""

WIDE, HIGH = 14, 7    # characters for each; every character is two blocks above each other
COLOURS = dict(F='e8b488', f='c08858', e='181420', m='a04838', k='1c1814',
               S='b8c4d0', W='f4f4f0', d='707c90', G='e8b838', R='d83c34', r='982424',    # steel, white, gold and plumes
               v='b0a8b8', H='885430', B='784824',    # a cowl's shadow, hair and a beard
               P='5858c8', p='343480', Y='f8e060', A='e8e8f0', a='a8a8c0',    # a hat, its star, a white beard
               C='3c7444', c='24482c', M='2c2c34')    # a hood and a mask
HEADS = {'Paladin': """
.....RRRR.....
....RRrrRR....
...SSSSSSSd...
..SWSSGGSSSd..
..SWSSGGSSSd..
..GGGGGGGGGG..
..SSFFFFFFSd..
..SFeFFFFeFd..
..SFFFffFFFd..
..SSFFffFFSd..
..SSFmmmmFSd..
...SSFFFFSd...
..SSdSSSSdSd..
.GSSSSGGSSSSG.""", 'Cleric': """
......WW......
....WWWWWW....
...WWWGGWWv...
..WWWGGGGWWv..
..WWWWGGWWWv..
..WWHHHHHHWv..
..WHFFFFFFHv..
..WFeFFFFeFv..
..WFFFffFFFv..
..WBBFffFBBv..
..WBBBmmBBBv..
..WvBBBBBBvv..
.WWWvBBBBvWWv.
WWWWWvGGvWWWWv""", 'Mage': """
........PPP...
......PPPp.P..
.....PPPPp....
....PPYPPPp...
...PPPPPPPp...
..PPPPPYPPPp..
pPPPPPPPPPPPPp
..AFFFFFFFFA..
..AFeFFFFeFA..
..AFFFffFFFA..
..AAAAffAAAA..
..aAAAmmAAAa..
...aAAAAAAa...
....aAAAAa....""", 'Rogue': """
.....CCCC.....
...CCCCCCcc...
..CCCCCCCCcc..
..CCckkkkcCc..
.CCckkkkkkcCc.
.CCkHHkkkkkCc.
.CCkFFFFFFkCc.
.CCFeFFFFeFCc.
.CCfFFffFFfCc.
.CCMMMMMMMMCc.
.CCMMMMMMMMCc.
..CCMMMMMMCc..
..CCcMMMMcCc..
.CCCCcMMcCCCc."""}


def head(name, tick):
    """Its rows of characters at a moment, each (colour of its upper block, of its lower block); None where there is nothing."""
    blinks = (tick + 17 * list(HEADS).index(name)) % 59 < 2
    rows = [[COLOURS.get('f' if c == 'e' and blinks else c) for c in row] for row in HEADS[name].split()]
    return [list(zip(*rows[j:j + 2])) for j in range(0, len(rows), 2)]
