#!/usr/bin/env bash
# Sauvegarde quotidienne : dump PostgreSQL (format custom) + archive des uploads.
# Rotation 14 jours. Envoi optionnel via rclone si BACKUP_RCLONE_REMOTE est défini.
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
COMPOSE_FILE="${ROOT_DIR}/docker-compose.prod.yml"
ENV_FILE="${ROOT_DIR}/.env"
BACKUP_DIR="${BACKUP_DIR:-/srv/barkwalk/backups}"
RETENTION_DAYS="${BACKUP_RETENTION_DAYS:-14}"
STAMP="$(date -u +%Y%m%dT%H%M%SZ)"
LOG_FILE="${BACKUP_DIR}/backup.log"

mkdir -p "${BACKUP_DIR}"
exec > >(tee -a "${LOG_FILE}") 2>&1

log() {
  printf '%s %s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$*"
}

fail() {
  log "ERROR: $*"
  exit 1
}

[[ -f "${ENV_FILE}" ]] || fail "missing ${ENV_FILE}"
[[ -f "${COMPOSE_FILE}" ]] || fail "missing ${COMPOSE_FILE}"

# shellcheck disable=SC1090
set -a
source "${ENV_FILE}"
set +a

DUMP_FILE="${BACKUP_DIR}/barkwalk-db-${STAMP}.dump"
UPLOADS_FILE="${BACKUP_DIR}/barkwalk-uploads-${STAMP}.tar.gz"

log "Starting backup ${STAMP}"

docker compose --env-file "${ENV_FILE}" -f "${COMPOSE_FILE}" exec -T postgres \
  pg_dump -U "${DB_USER}" -d "${DB_NAME}" -Fc > "${DUMP_FILE}" \
  || fail "pg_dump failed"

COMPOSE_PROJECT="${COMPOSE_PROJECT_NAME:-barkwalk-prod}"
UPLOADS_VOLUME="${COMPOSE_PROJECT}_barkwalk_uploads"
if ! docker volume inspect "${UPLOADS_VOLUME}" >/dev/null 2>&1; then
  fail "uploads volume ${UPLOADS_VOLUME} not found"
fi

UPLOADS_BASENAME="$(basename "${UPLOADS_FILE}")"
BACKUP_MOUNT="${BACKUP_DIR}"
if command -v cygpath >/dev/null 2>&1; then
  BACKUP_MOUNT="$(cygpath -w "${BACKUP_DIR}")"
fi
docker run --rm \
  -v "${UPLOADS_VOLUME}:/data/uploads:ro" \
  -v "${BACKUP_MOUNT}:/backup" \
  alpine:3.21 \
  sh -c "tar -czf /backup/${UPLOADS_BASENAME} -C /data/uploads ." \
  || fail "uploads tar failed"

find "${BACKUP_DIR}" -type f \( -name 'barkwalk-db-*.dump' -o -name 'barkwalk-uploads-*.tar.gz' \) -mtime +"${RETENTION_DAYS}" -delete

if [[ -n "${BACKUP_RCLONE_REMOTE:-}" ]]; then
  command -v rclone >/dev/null 2>&1 || fail "rclone is required when BACKUP_RCLONE_REMOTE is set"
  rclone copy "${DUMP_FILE}" "${BACKUP_RCLONE_REMOTE}/db/" || fail "rclone db copy failed"
  rclone copy "${UPLOADS_FILE}" "${BACKUP_RCLONE_REMOTE}/uploads/" || fail "rclone uploads copy failed"
  log "Uploaded backup to ${BACKUP_RCLONE_REMOTE}"
fi

log "Backup completed: ${DUMP_FILE} ${UPLOADS_FILE}"
exit 0
