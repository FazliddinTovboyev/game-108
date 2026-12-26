-- Reyting leaderboard'i faqat online_games > 0 bo'lganlarni ko'rsatadi.
-- Ilgari: raqib onlayn o'yinni tashlab ketganda, qolgan g'olib o'yinchiga reyting
-- berilardi-yu online_games oshirilmasdi (StatistikaYozuvchi.playerAbandoned).
-- Natijada u reyting olib ham Faxriy taxtada ko'rinmasdi.
-- Reytingi 1000 (standart) dan farq qilgan har kim onlayn o'ynagan hisoblanadi —
-- shunday hisoblarni kamida 1 online_games bilan belgilaymiz (mavjud sonni kamaytirmaydi).
UPDATE user_stats SET online_games = GREATEST(online_games, 1) WHERE rating <> 1000;
