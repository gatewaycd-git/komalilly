# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Where the driver's own folder is, also when its code runs from a snapshot (see core.py): devices.yaml, modules,
projects and out are there, never in the snapshot. Only the code itself is taken from the snapshot."""
import importlib.util
import os
import sys
from pathlib import Path

HOME = Path(os.environ.get('SCREEN_DRIVER_HOME') or Path(__file__).resolve().parent.parent)
CORE = os.environ.get('SCREEN_DRIVER_CORE', '')    # the snapshot this runs from; '' when from the folder itself
# where a run gets its code: see core.py


def outside(name):
    """A package of the driver's own folder that is not part of the core (gather_flags.py; owner, 21 Dec: the flags are
    what is handed into the core, so they are gathered outside it): the same whichever core runs. It is refused, in
    plain words, when it speaks another version of a format than the core that loads it (frame.py, SPEAKS)."""
    path = HOME / f'{name}.py'
    found = sys.modules.get(name)
    if found is not None and Path(getattr(found, '__file__', '') or '.').resolve() == path.resolve(): return found
    import frame
    try: wrong = frame.differs({k: v for k, v in frame.speaks(path).items()}, {k: v for k, v in frame.formats().items() if k in frame.speaks(path)})
    except (OSError, SyntaxError, ValueError) as e: raise SystemExit(f'{path} can not be used: {type(e).__name__}: {e}') from None
    if wrong: raise SystemExit(f'{path} speaks other formats than this core ({wrong}, its against the core\'s): nothing was done')
    spec = importlib.util.spec_from_file_location(name, path)
    found = importlib.util.module_from_spec(spec)
    sys.modules[name] = found
    spec.loader.exec_module(found)
    return found
