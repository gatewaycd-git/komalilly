# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Where the driver's own folder is, also when its code runs from a snapshot (see core.py): devices.yaml, modules,
projects and out are there, never in the snapshot. Only the code itself is taken from the snapshot."""
import os
from pathlib import Path

HOME = Path(os.environ.get('SCREEN_DRIVER_HOME') or Path(__file__).resolve().parent.parent)
CORE = os.environ.get('SCREEN_DRIVER_CORE', '')    # the snapshot this runs from; '' when from the folder itself
# where a run gets its code: see core.py
