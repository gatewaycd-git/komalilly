-- Added in this fork of Komelia: card size as covers per row; keep the count on rotation (experimental)
ALTER TABLE AppSettings ADD COLUMN card_size_position REAL;
ALTER TABLE AppSettings ADD COLUMN card_cover_count INTEGER;
ALTER TABLE AppSettings ADD COLUMN keep_cover_count INTEGER NOT NULL DEFAULT 0;
