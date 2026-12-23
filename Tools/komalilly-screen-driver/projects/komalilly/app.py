# Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
"""What project.yaml can't say about Komalilly, and what several of its modules go by. Its steps are in modules/, one file
for each part of the app. The words are the app's own, in English."""
from driver import kit


class App(kit.App):
    COUNT = r'^\d+(-\d+)? / \d+$'    # the reader's page count; 2-3 / 8 with two pages side by side
    READ = r'^(Start|Continue|Read|Read again|Start reading|Read #.*)$'    # what opens a book, on its page

    def own_screens(self): return [*super().own_screens(), ('an open book', self.open_book, self.back)]

    def open_book(self, s):
        """A page being read: no words on it, or only the reader's controls or a page's error."""
        return s.pkg == self.pkg and not self.main(s) and (not s.labels() or s.find(self.COUNT))

    def home_page(self):
        self.home()
        self.tap('^Home$', i=-1, expect='^Choose library$')

    def browse(self):
        self.home(); self.tap('^Browse$', i=-1); return self.still()
