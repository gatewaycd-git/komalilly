-- Added in this fork of Komelia: how the details on series and book pages look (PILLS, SWIPE_ROWS, BAND)
ALTER TABLE AppSettings ADD COLUMN theme_details_layout TEXT DEFAULT 'SWIPE_ROWS' NOT NULL;
