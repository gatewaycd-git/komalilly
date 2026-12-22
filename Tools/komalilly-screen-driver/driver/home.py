# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Where the driver's own folder is, also when its code runs from a snapshot (see core.py): devices.yaml, modules,
projects and out are there, never in the snapshot. Only the code itself is taken from the snapshot."""
import hashlib
import os
import sys
import types
from pathlib import Path

HOME = Path(os.environ.get('SCREEN_DRIVER_HOME') or Path(__file__).resolve().parent.parent)
CORE = os.environ.get('SCREEN_DRIVER_CORE', '')    # the snapshot this runs from; '' when from the folder itself
# where a run gets its code: see core.py


_versions = {}    # {name: what tells the version of an outside package that is used from any other}
_refused = {}    # {name: the version that was refused last, so that it is said once}


def outside(name):
    """A package of the driver's own folder that is not part of the core (gather_flags.py; owner, 21 Dec: the flags are
    what is handed into the core, so they are gathered outside it): the same whichever core runs. It is refused, in
    plain words, when it speaks another version of a format than the core that loads it (frame.py, SPEAKS). Loaded once;
    a run that is going on asks renewed() instead."""
    path = HOME / f'{name}.py'
    found = sys.modules.get(name)
    if found is not None and Path(getattr(found, '__file__', '') or '.').resolve() == path.resolve(): return found
    return _load(name, path)


def renewed(name):
    """The same, as its file is now (owner, 21 Dec: what is outside the core can change in the middle of a run, and
    counts from the next test on): the package, and what is new about it, in words, or ''. A new version that can't be
    used is said once, and the one before goes on. Raises SystemExit only when there is none before."""
    path = HOME / f'{name}.py'
    before = sys.modules.get(name) if name in _versions else None
    try: version = _id(path.read_bytes())
    except OSError as e:
        if before is None: raise SystemExit(f'{path} can not be used: {type(e).__name__}: {e}') from None
        version = f'unread: {type(e).__name__}'
    if before is not None and version == _versions[name]:
        _refused.pop(name, None)
        return before, ''
    if before is not None and version == _refused.get(name): return before, ''
    was = _versions.get(name)
    try: found = _load(name, path)
    except SystemExit as e:
        if before is None: raise
        _refused[name] = version
        return before, f"{name}.py was changed, and the version before, {was}, goes on: {str(e).removesuffix(': nothing was done')}"
    _refused.pop(name, None)
    return found, f'{name}.py was changed: version {_versions[name]} from now on' if was else ''


def _id(source): return hashlib.sha256(source).hexdigest()[:12]


def _load(name, path):
    """Loads it from what the file holds now, never from what Python kept of it (that goes by the second and the size,
    and a file saved twice in a second can be another one). What was loaded before stays unless this works."""
    import frame
    try:
        source = path.read_bytes()
        its = frame.speaks(source)
        try: ours = frame.formats()
        except (OSError, SyntaxError, ValueError) as e: raise SystemExit(f"the driver's own code can not be read, so {path.name} was not used: {type(e).__name__}: {e}") from None
        wrong = frame.differs(its, {k: v for k, v in ours.items() if k in its})
    except (OSError, SyntaxError, ValueError) as e: raise SystemExit(f'{path} can not be used: {type(e).__name__}: {e}') from None
    if wrong: raise SystemExit(f'{path} speaks other formats than this core ({wrong}, its against the core\'s): nothing was done')
    found, before = types.ModuleType(name), sys.modules.get(name)
    found.__file__ = str(path)
    sys.modules[name] = found
    try: exec(compile(source, str(path), 'exec'), found.__dict__)
    except (Exception, SystemExit) as e:    # its own mistake
        if before is None: del sys.modules[name]
        else: sys.modules[name] = before
        raise SystemExit(f'{path} can not be used: {type(e).__name__}: {e}') from None
    _versions[name] = _id(source)
    return found
