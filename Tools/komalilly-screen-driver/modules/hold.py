# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Holding a finger on something, which in most lists chooses it."""
from driver.kit import rx, step

HELD_MS = 900    # Android takes 400 to 500 for a long press; a slow device needs it to be clearly more


@step('hold')
def hold(d, text, then=None, number=1, within=10):
    """Like tap, with the finger kept down. then: what has to come of it. number: which one, -1 the last."""
    which = number - 1 if number > 0 else number
    s, n = d.reveal(rx(text), which)
    if n and n.target().y >= d.keyboard_top(s):    # a key would be held instead
        d.hide_keyboard()
        s, n = d.reveal(rx(text), which)
    if not n: d.stop(f'nothing here is called {text}', s)
    d.guard(s)
    x, y = n.target().x, n.target().y
    d.sh(f'input swipe {x} {y} {x} {y} {HELD_MS}')
    if then and not d.until(rx(then), within, then): d.stop(f'holding {text} did not bring {then}')
