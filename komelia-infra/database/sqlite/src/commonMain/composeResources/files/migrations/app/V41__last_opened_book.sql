-- Added in this fork of Komelia: the last book opened in a reader, for Appearance's preview
ALTER TABLE AppSettings ADD COLUMN last_opened_book_id TEXT;
