-- Added in this fork of Komelia: the reader's Panels mode, an experimental feature; on for whoever already reads in it
ALTER TABLE AppSettings ADD COLUMN panels_mode INTEGER NOT NULL DEFAULT 0;
UPDATE AppSettings SET panels_mode = 1, experimental_features = 1
WHERE EXISTS (SELECT 1 FROM ImageReaderSettings WHERE reader_type = 'PANELS');
