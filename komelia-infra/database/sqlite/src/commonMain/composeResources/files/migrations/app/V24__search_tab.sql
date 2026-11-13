-- Added in this fork of Komelia: Search button on the bottom bar (default off; Browse has search)
ALTER TABLE AppSettings ADD COLUMN show_search_tab BOOLEAN DEFAULT 0 NOT NULL;
