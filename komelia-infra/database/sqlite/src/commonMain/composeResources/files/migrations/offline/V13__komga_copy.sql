-- Added in this fork of Komelia: a details-only copy of each Komga server's series and books, kept in the ordinary
-- tables (books not downloaded are metadata-only), so "All libraries" can mix Komga and local libraries. A switch,
-- on by default, and the copy's sync dates per server.
ALTER TABLE SETTINGS ADD COLUMN komga_copy_enabled BOOLEAN NOT NULL DEFAULT 1;

CREATE TABLE KOMGA_COPY
(
    server_id            TEXT NOT NULL PRIMARY KEY,
    full_sync_date       INTEGER,
    catch_up_date        INTEGER,
    existence_check_date INTEGER,
    FOREIGN KEY (server_id) REFERENCES OFFLINE_MEDIA_SERVER (id) ON DELETE CASCADE
);
