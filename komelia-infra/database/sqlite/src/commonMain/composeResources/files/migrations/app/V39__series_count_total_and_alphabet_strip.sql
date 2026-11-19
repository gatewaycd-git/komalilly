-- Added in this fork of Komelia: Experimental "Count shows total books" (off) and "A-Z strip in Browse" (on)
ALTER TABLE AppSettings ADD COLUMN series_count_total BOOLEAN DEFAULT 0 NOT NULL;
ALTER TABLE AppSettings ADD COLUMN alphabet_strip BOOLEAN DEFAULT 1 NOT NULL;
