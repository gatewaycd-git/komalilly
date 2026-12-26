# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""droid.leave_no_ports: the answer arrives whole, and hanging up leaves no port of this computer taken."""
import socket
import threading
import unittest
from http.client import HTTPConnection

from driver.droid import leave_no_ports

SAID = b'x' * 300_000    # as long as a full screen


def answer_once(server, ended):
    """Answers one question, then says how the other side hung up."""
    link, _ = server.accept()
    with link:
        link.recv(4000)
        link.sendall(b'HTTP/1.1 200 OK\r\nContent-Length: %d\r\n\r\n' % len(SAID) + SAID)
        try: ended.append('goodbye' if link.recv(1) == b'' else 'more')
        except ConnectionResetError: ended.append('at once')


class Ports(unittest.TestCase):
    def ask(self, kind):
        ended = []
        with socket.create_server(('127.0.0.1', 0)) as server:
            answering = threading.Thread(target=answer_once, args=(server, ended)); answering.start()
            connection = kind('127.0.0.1', server.getsockname()[1], timeout=10)
            connection.request('GET', '/'); said = connection.getresponse().read(); connection.close(); answering.join(10)
        return said, ended

    def test_the_port_is_free_at_once(self):
        class Connection(HTTPConnection): pass
        leave_no_ports(Connection)
        self.assertEqual((SAID, ['at once']), self.ask(Connection))

    def test_it_is_done_once(self):
        class Connection(HTTPConnection): pass
        leave_no_ports(Connection); once = Connection.connect
        leave_no_ports(Connection)
        self.assertIs(once, Connection.connect)

    def test_others_are_left_alone(self):
        self.assertEqual((SAID, ['goodbye']), self.ask(HTTPConnection))


if __name__ == '__main__': unittest.main()
