-- Added in this fork of Komelia: "Find details" (looking up series details online). Off by default; which sources.
ALTER TABLE AppSettings ADD COLUMN find_details_enabled BOOLEAN DEFAULT 0 NOT NULL;
ALTER TABLE AppSettings ADD COLUMN find_details_sources TEXT DEFAULT 'ANILIST,MANGAUPDATES,COMICVINE' NOT NULL;
