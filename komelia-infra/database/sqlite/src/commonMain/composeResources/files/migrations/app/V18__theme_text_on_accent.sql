-- Added in this fork of Komelia: text colour on accents for custom palettes (Automatic / White / Black)
ALTER TABLE AppSettings ADD COLUMN theme_custom_text_on_accent TEXT DEFAULT 'AUTO' NOT NULL;
