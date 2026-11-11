-- Added in this fork of Komelia: Browse scrolls endlessly (default on); off brings back page numbers
ALTER TABLE AppSettings ADD COLUMN endless_scroll BOOLEAN DEFAULT 1 NOT NULL;
