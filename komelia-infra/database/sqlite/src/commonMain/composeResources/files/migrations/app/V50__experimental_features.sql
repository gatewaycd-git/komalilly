-- Added in this fork of Komelia: "Enable experimental features"; on where an experimental feature is already in use
ALTER TABLE AppSettings ADD COLUMN experimental_features INTEGER NOT NULL DEFAULT 0;
UPDATE AppSettings SET experimental_features = 1
WHERE settings_layout = 'SEARCH' OR library_button_home_only = 0 OR add_local_library_in_menu = 1 OR show_search_tab = 1;
