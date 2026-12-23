# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""Android 10 and older hide the device's own storage among the folder picker's places until it is asked for (it is
then shown from there on): "More options", "Show internal storage". (Before 21 Dec: in the core, app.py pick_folder.)"""
import time


def picker_ways(d, picker, roots):
    def hidden(s):
        return picker(s) and s.find('^Open from$') and not roots(s) and s.find('^More options$')

    def show_internal():
        d.tap('^More options$', expect=None); time.sleep(1)
        s = d.still()
        if not s.find('^Show internal storage$'):
            d.back()
            why = 'it is shown, yet not among the places' if s.find('^Hide internal storage$') else 'nor has a way to show it'
            d.stop(f"the picker doesn't list the device's own storage: {why}", s)
        d.tap('^Show internal storage$', expect=None); time.sleep(1.5)

    return [("the device's own storage hidden", hidden, show_internal)]
