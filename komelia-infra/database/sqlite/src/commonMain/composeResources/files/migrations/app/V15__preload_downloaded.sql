-- Added in this fork of Komelia: preload more pages ahead for downloaded books (default on)
ALTER TABLE ImageReaderSettings
    ADD COLUMN preload_downloaded BOOLEAN DEFAULT 1 NOT NULL;
