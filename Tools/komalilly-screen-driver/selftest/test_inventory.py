# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""INVENTORY.md names everything the driver does that the frame must keep (FRAME-PLAN.md, section 0): every flag of
run.py, every field of an instruction to a run, every event a run writes and every function of run.py. Read from the
code itself, so a new one that isn't written down fails here. python -m unittest discover selftest"""
import ast
import re
import unittest

from driver.home import HOME

CODE = [HOME / 'run.py', HOME / 'gather_flags.py', *(p for folder in ('driver', 'parts', 'running', 'actions') for p in sorted((HOME / folder).glob('*.py')))]
OWN = [HOME / 'run.py', HOME / 'frame.py', HOME / 'gather_flags.py', *(p for folder in ('parts', 'running', 'actions') for p in sorted((HOME / folder).glob('*.py')))]    # what was run.py until 21 Dec


def written():
    """The names in backticks in INVENTORY.md."""
    return set(re.findall(r'`([^`]+)`', (HOME / 'INVENTORY.md').read_text(encoding='utf8')))


def tree(path):
    return ast.parse(path.read_text(encoding='utf8'))


def flags():
    """Every option string of run.py's command line (declared in gather_flags.py since 21 Dec), and the positional one by its name."""
    found = set()
    for node in ast.walk(tree(HOME / 'gather_flags.py')):
        if isinstance(node, ast.Call) and getattr(node.func, 'attr', '') == 'add_argument':
            found |= {a.value for a in node.args if isinstance(a, ast.Constant)}
    return found


def events():
    """Every value given to 'event' in a dict, anywhere in the driver, and every event a device's process sends with
    tell('name', ...) (21 Dec: asks, module and skips came that way, and were missed)."""
    found = set()
    for path in CODE:
        found |= set(re.findall(r"\btell\('([a-z ]+)'", path.read_text(encoding='utf8')))
        for node in ast.walk(tree(path)):
            if isinstance(node, ast.Dict):
                for k, v in zip(node.keys, node.values):
                    if isinstance(k, ast.Constant) and k.value == 'event' and isinstance(v, ast.Constant): found.add(v.value)
    return found


def instruction_fields():
    """What a run reads of an instruction: fix['x'] and fix.get('x') in run.py, parts/ and actions/."""
    text = '\n'.join(path.read_text(encoding='utf8') for path in OWN)
    return set(re.findall(r"\bfix\[\s*'(\w+)'\s*\]", text)) | set(re.findall(r"\bfix\.get\(\s*'(\w+)'", text)) - {'event'}


def functions():
    """The functions and classes at module level of run.py, parts/ and actions/ (all of it was run.py until 21 Dec)."""
    return {n.name for path in OWN for n in tree(path).body if isinstance(n, (ast.FunctionDef, ast.ClassDef))}


class Inventory(unittest.TestCase):
    def setUp(self):
        self.there = written()

    def missing(self, names):
        return sorted(n for n in names if n not in self.there)

    def test_every_flag_is_written_down(self):
        self.assertEqual(self.missing(flags()), [], 'flags of run.py not in INVENTORY.md')

    def test_every_event_is_written_down(self):
        self.assertEqual(self.missing(events()), [], 'events not in INVENTORY.md')

    def test_every_field_of_an_instruction_is_written_down(self):
        self.assertEqual(self.missing(instruction_fields()), [], 'instruction fields not in INVENTORY.md')

    def test_every_function_of_run_py_is_written_down(self):
        self.assertEqual(self.missing(functions()), [], 'functions of run.py not in INVENTORY.md')

    def test_the_readers_find_something(self):
        # a reader that finds nothing would pass every test above
        self.assertGreater(len(flags()), 35)
        self.assertGreater(len(events()), 10)
        self.assertGreater(len(instruction_fields()), 5)
        self.assertGreater(len(functions()), 40)


if __name__ == '__main__': unittest.main()
