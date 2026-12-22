# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Runs tests on Android devices, all at the same time: python run.py tests/*.yaml -d all. See README.md."""
import sys

from driver.home import outside
from parts import association


def main():
    a, p = outside('gather_flags').gather()    # the flags: gather_flags.py, in the driver's folder, not in the core
    sys.stdout.reconfigure(encoding='utf8')
    association.run(a, p)    # what they do: association.yaml


if __name__ == '__main__': main()
