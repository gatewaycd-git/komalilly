# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The status button (the "bud"), and the card it opens."""
import re
import time

from driver.kit import Stuck, rx, step


def card_of(d):
    """The labels on the bud's card."""
    # just after a start the app can still say "Waiting for the server", where there is no bud yet
    d.until("^What.s happening", 30, 'the bud')
    d.tap("^What.s happening", expect=None)
    d.until(lambda s: s.labels(), 5, 'the card')
    return d.still().labels()


@step('open bud')
def open_bud(d, _):
    d.until(lambda s: not s.find('^Details$'), 20, '')    # its message is over
    return card_of(d)


@step('bud says')
def bud_says(d, text, within=0):
    return bud(d, lambda card: any(re.search(rx(text), x) for x in card), within)


@step('bud does not say')
def bud_does_not_say(d, text, within=0):
    return bud(d, lambda card: not any(re.search(rx(text), x) for x in card), within)


def bud(d, test, within):
    """Opens the bud's card until what it says fits; the card is closed again. No is only believed the second time."""
    end = time.time() + within
    confirmed = False
    while True:
        card = open_bud(d, None)
        if not card: raise Stuck("the bud's card has no words")
        if test(card): d.back(); return True, ''
        if time.time() > end and confirmed: return False, f'it says {card}'    # left open, for the picture
        confirmed = time.time() > end
        d.back()
        d.pause(2)
