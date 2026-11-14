-- Added in this fork of Komelia: how far a palette colours backgrounds and cards (SUBTLE, STRONGER, STRONGEST)
ALTER TABLE AppSettings ADD COLUMN theme_palette_strength TEXT DEFAULT 'SUBTLE' NOT NULL;
