-- Added in this fork of Komelia: the heading typeface (BRICOLAGE, SYSTEM, LITERATA, FRAUNCES) and how round corners
-- are app-wide (SQUARE, SOFT, ROUND, EXTRA)
ALTER TABLE AppSettings ADD COLUMN theme_heading_font TEXT DEFAULT 'BRICOLAGE' NOT NULL;
ALTER TABLE AppSettings ADD COLUMN theme_corners TEXT DEFAULT 'ROUND' NOT NULL;
