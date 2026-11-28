-- Added in this fork of Komelia: several servers, step 2. When each Komga server was last synced, instead of one date
-- for all of them (syncing one server made reading progress made offline on another never be sent). The server used
-- last keeps the old dates; the others check everything once more.
ALTER TABLE OFFLINE_MEDIA_SERVER ADD COLUMN data_sync_date INTEGER;
ALTER TABLE OFFLINE_MEDIA_SERVER ADD COLUMN read_progress_sync_date INTEGER;

UPDATE OFFLINE_MEDIA_SERVER
SET data_sync_date = (SELECT data_sync_date FROM SETTINGS),
    read_progress_sync_date = (SELECT read_progress_sync_date FROM SETTINGS)
WHERE id = (
    SELECT id FROM OFFLINE_MEDIA_SERVER WHERE id <> 'local-device' ORDER BY last_used_date DESC LIMIT 1
);
