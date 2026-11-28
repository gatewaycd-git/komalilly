-- Added in this fork of Komelia: several servers, step 6. Whether plain (unencrypted) http:// may be used for a server;
-- NULL until it's chosen for that server (then the app's former switch for all of them counts).
ALTER TABLE OFFLINE_MEDIA_SERVER ADD COLUMN plain_http_allowed INTEGER;
