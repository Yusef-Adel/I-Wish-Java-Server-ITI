-- i-Wish schema migration 3.
-- Apply once after the v2 installation.
USE iwish;

ALTER TABLE wish_items
    ADD COLUMN priority TINYINT UNSIGNED NOT NULL DEFAULT 0
    AFTER note,
    ADD CONSTRAINT ck_wish_priority
    CHECK (priority BETWEEN 0 AND 5);

INSERT INTO schema_version(version) VALUES (3);