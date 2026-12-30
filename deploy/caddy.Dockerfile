# syntax=docker/dockerfile:1
# Caddy terminates TLS and routes: the console's static build on the relay
# domain, the demo shop on the shop domain, everything /api/v1, /c and /tag.js
# to the backend. Building the console here keeps the deployment to one
# `docker compose build`.
FROM node:26-alpine AS console
WORKDIR /console
COPY console/package.json console/package-lock.json ./
RUN npm ci
COPY console/ ./
# The deployed demo runs on seeded accounts, so make them discoverable
# (locally the hint already shows because VITE dev mode is on).
ENV VITE_SHOW_DEMO_HINT=true
RUN npm run build

FROM caddy:2-alpine
COPY --from=console /console/dist /srv/console
COPY deploy/Caddyfile /etc/caddy/Caddyfile
