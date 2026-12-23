# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""run.py --setup: writes the connected devices down, and says what there is to test with."""
from driver import inventory, project

NEEDS = ('project',)    # from find-project (parts/association.py)

def setup(a):
    new = inventory.add_connected()
    if new: print(f"written down in {inventory.FILE}: {', '.join(new)}\n")
    print(inventory.report(project.Project(a.project)))


def do(a): setup(a)
