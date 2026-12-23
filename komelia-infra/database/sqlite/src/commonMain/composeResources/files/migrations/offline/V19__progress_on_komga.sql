-- Added in this fork of Komelia: whether Komga has had this reading progress (it came from there, or was sent), so that
-- a book marked unread there is told from one read here since. 0 for what there was before: not known.
ALTER TABLE READ_PROGRESS ADD COLUMN is_on_komga INTEGER NOT NULL DEFAULT 0;
