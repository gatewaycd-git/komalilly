# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Android 10's folder picker names its button after the folder: ALLOW ACCESS TO "Comics". (Before 21 Dec: in the core,
app.py pick_folder. Its quotes in node attributes are read by the core: that is reading the screen right.)"""


def picker_use_labels(d): return ['ALLOW ACCESS TO ".*"', 'Allow access to ".*"']
