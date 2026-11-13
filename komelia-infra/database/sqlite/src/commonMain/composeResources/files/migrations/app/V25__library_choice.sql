-- Added in this fork of Komelia: Home and Browse each remember their library; experimental "library button only on Home"
ALTER TABLE AppSettings ADD COLUMN home_library TEXT;
ALTER TABLE AppSettings ADD COLUMN browse_library TEXT;
ALTER TABLE AppSettings ADD COLUMN library_button_home_only BOOLEAN DEFAULT 0 NOT NULL;
