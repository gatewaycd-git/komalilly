-- Added in this fork of Komelia: only download over Wi-Fi/unmetered networks (default on)
ALTER TABLE SETTINGS ADD COLUMN wifi_only_downloads BOOLEAN NOT NULL DEFAULT 1;
