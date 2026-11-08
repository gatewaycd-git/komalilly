-- Added in this fork of Komelia: Browse opens on the Books tab instead of Series
ALTER TABLE AppSettings
    ADD COLUMN browse_default_books BOOLEAN DEFAULT 0 NOT NULL;
