-- Dev/demo-only: point the demo links at this environment's shop origin.
-- Flyway substitutes ${shopOrigin} from RELAY_SHOP_ORIGIN; the default keeps
-- the links on the local demo shop (http://localhost:4173), and the deployed
-- demo sets it to the public shop URL. Production never runs db/dev.
UPDATE tracking_link
SET destination_url = '${shopOrigin}/jackets/alpine'
WHERE token IN ('demoAcme0001', 'demoAcme0002');
