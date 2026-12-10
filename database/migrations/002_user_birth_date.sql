-- i-Wish schema migration 2. Apply once after the v1 installation.
USE iwish;

ALTER TABLE users ADD COLUMN birth_date DATE NULL AFTER display_name;
INSERT INTO schema_version(version) VALUES (2);
