# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""A core on trial (run.py --core -d phone; FRAME-PLAN.md section 7): some devices take a new core at their next test,
the others keep the one they have. This says what counts as that core's trouble, and it is the run's own core that
judges, never the one on trial. A check that fails (FAIL) never counts: that is the app's or the test's verdict."""

READY = 'getting ready'    # where trouble was that came outside any test


def trouble(whole, elsewhere):
    """Why this end of a test (as it is in points.jsonl) counts as trouble of the core on trial, or ''. elsewhere:
    whether a device on the others' core passed the same test."""
    if whole['passed'] or whole['stopped']: return ''
    if whole.get('driver_error'): return f"an error in the driver itself: {whole['driver_error'][:200]}"
    checks = whole.get('checks', [])
    stuck = next((c for c in checks if c['result'] == 'STUCK'), None)
    if stuck and elsewhere and not any(c['result'] == 'FAIL' for c in checks):
        return f"stuck in a test that passes with the others' core: {stuck['why'][:200]}"
    return ''


def said(w):
    """phone: trial core X, trouble in 1 of 3"""
    return f"{w.name}: trial core {w.core}, trouble in {len(w.trouble)}" + (f' of {w.fallback}' if w.fallback else '') + (' tests' if len(w.trouble) != 1 or w.fallback else ' test')
