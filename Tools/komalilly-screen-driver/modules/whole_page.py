# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""A page that is longer than the screen. "do not see" and "wait until gone" only look at what is shown just now; what
was scrolled off isn't gone."""
import time

from driver.kit import Stuck, rx, step


@step('nowhere')
def nowhere(d, texts, within=10):
    """None of it on the whole page, scrolled from one end to the other. Looked through again until then."""
    texts = texts if isinstance(texts, list) else [texts]
    first = lambda s: next((n for t in texts if (n := s.find(rx(t)))), None)
    end = time.time() + within
    confirmed = False    # that something is there is only believed the second time
    while True:
        began = time.time()
        s, found = d.reveal(None, test=first)
        if s.pkg != d.pkg: raise Stuck(f'the app is not in front, {s.pkg} is')
        if not s.labels(): raise Stuck('there are no words on this page: check for something that is there instead')
        if not found: return True, ''
        if began > end and confirmed: return False, f'there: {found.label}'
        confirmed = began > end
        d.pause(1)
