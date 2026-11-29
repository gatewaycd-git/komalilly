-- Added in this fork of Komelia: the servers the user was told are older than Komga 1.26.0, by address
ALTER TABLE AppSettings ADD COLUMN old_servers_told TEXT NOT NULL DEFAULT '';
