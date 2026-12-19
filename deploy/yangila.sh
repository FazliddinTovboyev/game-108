#!/bin/bash
# Game 108 — hostda ishga tushirish / yangilash (docker compose shart emas, oddiy docker yetadi).
#   bash /root/game108/yangila.sh
# Birinchi marta: PostgreSQL konteyneri (game108-db, ma'lumot game108-pgdata volume'ida) yaratiladi.
# Har safar: ilova obrazi qayta yig'iladi va game108 konteyneri yangisiga almashtiriladi.
# PravaBek konteyneriga (fff) tegilmaydi.
set -euo pipefail
cd "$(dirname "$0")"

[ -f sozlamalar.env ] || { echo "XATO: sozlamalar.env topilmadi (namuna: sozlamalar.env.namuna)"; exit 1; }
[ -f game108.jar ]    || { echo "XATO: game108.jar topilmadi"; exit 1; }

# sozlamalar.env dan faqat kerakli qiymatlarni o'qiymiz
qiymat() { grep -E "^$1=" sozlamalar.env | tail -n1 | cut -d= -f2- | tr -d '\r'; }
DB_PASSWORD="$(qiymat DB_PASSWORD)"
PORT_TASHQI="$(qiymat PORT_TASHQI)"; PORT_TASHQI="${PORT_TASHQI:-7108}"
[ -n "$DB_PASSWORD" ] || { echo "XATO: sozlamalar.env da DB_PASSWORD bo'sh"; exit 1; }

TARMOQ=game108-net
docker network inspect "$TARMOQ" >/dev/null 2>&1 || docker network create "$TARMOQ" >/dev/null

# ── PostgreSQL ──
if ! docker ps -a --format '{{.Names}}' | grep -qx game108-db; then
    echo "→ PostgreSQL konteyneri yaratilmoqda (game108-db)"
    docker run -d --name game108-db --network "$TARMOQ" --restart unless-stopped \
        -e POSTGRES_DB=game108 -e POSTGRES_USER=game108 -e POSTGRES_PASSWORD="$DB_PASSWORD" \
        -e TZ=Asia/Tashkent \
        -v game108-pgdata:/var/lib/postgresql/data \
        postgres:16-alpine >/dev/null
fi
docker start game108-db >/dev/null
echo -n "→ PostgreSQL kutilmoqda"
for i in $(seq 1 30); do
    if docker exec game108-db pg_isready -U game108 -d game108 >/dev/null 2>&1; then echo " ✓"; break; fi
    echo -n "."; sleep 2
    [ "$i" = 30 ] && { echo; echo "XATO: PostgreSQL ishga tushmadi"; docker logs --tail 30 game108-db; exit 1; }
done

# ── Ilova ──
echo "→ Obraz yig'ilmoqda (game108:latest)"
docker build -q -t game108:latest . >/dev/null
docker rm -f game108 >/dev/null 2>&1 || true
docker run -d --name game108 --network "$TARMOQ" --restart unless-stopped \
    -p "$PORT_TASHQI":8080 \
    --env-file sozlamalar.env \
    -e DB_URL=jdbc:postgresql://game108-db:5432/game108 -e DB_USER=game108 \
    game108:latest >/dev/null

echo -n "→ Ilova ishga tushmoqda (port $PORT_TASHQI)"
for i in $(seq 1 45); do
    if curl -fsS "http://127.0.0.1:$PORT_TASHQI/api/config" >/dev/null 2>&1; then
        echo " ✓"; echo "Tayyor: http://127.0.0.1:$PORT_TASHQI/"
        docker image prune -f >/dev/null 2>&1 || true
        exit 0
    fi
    if ! docker ps --format '{{.Names}}' | grep -qx game108; then break; fi
    echo -n "."; sleep 2
done
echo; echo "XATO: ilova javob bermadi. Oxirgi loglar:"
docker logs --tail 60 game108
exit 1
