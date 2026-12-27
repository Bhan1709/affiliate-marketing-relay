CREATE TABLE conversion (
  id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  program_id     BIGINT UNSIGNED NOT NULL,
  event_type_id  BIGINT UNSIGNED NOT NULL,
  order_ref      VARCHAR(190) NOT NULL,
  amount         DECIMAL(18,4) NOT NULL,
  currency       CHAR(3)      NOT NULL,
  click_id       CHAR(33)     NULL,          -- what the tag read from its cookie; may be absent
  source         ENUM('TAG','SERVER') NOT NULL,
  status         ENUM('PENDING','ATTRIBUTED','REJECTED','REVERSED')
                 NOT NULL DEFAULT 'PENDING',
  occurred_at    DATETIME(3)  NOT NULL,      -- when the shop says the sale happened
  received_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),

  UNIQUE KEY uq_conversion_order (program_id, event_type_id, order_ref),
  KEY idx_conversion_click (click_id),
  KEY idx_conversion_program_time (program_id, occurred_at),
  KEY idx_conversion_status (program_id, status),
  CONSTRAINT fk_conversion_program FOREIGN KEY (program_id) REFERENCES program(id),
  CONSTRAINT fk_conversion_event FOREIGN KEY (event_type_id) REFERENCES event_type(id)
) ENGINE=InnoDB;

CREATE TABLE conversion_item (
  id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  conversion_id  BIGINT UNSIGNED NOT NULL,
  sku            VARCHAR(120) NOT NULL,
  quantity       INT UNSIGNED NOT NULL,
  price          DECIMAL(18,4) NOT NULL,
  CONSTRAINT fk_item_conversion FOREIGN KEY (conversion_id) REFERENCES conversion(id)
) ENGINE=InnoDB;

CREATE TABLE outbox_event (
  id              BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  event_type      VARCHAR(60) NOT NULL,       -- CONVERSION_RECEIVED
  aggregate_id    BIGINT UNSIGNED NOT NULL,   -- conversion.id
  status          ENUM('NEW','DONE','FAILED') NOT NULL DEFAULT 'NEW',
  attempts        INT UNSIGNED NOT NULL DEFAULT 0,
  next_attempt_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  created_at      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  processed_at    DATETIME(3) NULL,
  last_error      VARCHAR(1000) NULL,

  UNIQUE KEY uq_outbox_event (event_type, aggregate_id),
  KEY idx_outbox_ready (status, next_attempt_at, id),
  KEY idx_outbox_aggregate (aggregate_id)
) ENGINE=InnoDB;