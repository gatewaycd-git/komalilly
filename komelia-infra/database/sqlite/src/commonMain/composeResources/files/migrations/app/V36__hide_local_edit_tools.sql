-- Added in this fork of Komelia: "Hide edit tools for local libraries" (off: local series and books can be edited)
ALTER TABLE AppSettings ADD COLUMN hide_local_edit_tools BOOLEAN DEFAULT 0 NOT NULL;
