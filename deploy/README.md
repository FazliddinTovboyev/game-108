# Game 108 — serverga joylash

Joy: PravaBek hosti **10.1.20.53**, lekin **alohida** konteynerlarda (PravaBek'ning `fff` konteyneriga tegilmaydi):

| Konteyner | Nima | Ma'lumot |
|---|---|---|
| `game108` | ilova (Java 21, Spring Boot), ichkarida 8080 → hostda **7108** | — |
| `game108-db` | PostgreSQL 16 | volume `game108-pgdata` |

Ikkalasi `game108-net` tarmog'ida, `--restart unless-stopped` (host qayta yonsa o'zi turadi).

## Talablar (hostda)
- Docker o'rnatilgan, `docker` buyrug'i host'ning o'zida ishlaydi (`fff` ichida emas).
- Internet: birinchi marta `eclipse-temurin:21-jre` va `postgres:16-alpine` obrazlari yuklanadi.
- 7108 port domen proksisidan (195.158.14.142) ochiq bo'lsin.

## 1. Subdomen va proksi
1. DNS: subdomenning A yozuvi → proksi IP (195.158.14.142).
2. Proksidagi nginx'ga `nginx-namuna.conf` dagi blokni qo'shing.
   **WebSocket** (`/ws/game`) uchun `Upgrade`/`Connection` sarlavhalari va `proxy_read_timeout 3600s` shart, aks holda o'yin «Uzildi» bo'lib turadi.
3. https: `certbot --nginx -d 108.pravabek.uz` (Telegram Mini App faqat https'da ochiladi).

## 2. To'plamni tayyorlash (shu kompyuterda)
```
python deploy/toplam.py --url https://108.pravabek.uz
```
Testlarni o'tkazib, jar yig'adi va `D:\game108-server\game108` ga qo'yadi: `game108.jar`, `Dockerfile`, `yangila.sh`, `zaxira.sh`, `sozlamalar.env`.
`sozlamalar.env` faqat birinchi marta yaratiladi (DB paroli tasodifiy, bot tokeni `sozlamalar-lokal.properties` dan) — keyingi safar saqlanadi. **Uni git'ga qo'shmang va hech kimga yubormang.**

## 3. Hostga ko'chirish va ishga tushirish
1. WinSCP: `D:\game108-server\game108` papkasini **host'ga** `/root/game108` qilib ko'chiring.
2. Hostda:
   ```
   bash /root/game108/yangila.sh
   ```
   PostgreSQL'ni (birinchi marta) yaratadi, ilova obrazini yig'adi, eski konteynerni yangisiga almashtiradi va `/api/config` javob berguncha kutadi. Flyway migratsiyalari o'zi qo'llanadi.
3. Tekshirish: `https://108.pravabek.uz` ochiladi, yuqorida «Ulandi» yashil.

## 4. Telegram bot
- **Lokal botni o'chiring:** bitta token bilan faqat bitta joy polling qila oladi (aks holda 409 Conflict).
  Server ishga tushgach `sozlamalar-lokal.properties` da `telegram.polling=false` qiling.
- Token chatda ko'ringan bo'lsa — BotFather'da `/revoke` qilib yangisini oling va `sozlamalar.env` dagi `TELEGRAM_BOT_TOKEN` ga yozing, keyin `yangila.sh`.
- BotFather (bir marta):
  - `/setinline` — inline rejim (`@bot` taklif kartochkalari, «Do'stni taklif qilish» tugmasi);
  - Bot Settings → Configure Mini App → `https://108.pravabek.uz` — so'ng `sozlamalar.env` da `TELEGRAM_STARTAPP=true` va `yangila.sh`;
  - `/setdomain` → 108.pravabek.uz (saytdagi «Telegram orqali kirish» vidjeti uchun).
- Menyu tugmasi «O'ynash» va `/start` tugmalarini bot o'zi sozlaydi (PUBLIC_URL https bo'lsa).

## Yangilash
```
python deploy/toplam.py
```
so'ng faqat `game108.jar` ni hostdagi `/root/game108` ga ko'chiring va `bash /root/game108/yangila.sh`. Tanaffus ~15–30 soniya; o'yinda bo'lganlar qayta ulanadi (stol holati xotirada — yangilashda joriy o'yinlar tugaydi, natijalar va profil bazada qoladi).

## Zaxira
```
crontab -e
30 4 * * * bash /root/game108/zaxira.sh >> /root/game108/zaxira/zaxira.log 2>&1
```
Har kuni `zaxira/game108-SANA.sql.gz`, 14 kun saqlanadi. Tiklash: `gunzip -c FAYL | docker exec -i game108-db psql -U game108 -d game108`.

## Foydali buyruqlar
```
docker logs -f --tail 100 game108      # ilova loglari
docker restart game108                 # qayta ishga tushirish
docker exec -it game108-db psql -U game108 game108
```
