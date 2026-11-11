-- Added in this fork of Komelia: app text size (AUTO grows a little on tablets)
ALTER TABLE AppSettings ADD COLUMN text_size TEXT DEFAULT 'AUTO' NOT NULL;
