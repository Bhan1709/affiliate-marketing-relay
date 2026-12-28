# Deploying the demo

The deployed demo is one small VM (Oracle Cloud Always Free, ARM) running
everything with Docker Compose:

| Container | What it runs |
|---|---|
| `mysql` | MySQL 8.4, private to the compose network, data on a volume |
| `backend` | The Spring Boot jar (multi-stage build, non-root user) |
| `caddy` | TLS (Let's Encrypt, automatic) + routing: console on `$RELAY_DOMAIN`, demo shop on `$SHOP_DOMAIN`, `/api/v1`, `/c/*` and `/tag.js` proxied to the backend |
| `shop` | The demo shop; its pages use same-origin relative URLs that Caddy proxies to the backend, so the tag posts without any CORS dance |

## First deployment

```bash
# on the VM, in the repo checkout
cp deploy/.env.example deploy/.env
# edit deploy/.env: the two sslip.io domains for the VM's IP, database
# passwords, and `openssl rand -base64 32` for RELAY_CLICK_SECRET
docker compose -f deploy/docker-compose.yml --env-file deploy/.env build
docker compose -f deploy/docker-compose.yml --env-file deploy/.env up -d
```

Caddy obtains certificates on first request; give it a minute.

## Updating

```bash
git pull
docker compose -f deploy/docker-compose.yml --env-file deploy/.env build
docker compose -f deploy/docker-compose.yml --env-file deploy/.env up -d
```

## Honest notes about this demo environment

- The backend runs the `local` profile on purpose: the demo needs the seed
  data (program `acme`, demo links, the two demo operators). A hardened
  production install would use no seeds, real secrets management, TLS to the
  database and an admin bootstrap flow — deliberately out of scope here.
- The database lives on a compose volume on the same VM. Backups are a
  `docker run` away (`mysqldump`), not automated.
- MySQL accepts connections only from the compose network; only Caddy's 80/443
  are open to the internet.
