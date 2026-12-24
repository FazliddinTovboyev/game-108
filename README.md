# Game 108

«108» karta o'yinining onlayn versiyasi: Spring Boot + WebSocket server va brauzer/Telegram Mini App klienti (`src/main/resources/static/index.html`).

## Imkoniyatlar (1-bosqich)
- Kirish: Telegram (saytda Login Widget, Telegram ichida Mini App) yoki mehmon sifatida (ism bilan).
- Tez o'yin (mos ochiq stol yoki yangi stol; 15 s ichida to'lmasa bo'sh joylarni botlar egallaydi).
- Stol yaratish: 2–4 o'yinchi, navbat vaqti 15/30/60 s, yopiq stol, parol, taklif havolasi (`/?stol=KOD&taklif=KALIT`).
- Ochiq stollar ro'yxati (o'yinchilar soni va tezlik bo'yicha filtr).
- Bot raqiblar; uzilgan yoki 2 marta vaqtini o'tkazib yuborgan o'yinchi o'rniga kompyuter o'ynaydi («Qaytdim» tugmasi).
- Navbat taymeri, sahifa yangilansa/aloqa uzilsa o'yinga qaytish, bo'sh stollarni tozalash.
- Tugagan o'yin natijalari bazaga yoziladi (`game_results`).

## 2-bosqich
Profil va statistika, 18 ta yutuq, kunlik sovg'a (7 kunlik seriya), faxriy taxta (hafta / hamma vaqt / tangalar), do'stlar (qidirish, chaqirish — o'yinda yoki Telegram'da), pastki menyu, rasmli qoidalar va «O'ynab o'rganish».

## 3-bosqich
- Tillar: o'zbek, rus, ingliz (`static/i18n.js`; Sozlamalar'da tanlanadi, birinchi marta — Telegram/brauzer tilidan).
- Mashq o'yini: 1–3 bot, sekin navbat, «💡 Maslahat» eng yaxshi yurishni va sababini ko'rsatadi; natija, statistika va tangalar yozilmaydi.
- Ovoz (WebAudio, fayllarsiz) va tebranish (Telegram HapticFeedback yoki `navigator.vibrate`), o'yinda 🔊/🔇.
- Bezaklar: karta orqasi va stol rangi — faqat virtual tangaga yoki yutuq bilan ochiladi (`/api/shop`).

## 4-bosqich — Telegram Mini App
- Mini App ichida: avtomatik kirish (initData), Telegram «Orqaga» tugmasi, o'yin paytida yopishni tasdiqlash,
  pastga tortib yopilmaslik (`disableVerticalSwipes`), to'q rang sarlavha, to'liq ekran xavfsiz zonasi, «Bosh ekranga qo'shish».
- Taklif: Mini App'da «Do'stlarni taklif qilish» — Telegram chat tanlash oynasi va tugmali kartochka
  (`savePreparedInlineMessage` + `shareMessage`, `/api/telegram/share-invite`); inline rejim: istalgan chatda `@bot` yoki `@bot STOLKODI`.
- Bot matnlari, buyruqlar va tavsif — uz/ru/en (foydalanuvchining Telegram tili bo'yicha); `/start` da «O'ynash», «Mashq o'yini», «Do'stni taklif qilish».
- Havolalar: `?start=stol_KOD_KALIT` (bot xabari orqali) yoki `TELEGRAM_STARTAPP=true` bo'lsa `?startapp=...` (o'yin darhol ochiladi); `mashq` — mashq o'yini.

BotFather'da (bir marta): `/setinline` (inline rejim), Bot Settings → Configure Mini App → `PUBLIC_URL` (asosiy Mini App, `startapp` uchun), `/setdomain` (saytdagi Login Widget uchun).

## 5-bosqich — serverga joylash
- `deploy/`: Dockerfile, `yangila.sh` (ilova + PostgreSQL konteynerlari, oddiy docker bilan), `zaxira.sh` (kunlik pg_dump), nginx namunasi (WebSocket), `toplam.py` (jar + sozlamalar → `D:\game108-server\game108`). Batafsil — [deploy/README.md](deploy/README.md).
- Haqiqiy PostgreSQL bilan sinov: `ProfilPostgresTest` (embedded-postgres) — migratsiyalar va profil/reyting/do'stlar/bezaklar SQL'i.
- Mijoz har 25 s da PING yuboradi (proksi bo'sh WebSocket'ni uzmasin), ilova fondan qaytganda darhol qayta ulanadi.

## ELO reyting
- Har o'yinchida reyting bali (1000 dan boshlanadi). O'yin oxirida ko'p o'yinchili ELO: g'olib ballni raqibidan oladi, mag'lub beradi (nol yig'indili), kuchli raqibni yutish ko'proq ball keltiradi. Pastki chegara 100.
- Faqat onlayn (kamida 2 odam) o'yinlarда hisoblanadi; mashq (bot) va 1 odamli o'yinlar ta'sir qilmaydi. Migratsiya V4, hisob `StatistikaYozuvchi.hisoblaElo`.
- Profilда «Reyting» kartasi, faxriy taxtada «Reyting» tab (`/api/leaderboard?period=RATING`).

Tangalar faqat virtual: sotib olinmaydi va pulga almashtirilmaydi.

O'yin qoidalari (`GameService` 1–9 bo'limlar) o'zgarmagan.

## Ishga tushirish
```
./mvnw spring-boot:run
```
`http://localhost:8080`. Hech narsa sozlanmasa lokal H2 baza (`./data`) ishlatiladi va faqat mehmon sifatida kirish yoqiladi.

## Sozlamalar (muhit o'zgaruvchilari)
| O'zgaruvchi | Ma'nosi |
|---|---|
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | PostgreSQL, masalan `jdbc:postgresql://localhost:5432/game108` |
| `TELEGRAM_BOT_TOKEN`, `TELEGRAM_BOT_USERNAME` | Telegram orqali kirish. Login Widget uchun BotFather'da `/setdomain` bilan sayt domenini bering |
| `GUEST_LOGIN` | `false` — mehmon kirishini o'chiradi |
| `PORT` | server porti (standart 8080) |

Jadvallarni Flyway o'zi yaratadi (`src/main/resources/db/migration`).

## Testlar
```
./mvnw test
```
Qoidalar, bot bilan to'liq o'yin simulyatsiyalari (har yurish server tekshiruvidan o'tadi), stollar, Telegram imzosi va mehmon kirishi.
