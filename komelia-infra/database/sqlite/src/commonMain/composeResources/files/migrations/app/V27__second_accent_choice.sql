-- Added in this fork of Komelia: which colour the second accent is ('' = the palette's own, a palette id, or 'custom')
ALTER TABLE AppSettings ADD COLUMN theme_second_accent_choice TEXT DEFAULT '' NOT NULL;
