# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Starting a download."""
from driver.kit import step


@step('confirm download', needs='test server')
def confirm_download(d, _):
    """Taps Confirm in the question about it. What the device itself asks with the first download is answered too."""
    ask = d.quirk('asks_about_notifications')    # quirks/asks-about-notifications.py (Android 13 and newer)
    d.tap('^Confirm$', expect=lambda s: not s.find('^Confirm$'), secs=20)
    if ask: d.until(lambda s: s.pkg != d.pkg, 5, '')    # it doesn't come when it was answered with no before
    d.go(lambda s: s.pkg == d.pkg, d.anywhere)
