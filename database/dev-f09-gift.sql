-- MANUAL DEVELOPMENT FIXTURE ONLY. Not a migration, startup task, or F08 implementation.
-- Register demo_recipient and demo_contributor through the real F01 UI/API first.
-- Edit ONLY these usernames if using different explicitly fictional development accounts.
-- Run this file as one batch, stop/ROLLBACK on any error. Never run against real user data.
USE iwish;
SET @f09_owner=(SELECT id FROM users WHERE username='demo_recipient');
SET @f09_friend=(SELECT id FROM users WHERE username='demo_contributor');
START TRANSACTION;
INSERT INTO wishlists(owner_id)
SELECT @f09_owner WHERE @f09_owner IS NOT NULL
AND NOT EXISTS (SELECT 1 FROM wishlists WHERE owner_id=@f09_owner);
UPDATE wishlists SET status='ACTIVE' WHERE owner_id=@f09_owner AND status='DELETED';
SET @f09_list=(SELECT id FROM wishlists WHERE owner_id=@f09_owner AND status='ACTIVE');
INSERT INTO catalog_items(name,description,price) VALUES
('F09 fictional greeting gift','Manually seeded completed gift for receiver/video development before F08 lands.',10.00);
SET @f09_catalog=LAST_INSERT_ID();
INSERT INTO wish_items(wishlist_id,catalog_item_id,target_amount,status)
VALUES (@f09_list,@f09_catalog,10.00,'FUNDED');
SET @f09_wish=LAST_INSERT_ID();
INSERT INTO contribution_requests(contributor_id,idempotency_key,request_hash)
VALUES (@f09_friend,CONCAT('f09-demo-',UUID()),UNHEX(SHA2('manual development fixture',256)));
SET @f09_request=LAST_INSERT_ID();
INSERT INTO contributions(request_id,wish_item_id,amount) VALUES (@f09_request,@f09_wish,10.00);
INSERT INTO gift_completions(wish_item_id,trigger_request_id) VALUES (@f09_wish,@f09_request);
SET @f09_gift=LAST_INSERT_ID();
INSERT INTO notifications(recipient_id,completion_id,kind) VALUES
(@f09_owner,@f09_gift,'GIFT_RECEIVED'),(@f09_friend,@f09_gift,'GIFT_FUNDED');
COMMIT;
SELECT @f09_gift AS fictional_gift_id;
