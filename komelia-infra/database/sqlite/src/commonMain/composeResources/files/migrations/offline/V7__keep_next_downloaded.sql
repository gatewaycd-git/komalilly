-- Added in this fork of Komelia: series to keep the next books downloaded for, as "seriesId:count" entries
ALTER TABLE SETTINGS ADD COLUMN keep_next_series TEXT NOT NULL DEFAULT '';
