# syntax=docker/dockerfile:1
FROM node:26-alpine
WORKDIR /app
COPY demo-store/ ./
# Behind Caddy the shop's origin proxies /api/v1 and /tag.js to the backend,
# so the shop can use same-origin relative URLs. Empty means relative.
# (Left unset, server.mjs defaults to http://localhost:8080 for local dev.)
ENV RELAY_ORIGIN=
EXPOSE 4173
CMD ["node", "server.mjs"]
