-- Added in this fork of Komelia: experimental "keep next books downloaded" is off by default
ALTER TABLE SETTINGS ADD COLUMN keep_next_enabled BOOLEAN NOT NULL DEFAULT 0;
