# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""HTTPS servers on this computer with a bad certificate, for the app's words about them (19 Dec). They answer every
request with nothing, live as long as the run, and need nothing outside this computer."""
import datetime
import http.server
import ssl
import tempfile
import threading
from pathlib import Path

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.x509.oid import NameOID

from driver.kit import free_port, step

KINDS = ('expired', 'wrong name', 'self-signed')
EXPIRED_ON = datetime.datetime(2026, 3, 14, 12, tzinfo=datetime.timezone.utc)    # the tests look for 2026-03-14
running = {}    # kind: its port


def certificate(kind):
    """A certificate of [kind] and its key, in PEM."""
    key = ec.generate_private_key(ec.SECP256R1())
    now = datetime.datetime.now(datetime.timezone.utc)
    start, end = now - datetime.timedelta(days=1), now + datetime.timedelta(days=30)
    names = [x509.DNSName('localhost'), x509.IPAddress(__import__('ipaddress').ip_address('127.0.0.1'))]
    if kind == 'expired': start, end = EXPIRED_ON - datetime.timedelta(days=90), EXPIRED_ON
    if kind == 'wrong name': names = [x509.DNSName('nas.example'), x509.DNSName('komga.example')]
    name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, f'Screen driver {kind}')])
    made = (x509.CertificateBuilder().subject_name(name).issuer_name(name).public_key(key.public_key())
            .serial_number(x509.random_serial_number()).not_valid_before(start).not_valid_after(end)
            .add_extension(x509.SubjectAlternativeName(names), critical=False)
            .sign(key, hashes.SHA256()))
    return (made.public_bytes(serialization.Encoding.PEM),
            key.private_bytes(serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8, serialization.NoEncryption()))


class Nothing(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        self.send_response(204); self.end_headers()

    do_POST = do_GET

    def log_message(self, *args): pass


@step('bad certificate server')
def bad_certificate_server(d, kind):
    """An HTTPS server on this computer whose certificate is "expired" (on 2026-03-14), for a "wrong name" (nas.example,
    komga.example) or "self-signed". Gives its address, 127.0.0.1:port, to keep with "save as"."""
    if kind not in KINDS: d.stop(f'no such kind of certificate: {kind} (one of {", ".join(KINDS)})')
    if kind not in running:
        folder = Path(tempfile.mkdtemp(prefix='screen-driver-certificate-'))
        cert, key = certificate(kind)
        (folder / 'cert.pem').write_bytes(cert); (folder / 'key.pem').write_bytes(key)
        context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        context.load_cert_chain(folder / 'cert.pem', folder / 'key.pem')
        server = http.server.ThreadingHTTPServer(('127.0.0.1', free_port()), Nothing)
        server.socket = context.wrap_socket(server.socket, server_side=True)
        threading.Thread(target=server.serve_forever, daemon=True).start()
        running[kind] = server.server_address[1]
    return f'127.0.0.1:{running[kind]}'
