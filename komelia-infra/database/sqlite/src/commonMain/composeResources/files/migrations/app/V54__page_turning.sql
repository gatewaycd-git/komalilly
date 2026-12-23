-- Added in this fork of Komelia: "Gamer Mode" (A, D and the spacebar in the comic reader on a computer), off by default;
-- and whether the reader on a computer explained how pages turn, which it does once
ALTER TABLE AppSettings ADD COLUMN gamer_mode INTEGER NOT NULL DEFAULT 0;
ALTER TABLE AppSettings ADD COLUMN page_turn_hint_shown INTEGER NOT NULL DEFAULT 0;
