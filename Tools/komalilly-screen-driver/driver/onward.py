# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""A test whose steps stand by themselves ("each step by itself: true" at its top) goes on with the steps it still owes
when it was cut off or did not pass, and what passed in it stays. Any other test begins again at its first step: what a
device is like halfway through one is anybody's guess. The steps marked "every time: true" are done in any case: they
bring the device to where the others need it."""
import hashlib
import json

ALONE, ALWAYS = 'each step by itself', 'every time'
CRASHED = 'the app did not crash'    # the check after a test's steps (parts/tests.py)


def stands(test): return test.get(ALONE) is True
def always(line): return isinstance(line, dict) and bool(line.get(ALWAYS))


def marks(steps):
    """What tells each step from another one, in order: one that was changed since is done again."""
    return [hashlib.sha256(json.dumps(line, sort_keys=True, default=str).encode()).hexdigest()[:10] for line in steps]


def stays(had, steps, app):
    """What still counts of a test that was begun before, {'done': [step numbers], 'checks', 'kept', 'took'}; None when it
    begins at its first step. had: its end, or what it had told until its process was gone. app: the app that is on the
    device now; what passed with another one says nothing of this one."""
    if not had or not had.get('marks') or not app or had.get('app') != app: return None
    if had.get('not_kept'): return None    # a secret one of its steps kept is written nowhere (driver/private.py)
    checks = had.get('checks', [])
    of_steps = checks[:had.get('of_steps', len(checks))]
    # after its steps comes whether the app crashed: in which step it did can't be told
    if any(c['check'] == CRASHED and c['result'] != 'PASS' for c in checks): return None
    of_steps = [c for c in of_steps if c['check'] != CRASHED]
    bad, now = {c['step'] for c in of_steps if c['result'] != 'PASS'}, marks(steps)
    done = [n for n in sorted(set(had.get('done', []))) if n <= len(now) and n <= len(had['marks']) and now[n - 1] == had['marks'][n - 1]
            and n not in bad and not always(steps[n - 1])]
    if not done: return None
    return {'done': done, 'checks': [c for c in of_steps if c['step'] in done], 'kept': dict(had.get('kept') or {}), 'took': dict(had.get('took') or {})}
