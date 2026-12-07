-- Initial schema v1, MySQL 8.0.16+ (enforced CHECK constraints), InnoDB.
-- Explicit installation only. No DROP, user creation, automatic reset, or application DDL.
CREATE DATABASE IF NOT EXISTS iwish CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE iwish;
SET time_zone = '+00:00';

-- Deliberately fail on a second installation; do not hide an incompatible existing schema.
CREATE TABLE users (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    username VARCHAR(32) CHARACTER SET ascii COLLATE ascii_general_ci NOT NULL UNIQUE,
    email VARCHAR(254) NOT NULL UNIQUE,
    display_name VARCHAR(80) NOT NULL,
    password_hash VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT ck_user_name CHECK (CHAR_LENGTH(TRIM(username)) BETWEEN 3 AND 32),
    CONSTRAINT ck_display_name CHECK (CHAR_LENGTH(TRIM(display_name)) BETWEEN 1 AND 80)
) ENGINE=InnoDB;

CREATE TABLE sessions (
    token_hash BINARY(32) PRIMARY KEY,
    user_id BIGINT NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    expires_at TIMESTAMP(6) NOT NULL,
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    INDEX ix_sessions_user (user_id),
    INDEX ix_sessions_expiry (expires_at),
    CONSTRAINT ck_session_expiry CHECK (expires_at > created_at)
) ENGINE=InnoDB;

-- One row per unordered pair; requester preserves request direction.
CREATE TABLE friendships (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_low_id BIGINT NOT NULL,
    user_high_id BIGINT NOT NULL,
    requested_by BIGINT NOT NULL,
    status VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    UNIQUE KEY uq_friend_pair (user_low_id, user_high_id),
    FOREIGN KEY (user_low_id) REFERENCES users(id),
    FOREIGN KEY (user_high_id) REFERENCES users(id),
    FOREIGN KEY (requested_by) REFERENCES users(id),
    INDEX ix_friend_high_status (user_high_id, status),
    CONSTRAINT ck_friend_pair CHECK (user_low_id < user_high_id),
    CONSTRAINT ck_friend_requester CHECK (requested_by IN (user_low_id, user_high_id)),
    CONSTRAINT ck_friend_status CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'REMOVED'))
) ENGINE=InnoDB;

CREATE TABLE wishlists (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    owner_id BIGINT NOT NULL UNIQUE,
    title VARCHAR(100) NOT NULL DEFAULT 'My wishes',
    status VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (owner_id) REFERENCES users(id),
    CONSTRAINT ck_wishlist_status CHECK (status IN ('ACTIVE', 'DELETED')),
    CONSTRAINT ck_wishlist_title CHECK (CHAR_LENGTH(TRIM(title)) BETWEEN 1 AND 100)
) ENGINE=InnoDB;

CREATE TABLE catalog_items (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(120) NOT NULL,
    description VARCHAR(2000) NOT NULL DEFAULT '',
    price DECIMAL(12,2) NOT NULL,
    currency CHAR(3) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'EGP',
    image_url VARCHAR(2048),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT ck_catalog_name CHECK (CHAR_LENGTH(TRIM(name)) BETWEEN 1 AND 120),
    CONSTRAINT ck_catalog_price CHECK (price > 0),
    CONSTRAINT ck_catalog_currency CHECK (currency = 'EGP'),
    CONSTRAINT ck_catalog_active CHECK (active IN (0, 1))
) ENGINE=InnoDB;

CREATE TABLE wish_items (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    wishlist_id BIGINT NOT NULL,
    catalog_item_id BIGINT NOT NULL,
    target_amount DECIMAL(12,2) NOT NULL,
    currency CHAR(3) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'EGP',
    note VARCHAR(500) NOT NULL DEFAULT '',
    status VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (wishlist_id) REFERENCES wishlists(id),
    FOREIGN KEY (catalog_item_id) REFERENCES catalog_items(id),
    INDEX ix_wish_list_status (wishlist_id, status, id),
    CONSTRAINT ck_wish_target CHECK (target_amount > 0),
    CONSTRAINT ck_wish_currency CHECK (currency = 'EGP'),
    CONSTRAINT ck_wish_status CHECK (status IN ('ACTIVE', 'FUNDED', 'REMOVED'))
) ENGINE=InnoDB;

CREATE TABLE contribution_requests (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    contributor_id BIGINT NOT NULL,
    idempotency_key VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    request_hash BINARY(32) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uq_contribution_retry (contributor_id, idempotency_key),
    FOREIGN KEY (contributor_id) REFERENCES users(id)
) ENGINE=InnoDB;

CREATE TABLE contributions (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    request_id BIGINT NOT NULL,
    wish_item_id BIGINT NOT NULL,
    amount DECIMAL(12,2) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uq_request_item (request_id, wish_item_id),
    FOREIGN KEY (request_id) REFERENCES contribution_requests(id),
    FOREIGN KEY (wish_item_id) REFERENCES wish_items(id),
    INDEX ix_contribution_item (wish_item_id, id),
    CONSTRAINT ck_contribution_amount CHECK (amount > 0)
) ENGINE=InnoDB;

CREATE TABLE media_assets (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    uploaded_by BIGINT NOT NULL,
    storage_key VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    content_type VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    byte_size BIGINT NOT NULL,
    duration_seconds SMALLINT NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (uploaded_by) REFERENCES users(id),
    CONSTRAINT ck_media_size CHECK (byte_size BETWEEN 1 AND 20971520),
    CONSTRAINT ck_media_duration CHECK (duration_seconds BETWEEN 1 AND 60),
    CONSTRAINT ck_media_type CHECK (content_type = 'video/mp4')
) ENGINE=InnoDB;

CREATE TABLE gift_completions (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    wish_item_id BIGINT NOT NULL UNIQUE,
    trigger_request_id BIGINT NOT NULL,
    video_media_id BIGINT UNIQUE,
    completed_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (wish_item_id) REFERENCES wish_items(id),
    FOREIGN KEY (trigger_request_id) REFERENCES contribution_requests(id),
    FOREIGN KEY (video_media_id) REFERENCES media_assets(id)
) ENGINE=InnoDB;

CREATE TABLE notifications (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    recipient_id BIGINT NOT NULL,
    completion_id BIGINT NOT NULL,
    kind VARCHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    read_at TIMESTAMP(6),
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uq_completion_notice (recipient_id, completion_id, kind),
    FOREIGN KEY (recipient_id) REFERENCES users(id),
    FOREIGN KEY (completion_id) REFERENCES gift_completions(id),
    INDEX ix_notification_inbox (recipient_id, id),
    CONSTRAINT ck_notice_kind CHECK (kind IN ('GIFT_FUNDED', 'GIFT_RECEIVED'))
) ENGINE=InnoDB;

CREATE TABLE conversations (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    kind VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    user_low_id BIGINT,
    user_high_id BIGINT,
    wish_item_id BIGINT UNIQUE,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uq_direct_pair (user_low_id, user_high_id),
    FOREIGN KEY (user_low_id) REFERENCES users(id),
    FOREIGN KEY (user_high_id) REFERENCES users(id),
    FOREIGN KEY (wish_item_id) REFERENCES wish_items(id),
    CONSTRAINT ck_conversation_kind CHECK (
        (kind = 'DIRECT' AND user_low_id IS NOT NULL AND user_high_id IS NOT NULL
         AND user_low_id < user_high_id AND wish_item_id IS NULL)
        OR (kind = 'SECRET' AND user_low_id IS NULL AND user_high_id IS NULL AND wish_item_id IS NOT NULL))
) ENGINE=InnoDB;

CREATE TABLE conversation_members (
    conversation_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    joined_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (conversation_id, user_id),
    FOREIGN KEY (conversation_id) REFERENCES conversations(id),
    FOREIGN KEY (user_id) REFERENCES users(id),
    INDEX ix_member_user (user_id, conversation_id)
) ENGINE=InnoDB;

CREATE TABLE messages (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    conversation_id BIGINT NOT NULL,
    sender_id BIGINT NOT NULL,
    client_message_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    body VARCHAR(2000) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uq_message_retry (conversation_id, sender_id, client_message_id),
    FOREIGN KEY (conversation_id, sender_id) REFERENCES conversation_members(conversation_id, user_id),
    INDEX ix_message_history (conversation_id, id),
    CONSTRAINT ck_message_body CHECK (CHAR_LENGTH(TRIM(body)) BETWEEN 1 AND 2000)
) ENGINE=InnoDB;

-- Last: readiness never reports success for a partially executed installation.
CREATE TABLE schema_version (
    version INT PRIMARY KEY,
    installed_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
) ENGINE=InnoDB;
INSERT INTO schema_version(version) VALUES (1);
