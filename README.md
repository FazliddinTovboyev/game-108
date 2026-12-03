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
