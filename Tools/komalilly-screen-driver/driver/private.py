# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""What is nobody else's business stays out of all a run writes down: logs, reasons, the names of pictures, what the app
itself logged. Passwords and keys are known by the names of their values, or because a step typed them as a secret; the
rest by what it looks like. A picture shows what was on the screen: a private value in a field that shows it is blacked
out only when a step told so (Dev.cover)."""
import base64
import io
import os
import re

SECRET = re.compile('PASSWORD|SECRET|TOKEN|KEY', re.I)    # values with such a name are never written down
PERSONAL = re.compile('EMAIL|SSID|WIFI_NAME', re.I)    # nor these, though they may be given anywhere
SHORT = 3    # a value of so few letters is in half of all words: hiding it would only spoil the log
HIDDEN = '***'

LOOKS_PRIVATE = [(re.compile(p, re.I), put) for p, put in (
    (r'(input text )\'(?!\*\*\*\')[^\n]*', rf"\1'{HIDDEN}'"),    # what is typed, also when the command was cut off in it
    (r'((?:proxy-)?authorization["\']?\s*[:=]\s*["\']?(?:basic|bearer|digest)?\s*)[^\s"\',;]+', rf'\1{HIDDEN}'),
    (r'(\b(?:basic|bearer) )(?=[^\s"\']*[\d+/=_-])[\w.~+/=-]{12,}', rf'\1{HIDDEN}'),
    (r'((?:set-)?cookie["\']?\s*[:=]\s*)[^\n]+', rf'\1{HIDDEN}'),
    (r'(\bx-(?:api-key|auth-token)["\']?\s*[:=]\s*["\']?)[^\s"\',;]+', rf'\1{HIDDEN}'),
    (r'(://)[^\s/@"\']+@', rf'\1{HIDDEN}@'),    # name:password@server
    (r'([?&;][\w-]*(?:password|passwd|secret|token|api_?key|session)[\w-]*=)[^\s&"\'#]+', rf'\1{HIDDEN}'),
    (r'(["\'][\w-]*(?:password|passwd|secret|token|api_?key)[\w-]*["\']\s*:\s*)(?:"[^"\n]*"|\'[^\'\n]*\')', rf'\1"{HIDDEN}"'),
    (r'(?<![\w.+-])[\w.+-]+@[\w-]+(?:\.[\w-]+)*\.[a-z]{2,}\b', HIDDEN),    # an email address
)]

known = {}    # value -> what stands in its place, as this process came to know them
in_the_test = set()    # plain words that stand in the test files themselves


def written(part):
    """Of a test file. A made-up password that is only words ("nothing", for a sign-in that must fail) is no secret:
    everybody can read it there, and hiding it would take the same words out of the checks' names."""
    if isinstance(part, dict): part = list(part.values())
    if isinstance(part, list):
        for x in part: written(x)
    elif isinstance(part, str) and re.fullmatch(r'[A-Za-z]+(?: [A-Za-z]+)*', part): in_the_test.add(part)


def know(value, instead=HIDDEN):
    """From now on this value is hidden, also in the form it is typed in over adb."""
    if value is None or isinstance(value, (dict, list, tuple, set, bool)): return
    value = str(value)
    if len(value) <= SHORT or value in in_the_test: return
    for form in (value, value.replace('%', '%%').replace(' ', '%s')): known[form] = instead


def know_values(values):
    for name, value in (values or {}).items():
        if SECRET.search(str(name)) or PERSONAL.search(str(name)): know(value)


def know_sign_in(user, password):
    """Of a request to a server: the password, and both together as they are sent."""
    know(password)
    if user: know(base64.b64encode(f'{user}:{password}'.encode()).decode())


def know_serial(serial):
    """A real device's own number, by cable or in the name it has over Wi-Fi. An emulator's says nothing of anybody."""
    if serial.startswith('emulator-') or re.fullmatch(r'[\d.]+:\d+', serial): return
    know(serial, '(serial)')
    if m := re.match(r'adb-([^-]+)-', serial): know(m[1], '(serial)')


def hide(text):
    """The text without them."""
    text = str(text)
    there = {str(v): HIDDEN for k, v in os.environ.items() if len(v) > SHORT and (SECRET.search(k) or PERSONAL.search(k))} | known
    for value in sorted(there, key=len, reverse=True):    # the longest first: one can be a part of another
        if value in text: text = text.replace(value, there[value])
    for looks, put in LOOKS_PRIVATE: text = looks.sub(put, text)
    return text


def is_secret(name, value): return bool(SECRET.search(str(name))) or str(value) in known


def for_others(told):
    """What a device tells the run, as it may be written down. Of the values that steps kept ("save as") the secret ones
    are left out and only named, "not_kept": a test that would go on in the middle without them begins again."""
    if isinstance(told, list): return [for_others(x) for x in told]
    if not isinstance(told, dict): return told
    fit = {k: hide(v) if k in ('why', 'check', 'driver_error') and isinstance(v, str) else for_others(v) for k, v in told.items() if k != 'kept'}
    if 'kept' in told:
        kept = told['kept'] or {}
        fit['kept'] = {k: v for k, v in kept.items() if not is_secret(k, v)}
        if left := [k for k in kept if k not in fit['kept']]: fit['not_kept'] = left
    return fit


class Log(io.TextIOWrapper):
    """A log file; whatever writes to it, also what a module prints or an error says."""

    def __init__(self, path, again=False):
        super().__init__(open(path, 'ab' if again else 'wb'), encoding='utf8', errors='replace', line_buffering=True)

    def write(self, text): return super().write(hide(text))
