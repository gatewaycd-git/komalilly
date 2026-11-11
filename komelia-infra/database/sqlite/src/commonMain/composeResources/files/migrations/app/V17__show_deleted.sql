-- Added in this fork of Komelia: list books and series Komga marks deleted ("Unavailable"); hidden by default
ALTER TABLE AppSettings ADD COLUMN show_deleted BOOLEAN DEFAULT 0 NOT NULL;
