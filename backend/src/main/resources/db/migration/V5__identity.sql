-- Milestone 4: console operators and the short-lived tokens they use.

CREATE TABLE admin_user (
  id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  email          VARCHAR(190) NOT NULL,
  display_name   VARCHAR(120) NOT NULL,
  password_hash  VARCHAR(100) NOT NULL,          -- BCrypt, never plain text
  role           ENUM('ADMIN','VIEWER') NOT NULL DEFAULT 'VIEWER',
  active         BOOLEAN NOT NULL DEFAULT 1,
  created_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),

  UNIQUE KEY uq_admin_user_email (email)
) ENGINE=InnoDB;

-- SESSION tokens authenticate API calls in the Authorization header.
-- STREAM tokens are short-lived, read-only tickets for the SSE URL.
CREATE TABLE auth_token (
  id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  user_id     BIGINT UNSIGNED NOT NULL,
  token_hash  CHAR(64)        NOT NULL,          -- SHA-256 of the raw token
  kind        ENUM('SESSION','STREAM') NOT NULL,
  expires_at  DATETIME(3)     NOT NULL,
  created_at  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  revoked_at  DATETIME(3)     NULL,

  UNIQUE KEY uq_auth_token_hash (token_hash),
  KEY idx_auth_token_expiry (expires_at),
  CONSTRAINT fk_auth_token_user FOREIGN KEY (user_id) REFERENCES admin_user(id)
) ENGINE=InnoDB;
