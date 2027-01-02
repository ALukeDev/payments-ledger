# syntax=docker/dockerfile:1
FROM node:24-alpine AS build
WORKDIR /source/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci
COPY api /source/api
COPY frontend ./
RUN npm run build && rm dist/mockServiceWorker.js

FROM caddy:2.11.4-alpine
RUN adduser -S -D -H site && chown -R site /config /data
USER site
COPY frontend/Caddyfile /etc/caddy/Caddyfile
COPY --from=build /source/frontend/dist /srv
HEALTHCHECK --interval=5s --timeout=3s --retries=6 \
    CMD wget -q -O /dev/null http://127.0.0.1:2019/config/
