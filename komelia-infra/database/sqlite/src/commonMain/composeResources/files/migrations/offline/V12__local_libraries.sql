-- Added in this fork of Komelia: local libraries (folders on this device, read in place). Their libraries, series
-- and books use the ordinary tables under a fixed "this device" server and user; this table holds the folder and
-- scan state that only local libraries have.
INSERT OR IGNORE INTO OFFLINE_MEDIA_SERVER (id, url) VALUES ('local-device', 'local://this-device');
INSERT OR IGNORE INTO USER (id, server_id, email, shared_all_libraries)
VALUES ('local-device-user', 'local-device', 'This device', 1);

CREATE TABLE LOCAL_LIBRARY
(
    library_id     TEXT    NOT NULL PRIMARY KEY,
    folder         TEXT    NOT NULL,
    added_date     INTEGER NOT NULL,
    last_scan_date INTEGER,
    status         TEXT    NOT NULL DEFAULT 'READY',
    FOREIGN KEY (library_id) REFERENCES LIBRARY (id) ON DELETE CASCADE
);
CREATE UNIQUE INDEX IF NOT EXISTS local_library__folder_idx ON LOCAL_LIBRARY (folder);
