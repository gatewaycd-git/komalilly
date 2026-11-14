-- Added in this fork of Komelia: plain (unencrypted) http:// addresses are refused unless this is on.
-- Off for new installs; on for anyone already using an http:// server or Komf, so an upgrade doesn't lock them out.
ALTER TABLE AppSettings ADD COLUMN allow_plain_http BOOLEAN DEFAULT 0 NOT NULL;
UPDATE AppSettings SET allow_plain_http = 1
WHERE lower(serverUrl) LIKE 'http://%'
   OR EXISTS (SELECT 1 FROM KomfSettings
              WHERE enabled = 1 AND lower(remote_url) LIKE 'http://%'
                AND lower(remote_url) NOT LIKE 'http://localhost%'
                AND remote_url NOT LIKE 'http://127.%');
