CREATE TABLE click (
  id                BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  click_id          CHAR(38)     NOT NULL,          -- ulid + '.' + hmac
  program_id        BIGINT UNSIGNED NOT NULL,
  partner_id        BIGINT UNSIGNED NOT NULL,
  tracking_link_id  BIGINT UNSIGNED NOT NULL,
  visitor_key       CHAR(64)     NOT NULL,          -- hash, never raw PII
  destination_url   VARCHAR(2048) NOT NULL,
  referer           VARCHAR(1024) NULL,
  user_agent        VARCHAR(512)  NULL,
  ip_hash           CHAR(64)      NULL,
  device_type       ENUM('DESKTOP','MOBILE','TABLET','BOT','UNKNOWN')
                    NOT NULL DEFAULT 'UNKNOWN',
  sub1              VARCHAR(120) NULL,
  sub2              VARCHAR(120) NULL,
  sub3              VARCHAR(120) NULL,
  is_bot            BOOLEAN      NOT NULL DEFAULT 0,
  attributable      BOOLEAN      NOT NULL DEFAULT 0, -- set when a pageload matches
  dedupe_bucket     BIGINT UNSIGNED NOT NULL,        -- floor(epochSeconds / 1800)
  occurred_at       DATETIME(3)  NOT NULL,

  UNIQUE KEY uq_click_id     (click_id),
  UNIQUE KEY uq_click_dedupe (program_id, partner_id, visitor_key, dedupe_bucket),
  KEY idx_click_window (program_id, occurred_at),
  KEY idx_click_visitor (program_id, visitor_key, occurred_at)
) ENGINE=InnoDB;

CREATE TABLE pageload (
  id           BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  program_id   BIGINT UNSIGNED NOT NULL,
  click_id     CHAR(38)   NULL,
  visitor_key  CHAR(64)   NOT NULL,
  url          VARCHAR(2048) NOT NULL,
  referer      VARCHAR(1024) NULL,
  occurred_at  DATETIME(3) NOT NULL,
  KEY idx_pageload_program (program_id, occurred_at),
  KEY idx_pageload_visitor (program_id, visitor_key, occurred_at)
) ENGINE=InnoDB;