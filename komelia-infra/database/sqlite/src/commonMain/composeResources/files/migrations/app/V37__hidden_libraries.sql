-- Added in this fork of Komelia: Komga libraries switched off in Settings > Accounts & libraries (hidden in this app)
ALTER TABLE AppSettings ADD COLUMN hidden_libraries TEXT;
