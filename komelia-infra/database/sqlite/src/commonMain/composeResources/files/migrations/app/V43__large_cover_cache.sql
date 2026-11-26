-- Added in this fork of Komelia: keep up to 256 MB of covers on the device instead of 64 MB (off by default).
ALTER TABLE AppSettings ADD COLUMN large_cover_cache BOOLEAN DEFAULT 0 NOT NULL;
