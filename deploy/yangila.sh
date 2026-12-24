#!/bin/bash
# 108 — hostda ishga tushirish / yangilash (docker compose shart emas, oddiy docker yetadi).
#   bash /root/game108/yangila.sh
# Konteyner nomlari: ilova "108", baza "108-db" (ma'lumot "108-pgdata" volume'ida), tarmoq "108-net".
# PravaBek konteyneriga (fff) va boshqalarga tegilmaydi.
set -euo pipefail
cd "$(dirname "$0")"

NOMI=108                 # konteyner/tarmoq/volume nomlari shu asosda
JAR=game108.jar          # fayl nomi
DBNOM=game108            # PostgreSQL baza va foydalanuvchi nomi (ichki, docker ps da ko'rinmaydi)

[ -f sozlamalar.env ] || { echo "XATO: sozlamalar.env topilmadi (namuna: sozlamalar.env.namuna)"; exit 1; }
[ -f "$JAR" ]         || { echo "XATO: $JAR topilmadi"; exit 1; }

# sozlamalar.env dan faqat kerakli qiymatlarni o'qiymiz
qiymat() { grep -E "^$1=" sozlamalar.env | tail -n1 | cut -d= -f2- | tr -d '\r'; }
DB_PASSWORD="$(qiymat DB_PASSWORD)"
PORT_TASHQI="$(qiymat PORT_TASHQI)"; PORT_TASHQI="${PORT_TASHQI:-7108}"
[ -n "$DB_PASSWORD" ] || { echo "XATO: sozlamalar.env da DB_PASSWORD bo'sh"; exit 1; }

TARMOQ="${NOMI}-net"; DB="${NOMI}-db"; VOL="${NOMI}-pgdata"
docker network inspect "$TARMOQ" >/dev/null 2>&1 || docker network create "$TARMOQ" >/dev/null

# ── PostgreSQL ──
if ! docker ps -a --format '{{.Names}}' | grep -qx "$DB"; then
    echo "→ PostgreSQL konteyneri yaratilmoqda ($DB)"
    docker run -d --name "$DB" --network "$TARMOQ" --restart unless-stopped \
        -e POSTGRES_DB="$DBNOM" -e POSTGRES_USER="$DBNOM" -e POSTGRES_PASSWORD="$DB_PASSWORD" \
        -e TZ=Asia/Tashkent \
        -v "$VOL":/var/lib/postgresql/data \
        postgres:16-alpine >/dev/null
fi
docker start "$DB" >/dev/null
echo -n "→ PostgreSQL kutilmoqda"
for i in $(seq 1 30); do
    if docker exec "$DB" pg_isready -U "$DBNOM" -d "$DBNOM" >/dev/null 2>&1; then echo " ✓"; break; fi
    echo -n "."; sleep 2
    [ "$i" = 30 ] && { echo; echo "XATO: PostgreSQL ishga tushmadi"; docker logs --tail 30 "$DB"; exit 1; }
done

# ── Ilova ──
echo "→ Obraz yig'ilmoqda ($NOMI:latest)"
docker build -q -t "$NOMI":latest . >/dev/null
docker rm -f "$NOMI" >/dev/null 2>&1 || true
docker run -d --name "$NOMI" --network "$TARMOQ" --restart unless-stopped \
    -p "$PORT_TASHQI":8080 \
    --env-file sozlamalar.env \
    -e DB_URL=jdbc:postgresql://"$DB":5432/"$DBNOM" -e DB_USER="$DBNOM" \
    "$NOMI":latest >/dev/null

echo -n "→ Ilova ishga tushmoqda (port $PORT_TASHQI)"
for i in $(seq 1 45); do
    if curl -fsS "http://127.0.0.1:$PORT_TASHQI/api/config" >/dev/null 2>&1; then
        echo " ✓"; echo "Tayyor: http://127.0.0.1:$PORT_TASHQI/"
        docker image prune -f >/dev/null 2>&1 || true
        exit 0
    fi
    if ! docker ps --format '{{.Names}}' | grep -qx "$NOMI"; then break; fi
    echo -n "."; sleep 2
done
echo; echo "XATO: ilova javob bermadi. Oxirgi loglar:"
docker logs --tail 60 "$NOMI"
exit 1
