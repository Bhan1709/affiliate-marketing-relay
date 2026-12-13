-- Dev-only demo data. Never runs in production (see application-local.yml).
-- Fresh database: AUTO_INCREMENT starts at 1, so the literal ids below are stable.

INSERT INTO program
  (name, slug, tracking_domain, site_domain, referral_window_days, default_credit_policy, currency_code)
VALUES
  ('Acme Outdoors', 'acme', 'go.acme.test', 'shop.acme.test', 30, 'LAST_CLICK', 'USD');

INSERT INTO partner (program_id, name, slug, status) VALUES
  (1, 'Hiking Blog',    'hiking-blog',   'ACTIVE'),
  (1, 'Coupon Corner',  'coupon-corner', 'ACTIVE'),
  (1, 'Trail Reviews',  'trail-reviews', 'ACTIVE');

INSERT INTO event_type (program_id, name, kind, default_payout, payout_currency) VALUES
  (1, 'Online Sale',        'SALE',  0.0000, 'USD'),
  (1, 'Newsletter Signup',  'LEAD',  0.0000, 'USD'),
  (1, 'Add to Cart',        'CART',  0.0000, 'USD');

-- Predictable tokens so you can curl them by hand during development.
-- destination_url points at example.com until the demo store exists (Milestone 2).
INSERT INTO tracking_link
  (program_id, partner_id, event_type_id, token, destination_url, campaign, active)
VALUES
  (1, 1, 1, 'demoAcme0001', 'https://example.com/jackets/alpine', 'spring-launch', 1),
  (1, 2, 1, 'demoAcme0002', 'https://example.com/jackets/alpine', 'coupon-test',   1);