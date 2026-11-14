-- Added in this fork of Komelia: swipe sideways to turn pages (on), and the experimental
-- "open the reader controls with a double tap or a long swipe up" (off)
ALTER TABLE ImageReaderSettings ADD COLUMN swipe_to_turn_pages BOOLEAN DEFAULT 1 NOT NULL;
ALTER TABLE ImageReaderSettings ADD COLUMN controls_by_double_tap BOOLEAN DEFAULT 0 NOT NULL;
