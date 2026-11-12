-- Added in this fork of Komelia: move downloaded books when the storage location changes (default on)
ALTER TABLE SETTINGS ADD COLUMN move_downloads_on_location_change BOOLEAN NOT NULL DEFAULT 1;
