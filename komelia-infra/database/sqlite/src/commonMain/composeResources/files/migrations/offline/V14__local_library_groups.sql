-- Added in this fork of Komelia: a folder of local libraries. Each folder inside it is a library of its own
-- (LOCAL_LIBRARY.group_id points here); book files lying in it directly make one more library, which reads only
-- those files (root_files_only). Libraries come and go with the folders at each scan.
CREATE TABLE LOCAL_LIBRARY_GROUP
(
    id             TEXT    NOT NULL PRIMARY KEY,
    folder         TEXT    NOT NULL,
    added_date     INTEGER NOT NULL,
    last_scan_date INTEGER,
    status         TEXT    NOT NULL DEFAULT 'READY'
);
CREATE UNIQUE INDEX IF NOT EXISTS local_library_group__folder_idx ON LOCAL_LIBRARY_GROUP (folder);

ALTER TABLE LOCAL_LIBRARY ADD COLUMN group_id TEXT REFERENCES LOCAL_LIBRARY_GROUP (id);
ALTER TABLE LOCAL_LIBRARY ADD COLUMN root_files_only INTEGER NOT NULL DEFAULT 0;
