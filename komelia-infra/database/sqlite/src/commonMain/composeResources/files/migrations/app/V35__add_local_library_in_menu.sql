-- Added in this fork of Komelia: experimental "+ Add local library" at the end of the library menu (off)
ALTER TABLE AppSettings ADD COLUMN add_local_library_in_menu BOOLEAN DEFAULT 0 NOT NULL;
