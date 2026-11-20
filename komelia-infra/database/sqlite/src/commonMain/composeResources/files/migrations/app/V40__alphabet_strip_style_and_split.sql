-- Added in this fork of Komelia: the A-Z strip's look (Pill by default, or Letter thumb) and Browse's
-- "Split by letter" for the Series and Books tabs (off)
ALTER TABLE AppSettings ADD COLUMN alphabet_strip_style TEXT DEFAULT 'PILL' NOT NULL;
ALTER TABLE AppSettings ADD COLUMN split_series_by_letter BOOLEAN DEFAULT 0 NOT NULL;
ALTER TABLE AppSettings ADD COLUMN split_books_by_letter BOOLEAN DEFAULT 0 NOT NULL;
