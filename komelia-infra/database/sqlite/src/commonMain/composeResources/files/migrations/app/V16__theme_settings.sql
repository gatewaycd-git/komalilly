-- Added in this fork of Komelia: theme mode, palette and colour options (default Light + Amber)
ALTER TABLE AppSettings ADD COLUMN theme_mode TEXT DEFAULT 'LIGHT' NOT NULL;
ALTER TABLE AppSettings ADD COLUMN theme_palette TEXT DEFAULT 'amber' NOT NULL;
ALTER TABLE AppSettings ADD COLUMN theme_custom_accent INTEGER DEFAULT 4282361814 NOT NULL;
ALTER TABLE AppSettings ADD COLUMN theme_custom_background TEXT DEFAULT 'NEUTRAL' NOT NULL;
ALTER TABLE AppSettings ADD COLUMN theme_custom_second_accent INTEGER DEFAULT 4293106478 NOT NULL;
ALTER TABLE AppSettings ADD COLUMN theme_second_accent BOOLEAN DEFAULT 0 NOT NULL;
ALTER TABLE AppSettings ADD COLUMN theme_reader_follows BOOLEAN DEFAULT 0 NOT NULL;
