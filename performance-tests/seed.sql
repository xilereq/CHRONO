BEGIN;

CREATE EXTENSION IF NOT EXISTS pgcrypto;

INSERT INTO roles (name) VALUES
                             ('ROLE_EMPLOYEE'),
                             ('ROLE_MANAGER'),
                             ('ROLE_HR'),
                             ('ROLE_ADMIN')
    ON CONFLICT (name) DO NOTHING;

WITH pwd AS (
    SELECT crypt('password123', gen_salt('bf')) AS hash
)
INSERT INTO users (
    name,
    surname,
    email,
    password_hash,
    force_password_change,
    is_active,
    employment_start_date
)
SELECT
    'TestName' || gs.i,
    'TestSurname' || gs.i,
    'testuser' || gs.i || '@chrono.pl',
    pwd.hash,
    false,
    true,
    DATE '2024-01-01'
FROM generate_series(1, 200) AS gs(i)
         CROSS JOIN pwd
    ON CONFLICT (email) DO UPDATE SET
    password_hash = EXCLUDED.password_hash,
    force_password_change = false,
    is_active = true,
    employment_start_date = COALESCE(users.employment_start_date, EXCLUDED.employment_start_date);

DELETE FROM user_roles
WHERE user_id IN (
    SELECT user_id FROM users WHERE email ~ '^testuser([1-9]|[1-9][0-9]|1[0-9]{2}|200)@chrono\.pl$'
    );

INSERT INTO user_roles (user_id, role_id)
SELECT u.user_id, r.id
FROM generate_series(1, 20) AS gs(i)
         JOIN users u ON u.email = 'testuser' || gs.i || '@chrono.pl'
         JOIN roles r ON r.name = 'ROLE_MANAGER'
    ON CONFLICT (user_id, role_id) DO NOTHING;

INSERT INTO user_roles (user_id, role_id)
SELECT u.user_id, r.id
FROM generate_series(21, 200) AS gs(i)
         JOIN users u ON u.email = 'testuser' || gs.i || '@chrono.pl'
         JOIN roles r ON r.name = 'ROLE_EMPLOYEE'
    ON CONFLICT (user_id, role_id) DO NOTHING;

UPDATE users
SET manager_id = NULL
WHERE email IN (
    SELECT 'testuser' || i || '@chrono.pl' FROM generate_series(1, 20) AS i
);

WITH hierarchy AS (
    SELECT
        emp.user_id AS emp_id,
        mgr.user_id AS mgr_id
    FROM generate_series(21, 200) AS gs(i)
             JOIN users emp ON emp.email = 'testuser' || gs.i || '@chrono.pl'
             JOIN users mgr ON mgr.email = 'testuser' || (((gs.i - 21) / 9) + 1) || '@chrono.pl'
)
UPDATE users u
SET manager_id = h.mgr_id
    FROM hierarchy h
WHERE u.user_id = h.emp_id;

INSERT INTO policy (name, daily_hours, max_daily_hours, max_weekly_hours, rounding_minutes)
SELECT 'Standard 8h', 8, 12, 48, 480
    WHERE NOT EXISTS (SELECT 1 FROM policy WHERE name = 'Standard 8h');

UPDATE policy
SET rounding_minutes = 480
WHERE name = 'Standard 8h';

INSERT INTO policy_working_days (policy_id, day_of_week)
SELECT p.policy_id, d.dow
FROM (SELECT policy_id FROM policy WHERE name = 'Standard 8h' ORDER BY policy_id LIMIT 1) p
         CROSS JOIN generate_series(1, 5) AS d(dow)
WHERE NOT EXISTS (
    SELECT 1 FROM policy_working_days pwd
    WHERE pwd.policy_id = p.policy_id AND pwd.day_of_week = d.dow
);

INSERT INTO users_policy (user_id, policy_id, valid_from, valid_to)
SELECT
    u.user_id,
    p.policy_id,
    DATE '2024-01-01',
    NULL
FROM generate_series(1, 200) AS gs(i)
         JOIN users u ON u.email = 'testuser' || gs.i || '@chrono.pl'
         CROSS JOIN (SELECT policy_id FROM policy WHERE name = 'Standard 8h' ORDER BY policy_id LIMIT 1) p
WHERE NOT EXISTS (
    SELECT 1 FROM users_policy up WHERE up.user_id = u.user_id
);

DELETE FROM leave_log WHERE user_id IN (SELECT user_id FROM users WHERE email LIKE 'testuser%@chrono.pl');
DELETE FROM overtime_archive WHERE user_id IN (SELECT user_id FROM users WHERE email LIKE 'testuser%@chrono.pl');
DELETE FROM work_log_request WHERE employee_id IN (SELECT user_id FROM users WHERE email LIKE 'testuser%@chrono.pl');
DELETE FROM work_log WHERE user_id IN (SELECT user_id FROM users WHERE email LIKE 'testuser%@chrono.pl');
DELETE FROM application WHERE employee_id IN (SELECT user_id FROM users WHERE email LIKE 'testuser%@chrono.pl');
DELETE FROM notifications WHERE user_id IN (SELECT user_id FROM users WHERE email LIKE 'testuser%@chrono.pl');

INSERT INTO work_log (user_id, start_time, end_time, is_settled, pending_correction, location_type)
SELECT
    u.user_id,
    TIMESTAMP '2026-01-15 08:00:00',
    TIMESTAMP '2026-01-15 16:00:00',
    true,
    false,
    'OFFICE'
FROM generate_series(1, 200) AS gs(i)
         JOIN users u ON u.email = 'testuser' || gs.i || '@chrono.pl';

INSERT INTO application (employee_id, reviewer_id, type, status, start_date, end_date, reason, creation_date_time, duration_seconds)
SELECT
    emp.user_id,
    emp.manager_id,
    'HOME_OFFICE',
    'PENDING',
    DATE '2027-02-01',
    DATE '2027-02-01',
    'Wniosek startowy z seed.sql',
    NOW(),
    28800
FROM generate_series(21, 200) AS gs(i)
         JOIN users emp ON emp.email = 'testuser' || gs.i || '@chrono.pl';

COMMIT;
