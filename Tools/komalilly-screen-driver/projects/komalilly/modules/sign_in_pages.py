# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Servers on this computer with a sign-in page in front, as Authelia, Authentik and the like put in front of a Komga
(19 Dec, integration-test review item 2). The app can't get past them, and says so. They live as long as the run and
need nothing outside this computer (the real Komga behind Caddy is work/komga-proxy, for the computer's tests)."""
import http.server
import threading

from driver.kit import step

KINDS = ('sends to its page', 'answers 401 with a page')
PAGE = (b'<!DOCTYPE html><html><head><title>Sign in - Example SSO</title></head><body><form method="post">'
        b'<input name="username"><input name="password" type="password"><button>Sign in</button></form></body></html>')
running = {}    # kind: its port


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
        server = http.server.ThreadingHTTPServer(('127.0.0.1', 0), handler(kind))
        threading.Thread(target=server.serve_forever, daemon=True).start()
        running[kind] = server.server_address[1]
    return f'127.0.0.1:{running[kind]}'
