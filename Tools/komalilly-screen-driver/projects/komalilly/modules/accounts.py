# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Signing in to a Komga server, and the pages in Settings."""
from driver.kit import do, rx, step


def send_form(d, host, user, password):
    """Fills in the sign-in form that is shown, and sends it."""
    insecure = d.reveal('^Allow insecure')[1]
    if not insecure: d.stop('no switch called Allow insecure connections')
    if not insecure.target().on('checked'): d.tap('^Allow insecure')
    d.fill('^Server address$', host)
    if not d.reveal('^http://$')[1]: d.tap('^https://$'); d.tap('^http://$', must=False)
    d.fill('^Username$', user); d.fill('^Password$', password, secret=True)
    for label, value in (('^Server address$', host), ('^Username$', user)):    # they may be scrolled off by now
        s, field = d.reveal(label, test=lambda s: s.field(label))
        if not field or field.text != value: d.stop('the form is not as typed', s)
    d.tap('^Sign in$', expect=None)


def to_home(d, host, user, password):
    # whichever part of the form the screen has room for
    here = lambda s: s.field('^(Password|Username|Server address)$')

    def form():
        send_form(d, host, user, password)
        d.until(lambda s: not here(s), 3, 'the form to go')    # what it said about the try before is no answer
        s = d.until(lambda s: not here(s) or s.find(r"Check|wrong|reach|refused|Incorrect|password (is|isn't)"), 30, 'an answer')
        if s is None or here(s): d.stop('the sign-in was not taken', s)
    return d.go(d.main, d.anywhere + [
        ('the sign-in form', here, form),
        ('the welcome page', '^Connect to a server$', lambda: d.tap('^Connect to a server$', expect='^Sign in to Komga$')),
        # in full: "Use another server or account" is on the start-up screen
        ('choosing a look', '^Use “.+”$', lambda: d.tap('^Use “.+”$')),
        # a question of Android's that the test before left open: behind it is the device's home screen
        ('outside the app', lambda s: s.pkg != d.pkg, lambda: do(d, 'start app')),
    ])


@step('sign in')
def sign_in(d, at, user, password):
    """Signs in to a Komga server; nothing to do when the app is past that already."""
    d.reach(at)
    to_home(d, str(at), user, password)


@step('send sign-in form')
def send(d, at, user, password):
    """Fills in the form that is shown, whatever comes of it: for a wrong address or password, or one more server."""
    d.reach(at)
    send_form(d, str(at), user, password)


@step('settings page')
def settings_page(d, name):
    """One of the pages in Settings. On a wide screen it comes beside the list, where its name stays on screen."""
    d.home(); d.tap('^Settings$', i=-1)
    d.tap(rx(name), expect=None)
    d.until(lambda s: False, 1, '')
