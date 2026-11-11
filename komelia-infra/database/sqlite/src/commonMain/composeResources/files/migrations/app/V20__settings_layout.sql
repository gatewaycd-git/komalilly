-- Added in this fork of Komelia: Settings screen layout (LIST default; SEARCH and RAIL are experimental)
ALTER TABLE AppSettings ADD COLUMN settings_layout TEXT DEFAULT 'LIST' NOT NULL;
