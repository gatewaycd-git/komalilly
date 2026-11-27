-- Added in this fork of Komelia: Find details' undo and "before Find details" copies for Komga series, kept on this device (local libraries keep theirs next to the books).
CREATE TABLE FindDetailsCopies
(
    server    TEXT NOT NULL,
    series_id TEXT NOT NULL,
    kind      TEXT NOT NULL,
    copy      TEXT NOT NULL,
    PRIMARY KEY (server, series_id, kind)
);
