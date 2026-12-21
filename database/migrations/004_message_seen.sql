-- Migration 4: "Seen" for chat messages (F10/F11).
-- Each member remembers the newest message they have read in a conversation.
-- A message is "seen" by a member when last_read_message_id >= that message's id.
-- Run once, after 003: mysql -u YOUR_ADMIN_USER -p < database/migrations/004_message_seen.sql
USE iwish;

ALTER TABLE conversation_members
    ADD COLUMN last_read_message_id BIGINT NULL;

INSERT INTO schema_version(version) VALUES (4);
