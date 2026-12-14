# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""The app is made to crash, to see what it shows then."""
import time

from driver.kit import step


@step('crash app')
def crash_app(d, _=True):
    """Android makes the app crash, as a fault in it would. This one was asked for, so it isn't held against the app;
    any other after it is."""
    d.meant_to_run = False
    with d.crash_wanted():
        d.sh(f'am crash {d.pkg}')
        came = False
        for _ in range(20):
            came = bool(d.crashes())
            if came: break
            time.sleep(0.5)
        time.sleep(1)    # what else the log has to say of it
    if not came: d.stop('the app could not be made to crash')
    d.meant_to_run = True
