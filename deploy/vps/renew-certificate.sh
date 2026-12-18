#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "$0")"
test -n "${RENEWED_LINEAGE:?Certbot deploy hook required}"
test -f "$RENEWED_LINEAGE/fullchain.pem"
test -f "$RENEWED_LINEAGE/privkey.pem"
install -d -m 700 tls
install -m 644 "$RENEWED_LINEAGE/fullchain.pem" tls/fullchain.pem
install -m 600 "$RENEWED_LINEAGE/privkey.pem" tls/privkey.pem
docker compose --env-file .env.production -f compose.yml exec -T web nginx -t
docker compose --env-file .env.production -f compose.yml exec -T web nginx -s reload
