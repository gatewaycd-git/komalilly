-- Added in this fork of Komelia: Appearance > Badges: where the cover badges sit and how they look
ALTER TABLE AppSettings ADD COLUMN theme_badge_position TEXT DEFAULT 'SPLIT' NOT NULL;
ALTER TABLE AppSettings ADD COLUMN theme_badge_look TEXT DEFAULT 'SOLID' NOT NULL;
