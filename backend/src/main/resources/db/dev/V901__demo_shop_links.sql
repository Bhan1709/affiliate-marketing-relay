-- Dev-only: point the demo links at the local demo shop (never production).
UPDATE tracking_link
SET destination_url = 'http://localhost:4173/jackets/alpine'
WHERE token IN ('demoAcme0001', 'demoAcme0002');