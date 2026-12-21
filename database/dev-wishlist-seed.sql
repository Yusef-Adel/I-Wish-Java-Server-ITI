-- i-Wish DEVELOPMENT seed for F04 / F05 / F06 manual testing.
-- Needs schema v3 (migrations 002 + 003 applied). Fictional data only; never run on real users.
-- 1) Register your own test account in the app first, then put its USERNAME below (not the display name).
-- 2) Run the whole file in one go. It is re-runnable: it first clears ONLY the wishes/contributions of
--    your account and of friend_01..friend_03, then rebuilds them. Catalog items are added once (by name).
USE iwish;
SET time_zone = '+00:00';
SET SQL_SAFE_UPDATES = 0;   -- MySQL Workbench blocks UPDATE/DELETE without a key otherwise

SET @me_username = 'friendsdemo';

SET @hash = 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs=';  -- same hash as friends-seed.sql

-- ---------------------------------------------------------------- catalog (name decides, ids do not matter)
CREATE TEMPORARY TABLE seed_catalog (
    name VARCHAR(120), description VARCHAR(2000), price DECIMAL(12,2), image_url VARCHAR(2048), active BOOLEAN);
INSERT INTO seed_catalog VALUES
('Demo headphones',  'Wireless over-ear headphones.',           1200.00, 'features/catalog/headphones.png',  1),
('Demo backpack',    'Everyday backpack with a front pocket.',   800.00, 'features/catalog/backpack.png',    1),
('Demo book',        'Fictional book (no picture on purpose).',  250.00, NULL,                               1),
('Smart watch',      'Fitness tracker with a colour screen.',   3500.00, 'features/catalog/smart-watch.png', 1),
('Running sneakers', 'Light everyday running shoes.',           2200.00, 'features/catalog/sneakers.png',    1),
('Coffee maker',     'Small drip coffee maker.',                1800.00, 'features/catalog/coffee-maker.png',1),
('Instant camera',   'Instant photo camera.',                   2800.00, 'features/catalog/camera.png',      1),
('Bluetooth speaker','Portable speaker.',                        950.00, 'features/catalog/speaker.png',     1),
('Perfume gift set', 'Perfume gift set.',                       1600.00, 'features/catalog/perfume.png',     1),
('Sunglasses',       'Classic sunglasses.',                      700.00, 'features/catalog/sunglasses.png',  1),
('Desk lamp',        'Adjustable desk lamp.',                    450.00, 'features/catalog/desk-lamp.png',   1),
('Game controller',  'Wireless game controller.',               1500.00, 'features/catalog/controller.png',  1),
('Yoga mat',         'Non-slip yoga mat.',                       400.00, 'features/catalog/yoga-mat.png',    1),
('Board game',       'Family board game (no picture on purpose).',600.00, NULL,                              1),
('Retired mug',      'Inactive item: must NOT appear in the catalog.',150.00,'features/catalog/yoga-mat.png',0);

INSERT INTO catalog_items (name, description, price, image_url, active)
SELECT s.name, s.description, s.price, s.image_url, s.active FROM seed_catalog s
WHERE NOT EXISTS (SELECT 1 FROM catalog_items c WHERE c.name = s.name);

UPDATE catalog_items c JOIN seed_catalog s ON s.name = c.name
SET c.image_url = s.image_url, c.active = s.active;

-- ---------------------------------------------------------------- users, friendships, wishlists
INSERT IGNORE INTO users (username, email, display_name, birth_date, password_hash) VALUES
('friend_01', 'friend01@example.com', 'Maya Hassan', '2003-01-12', @hash),
('friend_02', 'friend02@example.com', 'Sara Ahmed',  '2002-05-21', @hash),
('friend_03', 'friend03@example.com', 'Nour Ali',    '2004-08-09', @hash);

SET @me = (SELECT id FROM users WHERE username = @me_username);
-- stops the script with an error here if the username above does not exist
CREATE TEMPORARY TABLE seed_guard (my_id BIGINT NOT NULL);
INSERT INTO seed_guard VALUES (@me);

SET @f1 = (SELECT id FROM users WHERE username = 'friend_01');
SET @f2 = (SELECT id FROM users WHERE username = 'friend_02');
SET @f3 = (SELECT id FROM users WHERE username = 'friend_03');

INSERT IGNORE INTO friendships (user_low_id, user_high_id, requested_by, status)
SELECT LEAST(@me, u.id), GREATEST(@me, u.id), @me, 'ACCEPTED' FROM users u WHERE u.id IN (@f1, @f2, @f3);
UPDATE friendships SET status = 'ACCEPTED'
WHERE (user_low_id = LEAST(@me, @f1) AND user_high_id = GREATEST(@me, @f1))
   OR (user_low_id = LEAST(@me, @f2) AND user_high_id = GREATEST(@me, @f2))
   OR (user_low_id = LEAST(@me, @f3) AND user_high_id = GREATEST(@me, @f3));

START TRANSACTION;

-- clear only the seed owners' wish data (my account + the 3 friends)
DELETE n FROM notifications n
JOIN gift_completions g ON g.id = n.completion_id
JOIN wish_items w ON w.id = g.wish_item_id
JOIN wishlists l ON l.id = w.wishlist_id WHERE l.owner_id IN (@me, @f1, @f2, @f3);
DELETE g FROM gift_completions g
JOIN wish_items w ON w.id = g.wish_item_id
JOIN wishlists l ON l.id = w.wishlist_id WHERE l.owner_id IN (@me, @f1, @f2, @f3);
DELETE c FROM contributions c
JOIN wish_items w ON w.id = c.wish_item_id
JOIN wishlists l ON l.id = w.wishlist_id WHERE l.owner_id IN (@me, @f1, @f2, @f3);
DELETE FROM contribution_requests WHERE idempotency_key LIKE 'seed-%';
DELETE w FROM wish_items w
JOIN wishlists l ON l.id = w.wishlist_id WHERE l.owner_id IN (@me, @f1, @f2, @f3);

INSERT IGNORE INTO wishlists (owner_id, title) VALUES (@me, 'My wishes'), (@f1, 'Maya''s wishes'), (@f2, 'Sara''s wishes'), (@f3, 'Nour''s wishes');
UPDATE wishlists SET status = 'ACTIVE' WHERE owner_id IN (@me, @f1, @f2, @f3);
SET @l_me = (SELECT id FROM wishlists WHERE owner_id = @me);
SET @l_f1 = (SELECT id FROM wishlists WHERE owner_id = @f1);
SET @l_f2 = (SELECT id FROM wishlists WHERE owner_id = @f2);
SET @l_f3 = (SELECT id FROM wishlists WHERE owner_id = @f3);

-- ---------------------------------------------------------------- MY wishlist (every state the UI can show)
-- Waiting (no money), priority 5
INSERT INTO wish_items (wishlist_id, catalog_item_id, target_amount, note, priority, status)
SELECT @l_me, c.id, c.price, 'The black ones please', 5, 'ACTIVE' FROM catalog_items c WHERE c.name = 'Demo headphones';
-- Chipping in: 1500 / 3500
INSERT INTO wish_items (wishlist_id, catalog_item_id, target_amount, note, priority, status)
SELECT @l_me, c.id, c.price, 'For my morning runs', 4, 'ACTIVE' FROM catalog_items c WHERE c.name = 'Smart watch';
SET @w_watch = LAST_INSERT_ID();
-- Almost there: 2000 / 2200
INSERT INTO wish_items (wishlist_id, catalog_item_id, target_amount, note, priority, status)
SELECT @l_me, c.id, c.price, 'Size 40', 3, 'ACTIVE' FROM catalog_items c WHERE c.name = 'Running sneakers';
SET @w_shoes = LAST_INSERT_ID();
-- Ready to unwrap: FUNDED, locked (cannot edit or remove)
INSERT INTO wish_items (wishlist_id, catalog_item_id, target_amount, note, priority, status)
SELECT @l_me, c.id, c.price, 'Birthday dream gift', 5, 'FUNDED' FROM catalog_items c WHERE c.name = 'Instant camera';
SET @w_camera = LAST_INSERT_ID();
-- Tiny contribution: 100 / 1600 (the progress bar must still show 1 segment)
INSERT INTO wish_items (wishlist_id, catalog_item_id, target_amount, note, priority, status)
SELECT @l_me, c.id, c.price, '', 2, 'ACTIVE' FROM catalog_items c WHERE c.name = 'Perfume gift set';
SET @w_perfume = LAST_INSERT_ID();
-- No priority, no note
INSERT INTO wish_items (wishlist_id, catalog_item_id, target_amount, note, priority, status)
SELECT @l_me, c.id, c.price, '', 0, 'ACTIVE' FROM catalog_items c WHERE c.name = 'Demo backpack';
-- No picture -> gift icon placeholder
INSERT INTO wish_items (wishlist_id, catalog_item_id, target_amount, note, priority, status)
SELECT @l_me, c.id, c.price, 'Any edition is fine', 1, 'ACTIVE' FROM catalog_items c WHERE c.name = 'Demo book';
-- Long note (500 chars max is tested in the checklist)
INSERT INTO wish_items (wishlist_id, catalog_item_id, target_amount, note, priority, status)
SELECT @l_me, c.id, c.price, 'Polarized lenses, dark frame, medium size. Please nothing too shiny, I lose sunglasses all the time so a case would be great too.', 1, 'ACTIVE' FROM catalog_items c WHERE c.name = 'Sunglasses';
-- REMOVED: must not be shown anywhere
INSERT INTO wish_items (wishlist_id, catalog_item_id, target_amount, note, priority, status)
SELECT @l_me, c.id, c.price, 'removed earlier', 3, 'REMOVED' FROM catalog_items c WHERE c.name = 'Desk lamp';

-- contributions to MY wishes (made by friends)
INSERT INTO contribution_requests (contributor_id, idempotency_key, request_hash) VALUES (@f1, 'seed-me-watch-f1', UNHEX(SHA2('seed-me-watch-f1', 256)));
INSERT INTO contributions (request_id, wish_item_id, amount) VALUES (LAST_INSERT_ID(), @w_watch, 1000.00);
INSERT INTO contribution_requests (contributor_id, idempotency_key, request_hash) VALUES (@f2, 'seed-me-watch-f2', UNHEX(SHA2('seed-me-watch-f2', 256)));
INSERT INTO contributions (request_id, wish_item_id, amount) VALUES (LAST_INSERT_ID(), @w_watch, 500.00);

INSERT INTO contribution_requests (contributor_id, idempotency_key, request_hash) VALUES (@f1, 'seed-me-shoes-f1', UNHEX(SHA2('seed-me-shoes-f1', 256)));
INSERT INTO contributions (request_id, wish_item_id, amount) VALUES (LAST_INSERT_ID(), @w_shoes, 2000.00);

INSERT INTO contribution_requests (contributor_id, idempotency_key, request_hash) VALUES (@f3, 'seed-me-perfume-f3', UNHEX(SHA2('seed-me-perfume-f3', 256)));
INSERT INTO contributions (request_id, wish_item_id, amount) VALUES (LAST_INSERT_ID(), @w_perfume, 100.00);

INSERT INTO contribution_requests (contributor_id, idempotency_key, request_hash) VALUES (@f1, 'seed-me-camera-f1', UNHEX(SHA2('seed-me-camera-f1', 256)));
INSERT INTO contributions (request_id, wish_item_id, amount) VALUES (LAST_INSERT_ID(), @w_camera, 1800.00);
INSERT INTO contribution_requests (contributor_id, idempotency_key, request_hash) VALUES (@f3, 'seed-me-camera-f3', UNHEX(SHA2('seed-me-camera-f3', 256)));
SET @r_camera = LAST_INSERT_ID();
INSERT INTO contributions (request_id, wish_item_id, amount) VALUES (@r_camera, @w_camera, 1000.00);
-- the camera is complete: completion + notifications (Notifications screen / gift reveal)
INSERT INTO gift_completions (wish_item_id, trigger_request_id) VALUES (@w_camera, @r_camera);
SET @g_camera = LAST_INSERT_ID();
INSERT INTO notifications (recipient_id, completion_id, kind) VALUES
(@me, @g_camera, 'GIFT_RECEIVED'), (@f1, @g_camera, 'GIFT_FUNDED'), (@f3, @g_camera, 'GIFT_FUNDED');

-- ---------------------------------------------------------------- FRIENDS' wishlists (for F05 friend view)
-- Maya: partly funded (me + Sara), untouched, and a funded one
INSERT INTO wish_items (wishlist_id, catalog_item_id, target_amount, note, priority, status)
SELECT @l_f1, c.id, c.price, 'For the beach trip', 4, 'ACTIVE' FROM catalog_items c WHERE c.name = 'Bluetooth speaker';
SET @w_speaker = LAST_INSERT_ID();
INSERT INTO wish_items (wishlist_id, catalog_item_id, target_amount, note, priority, status)
SELECT @l_f1, c.id, c.price, '', 2, 'ACTIVE' FROM catalog_items c WHERE c.name = 'Yoga mat';
INSERT INTO wish_items (wishlist_id, catalog_item_id, target_amount, note, priority, status)
SELECT @l_f1, c.id, c.price, 'Already covered, thank you all!', 5, 'FUNDED' FROM catalog_items c WHERE c.name = 'Game controller';
SET @w_pad = LAST_INSERT_ID();
-- Sara: one untouched, one partly funded, one without picture
INSERT INTO wish_items (wishlist_id, catalog_item_id, target_amount, note, priority, status)
SELECT @l_f2, c.id, c.price, '', 3, 'ACTIVE' FROM catalog_items c WHERE c.name = 'Sunglasses';
INSERT INTO wish_items (wishlist_id, catalog_item_id, target_amount, note, priority, status)
SELECT @l_f2, c.id, c.price, 'Game night!', 0, 'ACTIVE' FROM catalog_items c WHERE c.name = 'Board game';
SET @w_board = LAST_INSERT_ID();
-- Nour: a single wish, so a short list can be checked too
INSERT INTO wish_items (wishlist_id, catalog_item_id, target_amount, note, priority, status)
SELECT @l_f3, c.id, c.price, '', 1, 'ACTIVE' FROM catalog_items c WHERE c.name = 'Demo book';

INSERT INTO contribution_requests (contributor_id, idempotency_key, request_hash) VALUES (@me, 'seed-f1-speaker-me', UNHEX(SHA2('seed-f1-speaker-me', 256)));
INSERT INTO contributions (request_id, wish_item_id, amount) VALUES (LAST_INSERT_ID(), @w_speaker, 300.00);
INSERT INTO contribution_requests (contributor_id, idempotency_key, request_hash) VALUES (@f2, 'seed-f1-speaker-f2', UNHEX(SHA2('seed-f1-speaker-f2', 256)));
INSERT INTO contributions (request_id, wish_item_id, amount) VALUES (LAST_INSERT_ID(), @w_speaker, 200.00);

INSERT INTO contribution_requests (contributor_id, idempotency_key, request_hash) VALUES (@f2, 'seed-f1-pad-f2', UNHEX(SHA2('seed-f1-pad-f2', 256)));
INSERT INTO contributions (request_id, wish_item_id, amount) VALUES (LAST_INSERT_ID(), @w_pad, 1000.00);
INSERT INTO contribution_requests (contributor_id, idempotency_key, request_hash) VALUES (@me, 'seed-f1-pad-me', UNHEX(SHA2('seed-f1-pad-me', 256)));
SET @r_pad = LAST_INSERT_ID();
INSERT INTO contributions (request_id, wish_item_id, amount) VALUES (@r_pad, @w_pad, 500.00);
INSERT INTO gift_completions (wish_item_id, trigger_request_id) VALUES (@w_pad, @r_pad);
SET @g_pad = LAST_INSERT_ID();
INSERT INTO notifications (recipient_id, completion_id, kind) VALUES
(@f1, @g_pad, 'GIFT_RECEIVED'), (@me, @g_pad, 'GIFT_FUNDED'), (@f2, @g_pad, 'GIFT_FUNDED');

INSERT INTO contribution_requests (contributor_id, idempotency_key, request_hash) VALUES (@f3, 'seed-f2-board-f3', UNHEX(SHA2('seed-f2-board-f3', 256)));
INSERT INTO contributions (request_id, wish_item_id, amount) VALUES (LAST_INSERT_ID(), @w_board, 250.00);

COMMIT;

-- quick look at the result
SELECT u.username, c.name, w.status, w.priority, w.target_amount,
       COALESCE((SELECT SUM(k.amount) FROM contributions k WHERE k.wish_item_id = w.id), 0) AS funded
FROM wish_items w
JOIN wishlists l ON l.id = w.wishlist_id
JOIN users u ON u.id = l.owner_id
JOIN catalog_items c ON c.id = w.catalog_item_id
WHERE l.owner_id IN (@me, @f1, @f2, @f3)
ORDER BY u.username, w.id;
