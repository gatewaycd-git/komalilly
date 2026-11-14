-- Added in this fork of Komelia: the library button only on Home is now the default ("Separate library selectors
-- for Home and Browse" switches it off); switch existing installs over once, so changing it afterwards sticks
UPDATE AppSettings SET library_button_home_only = 1;
