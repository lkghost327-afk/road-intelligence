#!/bin/bash
set -euo pipefail

COMPOSE_FILE="/home/singhlylaksh/buildx-staging/docker-compose.staging.yml"
ENV_FILE="/home/singhlylaksh/buildx-staging/.env.staging"
BACKUP_DIR="/home/singhlylaksh/buildx-staging/backups"

echo "[$(date -u)] Testing PostgreSQL backup verification & restore..."
LATEST_BACKUP=$(ls -t "${BACKUP_DIR}"/buildx_db_*.sql.gz 2>/dev/null | head -n 1)

if [ -z "${LATEST_BACKUP}" ]; then
    echo "No backup file found to verify!"
    exit 1
fi

echo "Verifying archive integrity for: ${LATEST_BACKUP}"
gzip -t "${LATEST_BACKUP}"
echo "Archive integrity verified OK!"

# Create test verification database
echo "Creating temporary restore test database..."
docker compose -f "${COMPOSE_FILE}" --env-file "${ENV_FILE}" exec -T staging-db \
    psql -U buildx_staging -d postgres -c "DROP DATABASE IF EXISTS buildx_restore_test;"
docker compose -f "${COMPOSE_FILE}" --env-file "${ENV_FILE}" exec -T staging-db \
    psql -U buildx_staging -d postgres -c "CREATE DATABASE buildx_restore_test;"

# Restore into test database
echo "Restoring database dump into buildx_restore_test..."
gunzip -c "${LATEST_BACKUP}" | docker compose -f "${COMPOSE_FILE}" --env-file "${ENV_FILE}" exec -T staging-db \
    psql -U buildx_staging -d buildx_restore_test >/dev/null

# Verify tables exist in restored database
TABLE_COUNT=$(docker compose -f "${COMPOSE_FILE}" --env-file "${ENV_FILE}" exec -T staging-db \
    psql -U buildx_staging -d buildx_restore_test -t -A -c "SELECT count(*) FROM information_schema.tables WHERE table_schema='public';")

echo "Restored public table count: ${TABLE_COUNT}"

# Clean up test database
docker compose -f "${COMPOSE_FILE}" --env-file "${ENV_FILE}" exec -T staging-db \
    psql -U buildx_staging -d postgres -c "DROP DATABASE buildx_restore_test;"

echo "Backup verification and test restore passed successfully!"
