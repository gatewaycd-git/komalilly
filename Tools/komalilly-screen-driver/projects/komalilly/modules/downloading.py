# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Starting a download."""
from driver.kit import step


@step('confirm download', needs='test server')
def confirm_download(d, _):
    """Taps Confirm in the question about it. With the first download a new Android asks whether the app may show
    notifications, over whatever is shown: that is answered too."""
    ask = 'POST_NOTIFICATIONS: granted=false' in d.sh(f'dumpsys package {d.pkg}')
    d.tap('^Confirm$', expect=lambda s: not s.find('^Confirm$'), secs=20)
    if ask: d.until(lambda s: s.pkg != d.pkg, 5, '')    # it doesn't come when it was answered with no before
    d.go(lambda s: s.pkg == d.pkg, d.anywhere)
