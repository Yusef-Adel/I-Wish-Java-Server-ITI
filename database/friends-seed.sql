
USE iwish;

SET time_zone = '+00:00';

START TRANSACTION;

INSERT IGNORE INTO users (username, email, display_name, birth_date, password_hash) VALUES
('friendsdemo', 'friendsdemo@example.com', 'Friends Demo', '2004-03-15', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),

('friend_01', 'friend01@example.com', 'Maya Hassan', '2003-01-12', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('friend_02', 'friend02@example.com', 'Sara Ahmed', '2002-05-21', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('friend_03', 'friend03@example.com', 'Nour Ali', '2004-08-09', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('friend_04', 'friend04@example.com', 'Laila Mohamed', '2003-11-17', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('friend_05', 'friend05@example.com', 'Jana Samir', '2002-02-28', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('friend_06', 'friend06@example.com', 'Farida Adel', '2004-06-14', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('friend_07', 'friend07@example.com', 'Malak Ibrahim', '2003-09-03', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('friend_08', 'friend08@example.com', 'Yasmin Tarek', '2002-12-19', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('friend_09', 'friend09@example.com', 'Hana Mostafa', '2004-04-25', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('friend_10', 'friend10@example.com', 'Mariam Khaled', '2003-07-07', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('friend_11', 'friend11@example.com', 'Omar Hassan', '2002-10-13', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('friend_12', 'friend12@example.com', 'Youssef Ali', '2004-01-30', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('friend_13', 'friend13@example.com', 'Adam Mohamed', '2003-03-22', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('friend_14', 'friend14@example.com', 'Ali Samy', '2002-06-05', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('friend_15', 'friend15@example.com', 'Karim Ashraf', '2004-09-18', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('friend_16', 'friend16@example.com', 'Ola Mahmoud', '2003-12-02', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('friend_17', 'friend17@example.com', 'Salma Wael', '2002-04-11', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('friend_18', 'friend18@example.com', 'Reem Hany', '2004-07-26', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('friend_19', 'friend19@example.com', 'Nada Amr', '2003-10-08', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('friend_20', 'friend20@example.com', 'Hassan Fathy', '2002-01-16', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('friend_21', 'friend21@example.com', 'Amr Sameh', '2004-05-04', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('friend_22', 'friend22@example.com', 'Seif Ahmed', '2003-08-20', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('friend_23', 'friend23@example.com', 'Mina Nabil', '2002-11-29', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('friend_24', 'friend24@example.com', 'Ziad Tamer', '2004-02-07', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('friend_25', 'friend25@example.com', 'Tamer Adel', '2003-06-23', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),

('incoming_01', 'incoming01@example.com', 'Dina Hassan', '2004-03-09', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('incoming_02', 'incoming02@example.com', 'Rana Ahmed', '2003-05-15', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('incoming_03', 'incoming03@example.com', 'Hadeer Ali', '2002-08-27', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('incoming_04', 'incoming04@example.com', 'Menna Samir', '2004-11-06', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('incoming_05', 'incoming05@example.com', 'Nada Mostafa', '2003-02-18', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),

('outgoing_01', 'outgoing01@example.com', 'Yara Mahmoud', '2002-04-02', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('outgoing_02', 'outgoing02@example.com', 'Lina Tarek', '2004-07-13', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('outgoing_03', 'outgoing03@example.com', 'Mariam Ashraf', '2003-10-24', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('outgoing_04', 'outgoing04@example.com', 'Salma Nabil', '2002-12-11', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('outgoing_05', 'outgoing05@example.com', 'Farah Khaled', '2004-09-30', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs=');

INSERT IGNORE INTO users (username, email, display_name, birth_date, password_hash) VALUES
('available_01', 'available01@example.com', 'Salma Ibrahim', '2003-04-12', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('available_02', 'available02@example.com', 'Omar Tarek', '2002-07-19', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('available_03', 'available03@example.com', 'Mariam Adel', '2004-02-25', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('available_04', 'available04@example.com', 'Youssef Samir', '2003-09-08', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs='),
('available_05', 'available05@example.com', 'Nour Khaled', '2002-11-16', 'pbkdf2-sha256$600000$byqRxNjjWxB6yUJuXY8BOw==$CIewhTaIYTyn1Fij+69sTRv8tivKEcnR2jSPLLMLlgs=');

DELETE f
FROM friendships f
JOIN users main_user
    ON main_user.id IN (f.user_low_id, f.user_high_id)
JOIN users other_user
    ON other_user.id = IF(
        f.user_low_id = main_user.id,
        f.user_high_id,
        f.user_low_id
    )
WHERE main_user.username = 'friendsdemo'
  AND (
      other_user.username REGEXP '^friend_[0-9]{2}$'
      OR other_user.username REGEXP '^incoming_[0-9]{2}$'
      OR other_user.username REGEXP '^outgoing_[0-9]{2}$'
  );

INSERT INTO friendships (user_low_id, user_high_id, requested_by, status)
SELECT
    LEAST(main_user.id, friend_user.id),
    GREATEST(main_user.id, friend_user.id),
    friend_user.id,
    'ACCEPTED'
FROM users main_user
JOIN users friend_user
    ON friend_user.username REGEXP '^friend_[0-9]{2}$'
WHERE main_user.username = 'friendsdemo';

INSERT INTO friendships (user_low_id, user_high_id, requested_by, status)
SELECT
    LEAST(main_user.id, request_user.id),
    GREATEST(main_user.id, request_user.id),
    request_user.id,
    'PENDING'
FROM users main_user
JOIN users request_user
    ON request_user.username REGEXP '^incoming_[0-9]{2}$'
WHERE main_user.username = 'friendsdemo';

INSERT INTO friendships (user_low_id, user_high_id, requested_by, status)
SELECT
    LEAST(main_user.id, request_user.id),
    GREATEST(main_user.id, request_user.id),
    main_user.id,
    'PENDING'
FROM users main_user
JOIN users request_user
    ON request_user.username REGEXP '^outgoing_[0-9]{2}$'
WHERE main_user.username = 'friendsdemo';

COMMIT;
