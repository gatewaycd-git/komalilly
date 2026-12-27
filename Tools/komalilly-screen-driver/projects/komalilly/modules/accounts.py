# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Signing in to a Komga server, and the pages in Settings."""
from driver.kit import do, rx, step, web


def send_form(d, host, user, password, keep, secure=False):
    """Fills in the sign-in form that is shown, and sends it. secure: to https://, with insecure connections off."""
    insecure = d.reveal('^Allow insecure')[1]
    if not insecure: d.stop('no switch called Allow insecure connections')
    if bool(insecure.target().on('checked')) == secure: d.tap('^Allow insecure')
    d.fill('^Server address$', host)
    if not secure and not d.reveal('^http://$')[1]: d.tap('^https://$'); d.tap('^http://$', must=False)
    # the "Password" tab, while the form is on the API key one (a server signed in to with a key)
    if d.reveal('^API key$', test=lambda s: s.field('^API key$'))[1]: d.tap('^Password$')
    d.fill('^Username$', user); d.fill('^Password$', password, secret=True)
    box = '^Keep me signed in on this device$'
    if not d.reveal(box)[1]: d.stop('no box to agree to being kept signed in')
    if bool(d.look().find(box).target().on('checked')) != keep: d.tap(box)
    for label, value in (('^Server address$', host), ('^Username$', user)):    # they may be scrolled off by now
        s, field = d.reveal(label, test=lambda s: s.field(label))
        if not field or field.text != value: d.stop('the form is not as typed', s)
    d.tap('^Sign in$', expect=None)


def to_home(d, host, user, password, keep, send=None):
    """send: fills in and sends the form itself (signing in with a key); by default the username and password."""
    # whichever part of the form the screen has room for
    here = lambda s: s.field('^(Password|Username|Server address|API key)$')

    def form():
        if send: send()
        else: send_form(d, host, user, password, keep)
        d.until(lambda s: not here(s), 3, 'the form to go')    # what it said about the try before is no answer
        s = d.until(lambda s: not here(s) or s.find(r"Check|wrong|reach|refused|password (is|isn't)|accept this API key"), 30, 'an answer')
        if s is None or here(s): d.stop('the sign-in was not taken', s)
    return d.go(d.main, d.anywhere + [
        ('the sign-in form', here, form),
        ('the welcome page', '^Connect to a server$', lambda: d.tap('^Connect to a server$', expect='^Sign in to Komga$')),
        # in full: "Use another server or account" is on the start-up screen
        ('choosing a look', '^Use “.+”$', lambda: d.tap('^Use “.+”$')),
        # the folder picker a test before left open, over the app: starting the app only brings it back (19 Dec)
        ("the device's folder picker", lambda s: 'documentsui' in s.pkg, d.back),
        # a question of Android's that the test before left open: behind it is the device's home screen
        ('outside the app', lambda s: s.pkg != d.pkg, lambda: do(d, 'start app')),
    ])


@step('sign in')
def sign_in(d, at, user, password, keep=True):
    """Signs in to a Komga server; nothing to do when the app is past that already. "keep": also for the next start."""
    d.reach(at)
    to_home(d, str(at), user, password, keep)


@step('send sign-in form')
def send(d, at, user, password, keep=True, secure=False):
    """Fills in the form that is shown, whatever comes of it: for a wrong address or password, or one more server.
    secure: to https:// (insecure connections off)."""
    d.reach(at)
    send_form(d, str(at), user, password, keep, secure)


# API keys this run made, by key: their ids on the server, to delete them again
made_keys = {}


@step('api key', needs='test server')
def api_key(d, server, user, password):
    """Makes a new API key on the test server, as Komga's web page does, for the account given. Keep it with "save as";
    "delete api key" takes it away again."""
    keys, name = f'{server}/api/v2/users/me/api-keys', f'Screen driver {d.out.name if hasattr(d.out, "name") else d.out}'
    # Komga refuses a second key of the same name: a test that was cut off left its own there
    for old in web(d, keys, user=user, password=password):
        if old['comment'] == name: web(d, f"{keys}/{old['id']}", method='DELETE', user=user, password=password)
    made = web(d, keys, method='POST', user=user, password=password, send={'comment': name})
    made_keys[made['key']] = made['id']
    return made['key']


@step('delete api key', needs='test server')
def delete_api_key(d, key, server, user, password):
    """Deletes on the test server an API key "api key" made, as if its owner had in Komga's web page."""
    if key not in made_keys: return    # none was made: the test stopped before that
    web(d, f'{server}/api/v2/users/me/api-keys/{made_keys.pop(key)}', method='DELETE', user=user, password=password)


@step('sign in with key')
def sign_in_with_key(d, at, key, keep=True):
    """Signs in to a Komga server with an API key; nothing to do when the app is past that already."""
    d.reach(at)
    to_home(d, str(at), None, None, keep, send=lambda: key_form(d, str(at), key, keep))


@step('send key form')
def send_key_form(d, at, key, keep=True):
    """Fills in the sign-in form with an API key instead of a username and password, and sends it, whatever comes of it."""
    d.reach(at)
    key_form(d, str(at), key, keep)


@step('fill service token')
def fill_service_token(d, service, id, secret):
    """Under Advanced on the sign-in form that is shown: Cloudflare Access chosen, and the two parts of its token."""
    box = '^Sign-in service in front of the server$'
    if not d.reveal(box)[1]:
        d.tap('^Advanced$', expect=None)    # on a low screen, what it opens is below the edge
        if not d.reveal(box)[1]: d.stop('Advanced shows no sign-in service to choose')
    if not d.reveal('^Client ID$', test=lambda s: s.field('^Client ID$'))[1]:
        # on a low screen the fields come below its edge
        d.tap(box); d.tap(rx(service), i=-1, expect=None)
        if not d.reveal('^Client ID$', test=lambda s: s.field('^Client ID$'))[1]: d.stop('no field for the Client ID')
    d.cover(id)    # this field shows what is typed
    d.fill('^Client ID$', str(id)); d.fill('^Client Secret$', str(secret), secret=True)


def key_form(d, host, key, keep):
    insecure = d.reveal('^Allow insecure')[1]
    if not insecure: d.stop('no switch called Allow insecure connections')
    if not insecure.target().on('checked'): d.tap('^Allow insecure')
    d.fill('^Server address$', host)
    # the "API key" tab, while the form is on the other one (its fields have a username)
    if d.reveal('^Username$', test=lambda s: s.field('^Username$'))[1]: d.tap('^API key$')
    if not d.reveal('^API key$', test=lambda s: s.field('^API key$'))[1]: d.stop('no field for an API key on the form')
    d.fill('^API key$', key, secret=True)
    box = '^Keep me signed in on this device$'
    if not d.reveal(box)[1]: d.stop('no box to agree to being kept signed in')
    if bool(d.look().find(box).target().on('checked')) != keep: d.tap(box)
    s, field = d.reveal('^Server address$', test=lambda s: s.field('^Server address$'))
    if not field or field.text != host: d.stop('the form is not as typed', s)
    d.tap('^Sign in$', expect=None)


@step('settings page')
def settings_page(d, text):
    """One of the pages in Settings. On a wide screen it comes beside the list, where its name stays on screen."""
    d.home(); d.tap('^Settings$', i=-1)
    d.tap(rx(text), expect=None)
    d.until(lambda s: False, 1, '')
