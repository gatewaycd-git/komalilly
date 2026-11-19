-- Added in this fork of Komelia: each cover badge's own look, and the badge orders for Split and for one corner
ALTER TABLE AppSettings ADD COLUMN theme_badge_looks TEXT;
ALTER TABLE AppSettings ADD COLUMN theme_badge_order_split TEXT;
ALTER TABLE AppSettings ADD COLUMN theme_badge_order_side TEXT;
