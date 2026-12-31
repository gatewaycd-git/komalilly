# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Makes komelia-app/desktopApp/quick-start-classes.txt again, from lists written by runs of the packaged app.

Once in a while is enough (after a new Compose or Kotlin, say): classes missing from the list only load a little slower.
Run the app of :komelia-app:desktopApp:createReleaseDistributable on Windows and on Linux with, in JAVA_TOOL_OPTIONS,
    -Xshare:off -XX:DumpLoadedClassList=<a file> -Dkomalilly.data.dir=<a folder for the test>
once up to Home and once opening a book, close it, and give this script all the files:
    python packaging/quick-start-classes.py <file> [<file> ...]
"""
import re
import sys
from pathlib import Path

TARGET = Path(__file__).resolve().parent.parent / "komelia-app/desktopApp/quick-start-classes.txt"
HEADER = """# The classes the desktop app uses when it starts and when a book is opened: see QuickStart in build.gradle.kts
# Made by packaging/quick-start-classes.py
"""

if len(sys.argv) < 2:
    sys.exit(__doc__)
lines = {}  # each once, in the order they were first used
for file in sys.argv[1:]:
    for line in Path(file).read_text(encoding="utf-8").splitlines():
        # left out: classes made while the app runs, and the lines for lambdas (they made no difference)
        if not line or line.startswith(("#", "@lambda-proxy")) or " source: " in line or re.search(r"\$Proxy\d+", line):
            continue
        lines[re.sub(r" id: \d+$", "", line)] = None
classes = [line for line in lines if not line.startswith("@")]
rest = [line for line in lines if line.startswith("@")]
TARGET.write_text(HEADER + "\n".join(classes + rest) + "\n", encoding="utf-8", newline="\n")
print(len(classes), "classes")
