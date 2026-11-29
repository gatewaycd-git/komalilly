-- Added in this fork of Komelia: what lists, counts and the sync look books and series up by (every book was read).
-- Not BOOK (library_id): most books are in a few libraries, and SQLite then counts through it, which is slower.
CREATE INDEX IF NOT EXISTS book__series_idx ON BOOK (series_id);
CREATE INDEX IF NOT EXISTS book__created_idx ON BOOK (created_date);
CREATE INDEX IF NOT EXISTS series__library_idx ON SERIES (library_id);
