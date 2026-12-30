# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Servers on this computer with a sign-in page in front, as Authelia, Authentik and the like put in front of a Komga
(19 Dec, integration-test review item 2). Two of them lead nowhere; the third lets whoever signs in on its page through to
the test Komga (27 Dec). They live as long as the run and need nothing outside this computer."""
import http.client
import http.server
import threading
import time
import urllib.parse

from driver.kit import free_port, step

KINDS = ('sends to its page', 'answers 401 with a page')
PAGE = (b'<!DOCTYPE html><html><head><title>Sign in - Example SSO</title></head><body><form method="post">'
        b'<input name="username"><input name="password" type="password"><button>Sign in</button></form></body></html>')
running = {}    # kind: its port
services = {}    # address of a server behind a sign-in service: its two parts


def handler(kind):
    class SignInPage(http.server.BaseHTTPRequestHandler):
        def answer(self, status, body=b'', where=None):
            self.send_response(status)
            if where: self.send_header('Location', where)
            if body: self.send_header('Content-Type', 'text/html; charset=utf-8')
            self.send_header('Content-Length', str(len(body)))
            self.end_headers()
            if self.command != 'HEAD': self.wfile.write(body)

        def do_GET(self):
            if kind == 'answers 401 with a page': return self.answer(401, PAGE)
            if self.path.startswith('/sso/login'): return self.answer(200, PAGE)
            self.answer(302, where=f'/sso/login?rd={self.path}')

        do_POST = do_HEAD = do_PUT = do_DELETE = do_GET

        def log_message(self, *args): pass
    return SignInPage


@step('sign-in page server')
def sign_in_page_server(d, kind):
    """A server whose every address is behind a sign-in page: one that "sends to its page" (302 to /sso/login), or one
    that "answers 401 with a page" (as Authelia does a program). Gives its address, 127.0.0.1:port, for "save as"."""
    if kind not in KINDS: d.stop(f'no such sign-in page: {kind} (one of {", ".join(KINDS)})')
    if kind not in running:
        server = http.server.ThreadingHTTPServer(('127.0.0.1', free_port()), handler(kind))
        threading.Thread(target=server.serve_forever, daemon=True).start()
        running[kind] = server.server_address[1]
    return f'127.0.0.1:{running[kind]}'


class Gate(http.server.BaseHTTPRequestHandler):
    """Before a real Komga: past it only with its cookie, which its page, at another address, gives for an account."""
    def answer(self, status, body=b'', where=None, cookie=None):
        self.send_response(status)
        if where: self.send_header('Location', where)
        if cookie: self.send_header('Set-Cookie', f'{cookie}; Path=/; HttpOnly; Max-Age=3600')
        self.send_header('Content-Type', 'text/html; charset=utf-8'); self.send_header('Content-Length', str(len(body)))
        self.end_headers(); self.wfile.write(body)

    def has(self, cookie): return cookie in self.headers.get('Cookie', '').split('; ')

    def any(self):
        body = self.rfile.read(int(self.headers.get('Content-Length') or 0)); gate = self.server
        if gate.is_page:
            if self.command == 'POST':
                given = {k: v[0] for k, v in urllib.parse.parse_qs(body.decode()).items()}
                if (given.get('username'), given.get('password')) != gate.account: return self.answer(200, GATE_PAGE % b'Wrong account. ')
                gate.knows = True; return self.answer(302, where=f'{gate.server_at}/callback', cookie='portal=yes')
            if self.has('portal=yes') and gate.knows: return self.answer(302, where=f'{gate.server_at}/callback')
            return self.answer(200, GATE_PAGE % b'')
        if self.path == '/callback':
            # the first time as Authentik does when its page was open for too long: an error with no page
            if not gate.was_late: gate.was_late = True; return self.answer(400)
            return self.answer(302, where='/', cookie=f'gate={gate.session}')
        # whoever isn't signed in gets a new, empty session, as from Authelia and Authentik
        if not self.has(f'gate={gate.session}'): return self.answer(302, where=f'{gate.page_at}/login', cookie='gate=empty')
        komga = http.client.HTTPConnection(gate.komga, timeout=60)
        komga.request(self.command, self.path, body or None, {k: v for k, v in self.headers.items() if k.lower() not in ('connection', 'accept-encoding')})
        r = komga.getresponse(); self.send_response(r.status)
        for k, v in r.getheaders():
            if k.lower() not in ('connection', 'transfer-encoding'): self.send_header(k, v)
        self.end_headers()
        while part := r.read1(65536): self.wfile.write(part); self.wfile.flush()

    do_GET = do_POST = do_HEAD = do_PUT = do_PATCH = do_DELETE = any
    def log_message(self, *args): pass


GATE_PAGE = (b'<!DOCTYPE html><html><head><title>Sign in</title><meta name="viewport" content="width=device-width"></head><body>'
             b'<h1>Example SSO</h1><p>%s</p><form method="post"><p><input name="username"><p><input name="password" type="password">'
             b'<p><button>Let me in</button></form></body></html>')


@step('sign-in service')
def sign_in_service(d, komga, user, password):
    """A sign-in service before the Komga at this address (host:port): its page, at an address of its own, lets this made-up
    account in. The first way back from it fails, so the app has to start over by itself. Gives the address of the server behind it, 127.0.0.1:port, for "save as"."""
    server, page = (http.server.ThreadingHTTPServer(('127.0.0.1', free_port()), Gate) for _ in range(2))
    at, page_at = (f'http://127.0.0.1:{s.server_address[1]}' for s in (server, page))
    for s in (server, page): s.is_page, s.server_at, s.page_at, s.komga, s.account = s is page, at, page_at, str(komga), (str(user), str(password))
    server.was_late, server.session, page.knows = False, 1, True; services[at.removeprefix('http://')] = server, page
    for s in (server, page): threading.Thread(target=s.serve_forever, daemon=True).start()
    d.reach(page_at.removeprefix('http://'))
    return at.removeprefix('http://')


@step('service session runs out')
def service_session_runs_out(d, address, everywhere=False):
    """The session the stand-in service gave for the server at this address is over; its own cookies still get a new one,
    unless "everywhere", when only signing in on its page helps."""
    server, page = services[str(address)]; server.session += 1; page.knows = not everywhere


@step('sign in on the page')
def sign_in_on_the_page(d, user, password):
    """The stand-in service's page is shown: fills in its two fields and sends them."""
    # by its heading and the Tab key: what an older Android tells of a page that came again lacks its fields (27 Dec)
    heading = d.until(lambda s: s.find('^Example SSO$'), 30, "the service's page") and d.still().find('^Example SSO$')
    if not heading: d.stop("the service's page did not come")
    d.touch(heading.x, heading.y); time.sleep(1)
    for value in (user, password):
        d.sh('input keyevent 61'); time.sleep(.5)
        d.sh(f"input text '{value}'"); time.sleep(.5)
    d.sh('input keyevent 66')    # Enter sends the form
