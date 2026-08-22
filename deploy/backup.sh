#!/usr/bin/env bash
set -euo pipefail

backup_dir=${1:-/var/backups/commerceflow}
stamp=$(date -u +%Y%m%dT%H%M%SZ)
mkdir -p "$backup_dir"
docker compose -f /opt/commerceflow/compose.yml exec -T postgres \
  pg_dump -U commerceflow -d commerceflow -Fc > "$backup_dir/commerceflow-$stamp.dump"
find "$backup_dir" -type f -name 'commerceflow-*.dump' -mtime +14 -delete

