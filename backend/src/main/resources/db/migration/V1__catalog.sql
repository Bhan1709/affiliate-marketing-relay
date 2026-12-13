CREATE TABLE program (
  id                     BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  name                   VARCHAR(120)  NOT NULL,
  slug                   VARCHAR(60)   NOT NULL UNIQUE,
  tracking_domain        VARCHAR(190)  NOT NULL,   -- go.acme.test
  site_domain            VARCHAR(190)  NOT NULL,   -- shop.acme.test
  referral_window_days   INT UNSIGNED  NOT NULL DEFAULT 30,
  default_credit_policy  ENUM('LAST_CLICK','FIRST_CLICK','LAST_TO_CART')
                         NOT NULL DEFAULT 'LAST_CLICK',
  currency_code          CHAR(3)       NOT NULL DEFAULT 'USD',
  created_at             DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
) ENGINE=InnoDB;

CREATE TABLE partner (
  id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  program_id  BIGINT UNSIGNED NOT NULL,
  name        VARCHAR(120) NOT NULL,
  slug        VARCHAR(60)  NOT NULL,
  status      ENUM('ACTIVE','PAUSED','DECLINED') NOT NULL DEFAULT 'ACTIVE',
  UNIQUE KEY uq_partner_slug (program_id, slug),
  CONSTRAINT fk_partner_program FOREIGN KEY (program_id) REFERENCES program(id)
) ENGINE=InnoDB;

CREATE TABLE event_type (
  id               BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  program_id       BIGINT UNSIGNED NOT NULL,
  name             VARCHAR(80)  NOT NULL,   -- "Online Sale"
  kind             ENUM('SALE','LEAD','SIGNUP','CART') NOT NULL,
  default_payout   DECIMAL(18,4) NOT NULL DEFAULT 0,
  payout_currency  CHAR(3)      NOT NULL DEFAULT 'USD',
  UNIQUE KEY uq_event_name (program_id, name),
  CONSTRAINT fk_event_program FOREIGN KEY (program_id) REFERENCES program(id)
) ENGINE=InnoDB;

CREATE TABLE tracking_link (
  id               BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  program_id       BIGINT UNSIGNED NOT NULL,
  partner_id       BIGINT UNSIGNED NOT NULL,
  event_type_id    BIGINT UNSIGNED NOT NULL,
  token            CHAR(12)     NOT NULL UNIQUE,   -- /c/{token}
  destination_url  VARCHAR(2048) NOT NULL,
  campaign         VARCHAR(120) NULL,
  active           BOOLEAN      NOT NULL DEFAULT 1,
  created_at       DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  KEY idx_link_partner (partner_id),
  CONSTRAINT fk_link_program FOREIGN KEY (program_id) REFERENCES program(id),
  CONSTRAINT fk_link_partner FOREIGN KEY (partner_id) REFERENCES partner(id)
) ENGINE=InnoDB;