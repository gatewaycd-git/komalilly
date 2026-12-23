# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Android 8's dd has no conv=notrunc, so the start of a file is written over by opening it with 1<>, which doesn't cut
it short. (Before 22 Dec: the only way, in the project's modules/saved_data.py.)"""


def write_over(d, words, file): return f'printf {words} 1<>{file}'
