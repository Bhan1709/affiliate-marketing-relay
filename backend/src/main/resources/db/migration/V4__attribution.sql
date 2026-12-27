-- Milestone 3: attribution decisions, the money ledger, and the settings they need.

ALTER TABLE tracking_link
  ADD COLUMN priority INT NOT NULL DEFAULT 0 AFTER campaign;

ALTER TABLE event_type
  ADD COLUMN payout_type ENUM('FLAT','PERCENT') NOT NULL DEFAULT 'FLAT'
    AFTER default_payout;

-- The tag can send its visitor id with a conversion so a sale can still be
-- attributed by visitor when the click id is missing. Nullable for old rows and
-- server-to-server reports.
ALTER TABLE conversion
  ADD COLUMN visitor_key CHAR(64) NULL AFTER click_id,
  ADD COLUMN rejection_reason VARCHAR(60) NULL AFTER status,
  ADD KEY idx_conversion_visitor (program_id, visitor_key, occurred_at);

CREATE TABLE attribution (
  id                    BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  conversion_id         BIGINT UNSIGNED NOT NULL,
  program_id            BIGINT UNSIGNED NOT NULL,
  click_id              CHAR(33)     NOT NULL,
  partner_id            BIGINT UNSIGNED NOT NULL,
  policy                ENUM('LAST_CLICK','FIRST_CLICK','LAST_TO_CART') NOT NULL,
  referral_window_days  INT UNSIGNED NOT NULL,
  payout_type           ENUM('FLAT','PERCENT') NOT NULL,
  payout_value          DECIMAL(18,4) NOT NULL,
  commission_amount     DECIMAL(18,4) NOT NULL,
  commission_currency   CHAR(3)      NOT NULL,
  decided_at            DATETIME(3)  NOT NULL,
  reason_json           JSON         NOT NULL,

  UNIQUE KEY uq_attribution_conversion (conversion_id),
  KEY idx_attribution_partner (program_id, partner_id, decided_at),
  CONSTRAINT fk_attribution_conversion FOREIGN KEY (conversion_id) REFERENCES conversion(id),
  CONSTRAINT fk_attribution_program FOREIGN KEY (program_id) REFERENCES program(id),
  CONSTRAINT fk_attribution_partner FOREIGN KEY (partner_id) REFERENCES partner(id)
) ENGINE=InnoDB;

CREATE TABLE action_ledger (
  id              BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  program_id      BIGINT UNSIGNED NOT NULL,
  partner_id      BIGINT UNSIGNED NOT NULL,
  conversion_id   BIGINT UNSIGNED NOT NULL,
  attribution_id  BIGINT UNSIGNED NOT NULL,
  kind            ENUM('CREDIT','REVERSAL') NOT NULL,
  amount          DECIMAL(18,4) NOT NULL,  -- signed: CREDIT positive, REVERSAL negative
  currency        CHAR(3)      NOT NULL,
  occurred_at     DATETIME(3)  NOT NULL,
  created_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),

  UNIQUE KEY uq_ledger_conversion_kind (conversion_id, kind),
  KEY idx_ledger_partner (program_id, partner_id, created_at),
  CONSTRAINT fk_ledger_conversion FOREIGN KEY (conversion_id) REFERENCES conversion(id),
  CONSTRAINT fk_ledger_attribution FOREIGN KEY (attribution_id) REFERENCES attribution(id)
) ENGINE=InnoDB;
