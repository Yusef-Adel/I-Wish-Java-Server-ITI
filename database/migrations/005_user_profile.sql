-- Migration 5: private account profile fields. Apply once after migration 004.
USE iwish;
ALTER TABLE users
    ADD COLUMN phone VARCHAR(32) NULL,
    ADD COLUMN profile_photo MEDIUMBLOB NULL,
    ADD COLUMN profile_photo_type VARCHAR(24) NULL,
    ADD CONSTRAINT ck_profile_photo CHECK (
        (profile_photo IS NULL AND profile_photo_type IS NULL)
        OR (profile_photo IS NOT NULL AND profile_photo_type IS NOT NULL
            AND profile_photo_type IN ('image/jpeg','image/png')
            AND OCTET_LENGTH(profile_photo) BETWEEN 1 AND 45000));
INSERT INTO schema_version(version) VALUES (5);
