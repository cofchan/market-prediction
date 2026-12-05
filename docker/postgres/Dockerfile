FROM postgres:17.12-alpine
# Compose always starts as postgres. The root-only entrypoint branch never uses gosu.
RUN apk upgrade --no-cache && rm /usr/local/bin/gosu
USER postgres
