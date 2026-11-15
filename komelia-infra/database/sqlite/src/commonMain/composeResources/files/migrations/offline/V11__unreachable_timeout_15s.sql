-- Added in this fork of Komelia: the "server unreachable" timer defaults to 15 seconds instead of 30. Existing
-- installs still on the old default move to 15 once (runs a single time, so choosing 30 again afterwards sticks).
UPDATE SETTINGS SET server_unreachable_timeout = 15 WHERE server_unreachable_timeout = 30;
