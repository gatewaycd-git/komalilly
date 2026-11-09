-- Added in this fork of Komelia: "Prefer downloaded files when online" is on by default; switch existing
-- installs on once (runs a single time, so turning it off afterwards sticks)
UPDATE SETTINGS SET prefer_local_content = 1;
