-- Added in this fork of Komelia: whether the reader on a computer explained the keys of "Gamer Mode", which it does once,
-- apart from the usual explanation (page_turn_hint_shown)
ALTER TABLE AppSettings ADD COLUMN gamer_mode_hint_shown INTEGER NOT NULL DEFAULT 0;
