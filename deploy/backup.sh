#!/bin/sh
# Günlük PostgreSQL yedeği: sıkıştırılmış pg_dump; KEEP_DAYS günden eski yedekler temizlenir.
# Yedekler aynı makinede durduğu için disk arızasına karşı korumaz: ./backups klasörünü günde bir kez
# başka bir yere (ör. ayrı bir R2 kovası, rclone ile) kopyala ve geri yüklemeyi ayda bir dene:
#   gunzip -c backups/kres-YYYYMMDD-HHMM.sql.gz | docker compose exec -T db psql -U "$DATABASE_USER" -d kres
set -eu
stamp=$(date -u +%Y%m%d-%H%M)
target="/backups/kres-$stamp.sql.gz"
pg_dump --no-owner --no-privileges | gzip > "$target.tmp"
mv "$target.tmp" "$target"
find /backups -name 'kres-*.sql.gz' -mtime +"${KEEP_DAYS:-14}" -delete
echo "Yedek alındı: $target"
