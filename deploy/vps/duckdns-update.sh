#!/usr/bin/env bash
set -euo pipefail
# Root-only curl config avoids exposing the DuckDNS token in process arguments.
test -r /etc/pj-poker/duckdns.curl
result=$(curl --silent --show-error --fail --config /etc/pj-poker/duckdns.curl)
test "$result" = OK || { echo 'DuckDNS update failed (response redacted)' >&2; exit 1; }
