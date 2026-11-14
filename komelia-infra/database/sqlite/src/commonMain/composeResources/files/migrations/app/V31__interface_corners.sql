-- Added in this fork of Komelia: experimental, the interface can have its own corner style, separate from covers
ALTER TABLE AppSettings ADD COLUMN theme_separate_interface_corners BOOLEAN DEFAULT 0 NOT NULL;
ALTER TABLE AppSettings ADD COLUMN theme_interface_corners TEXT DEFAULT 'ROUND' NOT NULL;
