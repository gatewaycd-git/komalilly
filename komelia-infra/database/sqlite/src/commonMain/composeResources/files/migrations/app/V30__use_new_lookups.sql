-- Added in this fork of Komelia: filter and suggestion lookups use Komga's /api/v2 endpoints (Komga 1.26.0+).
-- Off = the /api/v1 ones, which Komga 2.0 removes.
ALTER TABLE AppSettings ADD COLUMN use_new_lookups BOOLEAN DEFAULT 1 NOT NULL;
