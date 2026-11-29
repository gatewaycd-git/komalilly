-- Added in this fork of Komelia: the desktop sidebar, shown or slid away, and which servers and folders are folded in it
ALTER TABLE AppSettings ADD COLUMN sidebar_open INTEGER NOT NULL DEFAULT 1;
ALTER TABLE AppSettings ADD COLUMN sidebar_folded TEXT NOT NULL DEFAULT '';
