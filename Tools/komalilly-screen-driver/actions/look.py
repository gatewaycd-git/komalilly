# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""run.py --look: what is on the screen now, as a test can name it."""
import tempfile


def look(its, serial):
    """Prints what is on the screen, as a test can name it."""
    with tempfile.TemporaryDirectory() as out:
        device = its.app(serial, its.app_id(), out, None, its)
        s = device.still()
        print(f'{s.pkg}, {s.W} x {s.H}; the driver takes it for: {device.where()}')
        for n in s.nodes:
            if n.label: print(f"  {n.label!r}" + ('  (a field)' if n.cls == 'EditText' else '  (can be tapped)' if n.target() and n.target().on('clickable') else ''))
