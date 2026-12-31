-- Added in this fork of Komelia: the session of a sign-in service in front of a server is renewed by itself, on by default
ALTER TABLE AppSettings ADD COLUMN renew_sign_ins INTEGER NOT NULL DEFAULT 1;
