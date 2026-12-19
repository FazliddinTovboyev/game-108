#!/bin/bash
# Game 108 bazasining zaxira nusxasi: /root/game108/zaxira/game108-YYYY-MM-DD.sql.gz (14 kun saqlanadi).
# Hostdagi cron uchun (kuniga bir marta, 04:30):
#   30 4 * * * bash /root/game108/zaxira.sh >> /root/game108/zaxira/zaxira.log 2>&1
# Tiklash:  gunzip -c FAYL.sql.gz | docker exec -i game108-db psql -U game108 -d game108
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p zaxira
F="zaxira/game108-$(date +%F).sql.gz"
docker exec game108-db pg_dump -U game108 -d game108 --no-owner | gzip > "$F.tmp"
mv "$F.tmp" "$F"
find zaxira -name 'game108-*.sql.gz' -mtime +14 -delete
echo "$(date '+%F %T') zaxira: $F ($(du -h "$F" | cut -f1))"
