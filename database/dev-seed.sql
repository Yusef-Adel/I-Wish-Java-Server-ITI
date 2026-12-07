-- Optional fictional catalog only. Explicitly run after schema.sql; no usable accounts/passwords.
USE iwish;
START TRANSACTION;
INSERT INTO catalog_items (name, description, price) VALUES
('Demo headphones', 'Fictional development item; not a real offer.', 1200.00),
('Demo backpack', 'Fictional development item; not a real offer.', 800.00),
('Demo book', 'Fictional development item; not a real offer.', 250.00);
COMMIT;
-- Run once; repeating intentionally inserts additional sample items.
