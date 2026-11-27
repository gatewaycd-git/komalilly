-- Added in this fork of Komelia: Find details lists series the sources mark as adult only when "Show sensitive results" is on (off by default).
ALTER TABLE AppSettings ADD COLUMN find_details_sensitive BOOLEAN DEFAULT 0 NOT NULL;
