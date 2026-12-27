-- Dev-only demo operators. Password for both accounts: relay-demo-123
-- The hashes are BCrypt (cost 10); production never runs this file.
INSERT INTO admin_user (email, display_name, password_hash, role, active)
VALUES
  ('admin@relay.test', 'Demo Admin',
   '$2a$10$ZYjjbReSagWyE6/Wg4EnZuSjYyQMnYJnKZ77UVnWF0t1jyNbRGc3W', 'ADMIN', 1),
  ('viewer@relay.test', 'Demo Viewer',
   '$2a$10$1x5IV8tKJmJe.LY2LhIYOOdMfTueeGHIvzMh2/rpMVoDLrNy7x3Gy', 'VIEWER', 1);
