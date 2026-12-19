#!/bin/bash
set -euo pipefail

BACKUP_DIR="/home/singhlylaksh/buildx-staging/backups"
TIMESTAMP=$(date +"%Y%m%d_%H%M%S")
BACKUP_FILE="${BACKUP_DIR}/buildx_db_${TIMESTAMP}.sql.gz"
COMPOSE_FILE="/home/singhlylaksh/buildx-staging/docker-compose.staging.yml"
ENV_FILE="/home/singhlylaksh/buildx-staging/.env.staging"

mkdir -p "${BACKUP_DIR}"

echo "[$(date -u)] Starting BuildX PostgreSQL backup..."
docker compose -f "${COMPOSE_FILE}" --env-file "${ENV_FILE}" exec -T staging-db \
    pg_dump -U buildx_staging buildx_staging_db | gzip > "${BACKUP_FILE}"

FILE_SIZE=$(du -h "${BACKUP_FILE}" | cut -f1)
echo "[$(date -u)] Backup completed successfully: ${BACKUP_FILE} (${FILE_SIZE})"

# Retention: keep 7 days of backups
find "${BACKUP_DIR}" -type f -name "buildx_db_*.sql.gz" -mtime +7 -delete
echo "[$(date -u)] Backup retention rotation complete."
