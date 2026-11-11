-- Added in this fork of Komelia: size, format and file path on book pages (hidden by default)
ALTER TABLE AppSettings ADD COLUMN show_file_details BOOLEAN DEFAULT 0 NOT NULL;
