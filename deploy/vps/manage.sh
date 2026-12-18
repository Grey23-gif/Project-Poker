#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "$0")"
export COMPOSE_PROJECT_NAME=pj-poker-production
compose=(docker compose --env-file .env.production -f compose.yml)
case "${1:-}" in
  validate) "${compose[@]}" config --quiet ;;
  start) "${compose[@]}" up -d --wait ;;
  update) "${compose[@]}" pull; "${compose[@]}" up -d --wait ;;
  stop) "${compose[@]}" stop ;;
  restart) "${compose[@]}" restart ;;
  logs) "${compose[@]}" logs --tail 200 -f ;;
  remove) "${compose[@]}" down ;; # Deliberately never removes volumes.
  backup)
    umask 077
    mkdir -p backups
    file="backups/pokercafe-$(date -u +%Y%m%dT%H%M%SZ).dump"
    test ! -e "$file"
    "${compose[@]}" exec -T db pg_dump -U pokercafe -d pokercafe -Fc > "$file"
    sha256sum "$file" > "$file.sha256"
    printf 'Created %s; encrypt and copy off-host before considering backup complete.\n' "$file"
    ;;
  restore-qa)
    test -f "${2:?Specify backup dump}"
    target="restore_qa_$(date -u +%Y%m%d%H%M%S)"
    "${compose[@]}" exec -T db createdb -U pokercafe "$target"
    "${compose[@]}" exec -T db pg_restore -U pokercafe -d "$target" --exit-on-error --no-owner < "$2"
    printf 'Restored into new database %s. Original database unchanged.\n' "$target"
    ;;
  rollback)
    test -n "${2:-}" && test -n "${3:-}"
    BACKEND_IMAGE="$2" FRONTEND_IMAGE="$3" "${compose[@]}" up -d --no-deps --wait app web
    ;;
  *) echo 'Usage: manage.sh validate|start|update|stop|restart|logs|remove|backup|restore-qa DUMP|rollback BACKEND_IMAGE FRONTEND_IMAGE'; exit 2 ;;
esac
