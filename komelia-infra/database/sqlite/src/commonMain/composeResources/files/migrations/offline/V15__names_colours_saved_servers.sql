-- Added in this fork of Komelia: several servers, step 1. A name and colour for each Komga server, folder of
-- libraries and single local library (empty until you choose one: the app then shows the address or folder name
-- and a colour of its own), and which servers you're signed in to, so switching between them needs no password.
ALTER TABLE OFFLINE_MEDIA_SERVER ADD COLUMN name TEXT;
ALTER TABLE OFFLINE_MEDIA_SERVER ADD COLUMN colour INTEGER;
ALTER TABLE OFFLINE_MEDIA_SERVER ADD COLUMN username TEXT;
ALTER TABLE OFFLINE_MEDIA_SERVER ADD COLUMN signed_in INTEGER NOT NULL DEFAULT 0;
ALTER TABLE OFFLINE_MEDIA_SERVER ADD COLUMN last_used_date INTEGER;

ALTER TABLE LOCAL_LIBRARY ADD COLUMN colour INTEGER;

ALTER TABLE LOCAL_LIBRARY_GROUP ADD COLUMN name TEXT;
ALTER TABLE LOCAL_LIBRARY_GROUP ADD COLUMN colour INTEGER;
