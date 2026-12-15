# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Home: the book its Continue reading card at the top offers."""
import time

from driver.kit import step

HEAD = '^CONTINUE READING$'


def offered(s):
    """The book the Continue reading card offers, as shown now; None when Home has no such card."""
    head = s.find(HEAD)
    if not head: return None
    # its title comes right after the card's heading
    after = [n for n in s.nodes[s.nodes.index(head) + 1:] if n.label and n.w > 0 and n.h > 0]
    return after[0].label if after else None


def look(d):
    d.home_page()
    s, _ = d.reveal(HEAD)
    return offered(s)


@step('continue reading is')
def continue_reading_is(d, book, within=15):
    """Home's Continue reading card offers the book (its name, as on the card); looked at again until within is over,
    as Home is told of a change a moment after it."""
    end = time.time() + within
    while True:
        now = look(d)
        if now == book: return True, ''
        if time.time() > end: return False, 'Home has no Continue reading card' if now is None else f'it offers {now}'
        time.sleep(2)


@step('continue reading is not')
def continue_reading_is_not(d, book, within=5):
    """Home's Continue reading card doesn't offer the book, or there is none; looked at after within seconds, which Home
    takes to show a change."""
    time.sleep(within)
    now = look(d)
    return now != book, f'it offers {now}'
