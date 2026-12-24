# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""What project.yaml can't say about Komalilly, and what several of its modules go by. Its steps are in modules/, one file
for each part of the app. The words are the app's own, in English."""
from driver import kit


class App(kit.App):
    COUNT = r'^\d+(-\d+)? / \d+$'    # the reader's page count; 2-3 / 8 with two pages side by side
    READ = r'^(Start|Continue|Read|Read again|Start reading|Read #.*)$'    # what opens a book, on its page

    CHOOSING = r'^\d+ selected$'

    def own_screens(self):
        # what can be done with the books chosen lies over the bar at the bottom, whose buttons can still be read: a tap
        # on "Browse" hit "Mark as read" (23 Dec)
        choosing = ('books being chosen', lambda s: s.pkg == self.pkg and s.find(self.CHOOSING), lambda: self.tap('^Close$'))
        return [choosing, *super().own_screens(), ('an open book', self.open_book, self.back)]

    def main(self, s): return super().main(s) and not s.find(self.CHOOSING)

    def open_book(self, s):
        """A page being read: no words on it, or only the reader's controls or a page's error."""
        return s.pkg == self.pkg and not self.main(s) and (not s.labels() or s.find(self.COUNT))

    def home_page(self):
        self.home()
        self.tap('^Home$', i=-1, expect='^Choose library$')

    def browse(self):
        """With its series: Browse comes back to the tab it was left on, such as Books."""
        self.home(); self.tap('^Browse$', i=-1); s = self.still()
        series = s.find('^Series$')
        if series and s.find('^Books$') and not series.target().on('selected'): self.tap('^Series$'); s = self.still()
        return s
