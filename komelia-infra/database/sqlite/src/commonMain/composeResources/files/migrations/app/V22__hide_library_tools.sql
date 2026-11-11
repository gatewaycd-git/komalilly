-- Added in this fork of Komelia: hide edit buttons and Analyze / Refresh metadata on series and book pages (default on)
ALTER TABLE AppSettings ADD COLUMN hide_library_tools BOOLEAN DEFAULT 1 NOT NULL;
