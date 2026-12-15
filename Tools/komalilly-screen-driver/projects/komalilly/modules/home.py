# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Home: which book a row shows first."""
import re
import time

from driver.kit import step

# the titles of Home's rows (each ends the row above it), and the words of the bar at the bottom of a phone
ROW = r'^(Keep reading|On deck|Recently added books|Recently updated series|Recently read books|Recently added series|' \
      r'Recently released books|Up next in this series|UP NEXT IN THIS SERIES)$'
BAR = r'^(Home|Browse|Downloads|Settings)$'


def first_card(s, row):
    """The words on the first card of that row of Home, as shown now; None when the row isn't shown."""
    head = s.find('^' + re.escape(row) + '$')
    if not head: return None
    # under the row's title and not left of it: a tablet's bar along the left side is no card
    under = [n for n in s.nodes if n.label and n.w > 0 and n.h > 0
             and n.box[1] >= head.box[3] - 2 and n.box[0] >= head.box[0] - 10]
    end = min((n.box[1] for n in under if re.search(ROW, n.label) or re.search(BAR, n.label)), default=s.H)
    words = [n for n in under if n.box[3] <= end]
    if not words: return []
    cards = {id(n.target()): n.target() for n in words}.values()
    first = min(cards, key=lambda card: card.box[0])
    return [n.label for n in words if n.inside(first)]


def shown_first(d, row, within):
    """The words of the row's first card, looked at until within seconds are over or the row is there; the row brought
    into view first, with room under its title for the cards."""
    d.home_page()
    s, head = d.reveal('^' + re.escape(row) + '$')
    if head and head.box[3] > s.H * .55:
        lists = sorted((n for n in s.nodes if n.on('scrollable') and n.h > s.H * .25), key=lambda n: -n.w * n.h)
        if lists: d.swipe_in(lists[0].box, True, .3)
    end = time.time() + within
    while True:
        words = first_card(d.still(), row)
        if words or time.time() > end: return words


@step('first in row')
def first_in_row(d, book, row='Keep reading', within=15):
    """The book (its name, as on its card) comes first in that row of Home; looked at again until within is over, as
    Home is told of a change a moment after it."""
    end = time.time() + within
    while True:
        words = shown_first(d, row, 0)
        if words and book in words: return True, ''
        if time.time() > end:
            return False, f'Home has no row {row}' if words is None else f'its first card says {words}'
        time.sleep(2)


@step('not first in row')
def not_first_in_row(d, book, row='Keep reading', within=5):
    """The book isn't the first card of that row, or the row isn't there; looked at after within seconds, which Home
    takes to show a change."""
    time.sleep(within)
    words = shown_first(d, row, 0)
    return not words or book not in words, f'its first card says {words}'
