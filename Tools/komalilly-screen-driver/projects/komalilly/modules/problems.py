# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Settings > Advanced > Problems: the faults the app noted."""
from driver.kit import do, rx, step


@step('clear problems')
def clear_problems(d, _=True):
    """Empties the list, so that a test counts only its own faults: those of a test before, or of a try that stopped
    before it cleared them, stay in it. Nothing when it is empty already."""
    do(d, 'settings page', 'Advanced')
    d.tap('^Problems$', expect=rx('~nothing is sent'))
    if not d.still().find('^Clear the list$'): return
    d.tap('^Clear the list$', expect=rx('~Nothing else changes'))
    d.tap('^Clear the list$', i=-1, expect='^Nothing has gone wrong.$')
