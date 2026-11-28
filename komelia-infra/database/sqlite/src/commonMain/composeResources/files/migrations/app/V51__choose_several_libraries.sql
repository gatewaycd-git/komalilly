-- Added in this fork of Komelia: "Choose several libraries" in the library menu (boxes to tick), on by default
ALTER TABLE AppSettings ADD COLUMN choose_several_libraries INTEGER NOT NULL DEFAULT 1;
