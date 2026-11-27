-- Added in this fork of Komelia: Find details' sources start switched off (each is turned on by hand in Settings).
-- Installs that never turned Find details on lose the three defaults; ones that did keep the sources chosen.
UPDATE AppSettings SET find_details_sources = '' WHERE find_details_enabled = 0;
