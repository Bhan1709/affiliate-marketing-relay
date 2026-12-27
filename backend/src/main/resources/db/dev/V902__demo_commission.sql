-- Dev-only: give the demo program a real commission rule so sales show money.
UPDATE event_type
SET payout_type = 'PERCENT', default_payout = 8.0000
WHERE program_id = 1 AND name = 'Online Sale';

-- The two demo links share a priority; kept in a later migration because V900
-- has already been applied locally.
UPDATE tracking_link
SET priority = 10
WHERE token = 'demoAcme0001';

UPDATE tracking_link
SET priority = 5
WHERE token = 'demoAcme0002';
