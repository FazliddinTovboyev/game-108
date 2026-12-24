/*
 * 108 — tarjimalar (o'zbek → rus, ingliz).
 *
 * Asosiy matn o'zbekcha yoziladi. Til uz bo'lmasa:
 *  - sahifadagi har bir matn bo'lagi (va placeholder/title) shu lug'atdan qidiriladi
 *    (MutationObserver — keyin qo'shilgan matnlar ham avtomatik tarjima bo'ladi);
 *  - {n} kabi o'rinli kalitlar — shablon: "Raund {n} boshlandi!" ↔ "Raund 3 boshlandi!";
 *  - boshidagi/oxiridagi belgi va emoji ("⚡ ", " 🃏") saqlanib, o'rtasi tarjima qilinadi.
 * Kodda: tr("matn") yoki tr("{n} ball", {n: 5}).
 * Tilni almashtirish sahifani qayta yuklaydi (o'yin holati serverda — qaytib keladi).
 */
(function () {
    'use strict';

    // ── til ──
    function detect() {
        const saved = localStorage.getItem('g108_lang');
        if (saved === 'uz' || saved === 'ru' || saved === 'en') return saved;
        let l = '';
        try { l = (window.Telegram && Telegram.WebApp && Telegram.WebApp.initDataUnsafe
            && Telegram.WebApp.initDataUnsafe.user && Telegram.WebApp.initDataUnsafe.user.language_code) || ''; } catch (e) {}
        l = (l || navigator.language || 'uz').toLowerCase();
        if (l.startsWith('uz')) return 'uz';
        if (/^(ru|kk|ky|tg|be|uk)/.test(l)) return 'ru';
        if (l.startsWith('en')) return 'en';
        return 'uz';
    }
    const LANG = detect();
    const LOCALE = { uz: 'uz-UZ', ru: 'ru-RU', en: 'en-GB' }[LANG];

    // rus tilida son bilan kelishish: 1 очко, 2 очка, 5 очков
    function pl(n, one, few, many) {
        n = Math.abs(parseInt(String(n).replace(/\s/g, ''), 10) || 0);
        const m10 = n % 10, m100 = n % 100;
        if (m10 === 1 && m100 !== 11) return one;
        if (m10 >= 2 && m10 <= 4 && (m100 < 12 || m100 > 14)) return few;
        return many;
    }
    const en1 = (n, one, many) => (String(n).trim() === '1' ? one : many);

    /* kalit (o'zbekcha) : [ruscha, inglizcha] — qiymat funksiya ham bo'lishi mumkin (vars => matn) */
    const D = {
        // ── kirish ──
        "O'zbek Karta O'yini": ['Узбекская карточная игра', 'Uzbek card game'],
        "Kirish": ['Войти', 'Enter'],
        "Telegram orqali kirish": ['Войти через Telegram', 'Sign in with Telegram'],
        "Botda": ['Нажмите', 'Press'],
        "bosing — sahifa o'zi kiradi…": ['в боте — страница войдёт сама…', 'in the bot — this page signs in by itself…'],
        "yoki": ['или', 'or'],
        "Ismingiz": ['Ваше имя', 'Your name'],
        "Mehmon sifatida kirish": ['Войти как гость', 'Play as a guest'],
        "Kirish sozlanmagan": ['Вход не настроен', 'Sign-in is not configured'],
        "Havola eskirdi, qayta bosing": ['Ссылка устарела, нажмите ещё раз', 'The link has expired, tap again'],
        "Ism kamida 2 harf bo'lsin": ['Имя — минимум 2 буквы', 'Name must be at least 2 letters'],
        "Hisobdan chiqish": ['Выйти из аккаунта', 'Sign out'],

        // ── menyu ──
        "Virtual tangalar — faqat o'yin ichida, pulga almashtirilmaydi": ['Виртуальные монеты — только в игре, на деньги не обмениваются', 'Virtual coins — in-game only, never exchanged for money'],
        "Kunlik sovg'a": ['Ежедневный подарок', 'Daily gift'],
        "Yangimisiz?": ['Впервые здесь?', 'New here?'],
        "Qoidalarni 2 daqiqada o'ynab o'rganing": ['Освойте правила за 2 минуты прямо в игре', 'Learn the rules by playing — 2 minutes'],
        "Boshlash": ['Начать', 'Start'],
        "Mashq o'yini": ['Тренировка', 'Practice game'],
        "Botlarga qarshi, shoshilmasdan. «💡 Maslahat» eng yaxshi yurishni va sababini ko'rsatadi. Reyting va tangalarga ta'sir qilmaydi.":
            ['Против ботов, без спешки. «💡 Подсказка» покажет лучший ход и объяснит почему. Не влияет на рейтинг и монеты.',
             'Against bots, no rush. «💡 Hint» shows the best move and why. Does not affect rating or coins.'],
        "1 bot": ['1 бот', '1 bot'], "2 bot": ['2 бота', '2 bots'], "3 bot": ['3 бота', '3 bots'],
        "Mashq qilish": ['Тренироваться', 'Practice'],
        "Tez o'yin": ['Быстрая игра', 'Quick game'],
        "tez o'yin": ['быстрая игра', 'quick game'],
        "Farqi yo'q": ['Не важно', 'Any'],
        "2 kishi": ['2 игрока', '2 players'], "3 kishi": ['3 игрока', '3 players'], "4 kishi": ['4 игрока', '4 players'],
        "O'ynash": ['Играть', 'Play'],
        "Bo'sh joylar 15 soniyada to'lmasa, ularni botlar egallaydi.": ['Если места не заполнятся за 15 секунд, их займут боты.', 'Empty seats are taken by bots after 15 seconds.'],
        "Stol yaratish": ['Создать стол', 'Create a table'],
        "O'yinchilar": ['Игроки', 'Players'],
        "Navbat vaqti": ['Время хода', 'Turn time'],
        "Tez · 15 s": ['Быстро · 15 с', 'Fast · 15 s'],
        "Oddiy · 30 s": ['Обычно · 30 с', 'Normal · 30 s'],
        "Sekin · 60 s": ['Медленно · 60 с', 'Slow · 60 s'],
        "Yopiq stol (ro'yxatda ko'rinmaydi)": ['Закрытый стол (не виден в списке)', 'Private table (hidden from the list)'],
        "Parol (ixtiyoriy)": ['Пароль (необязательно)', 'Password (optional)'],
        "masalan: do'stlar": ['например: друзья', 'e.g. friends'],
        "Kod bilan kirish": ['Войти по коду', 'Join by code'],
        "Ochiq stollar": ['Открытые столы', 'Open tables'],
        "Yangilash": ['Обновить', 'Refresh'],
        "Hammasi": ['Все', 'All'],
        "Har qanday": ['Любая', 'Any'],
        "Tez": ['Быстро', 'Fast'], "Oddiy": ['Обычно', 'Normal'], "Sekin": ['Медленно', 'Slow'],
        "Yuklanmoqda…": ['Загрузка…', 'Loading…'],
        "Stol kodini kiriting": ['Введите код стола', 'Enter the table code'],
        "Hozircha ochiq stol yo'q — o'zingiz yarating yoki «Tez o'yin»ni bosing": ['Открытых столов пока нет — создайте свой или нажмите «Быстрая игра»', 'No open tables yet — create one or tap «Quick game»'],
        "O'yinlar": ['Игры', 'Games'],
        "Stollar": ['Столы', 'Tables'],
        "Reyting": ['Рейтинг', 'Rating'],
        "Do'stlar": ['Друзья', 'Friends'],
        "Profil": ['Профиль', 'Profile'],

        // ── reyting ──
        "Faxriy taxta": ['Доска почёта', 'Hall of fame'],
        "Shu hafta": ['Эта неделя', 'This week'],
        "Hamma vaqt": ['Всё время', 'All time'],
        "Tangalar": ['Монеты', 'Coins'],
        "Bu hafta hali hech kim o'ynamadi — birinchi bo'ling!": ['На этой неделе ещё никто не играл — будьте первым!', 'Nobody has played this week yet — be the first!'],
        "Hali natija yo'q — birinchi bo'ling!": ['Результатов пока нет — будьте первым!', 'No results yet — be the first!'],
        "Hali hech kim onlayn o'ynamadi — birinchi bo'ling!": ['Онлайн ещё никто не играл — будьте первым!', 'Nobody has played online yet — be the first!'],
        "ball": ['очк.', 'pts'],
        "Vaqtingiz tugadi — navbat o'tkazildi": ['Время вышло — ход пропущен', 'Time is up — turn skipped'],
        "Siz hali bu ro'yxatda yo'qsiz — o'yinni oxirigacha o'ynang!": ['Вас пока нет в списке — доиграйте партию до конца!', "You're not on the list yet — finish a game!"],
        "(siz)": ['(вы)', '(you)'],
        "{n} g'alaba": [v => `${v.n} ${pl(v.n, 'победа', 'победы', 'побед')}`, v => `${v.n} ${en1(v.n, 'win', 'wins')}`],
        "{n} o'yin": [v => `${v.n} ${pl(v.n, 'игра', 'игры', 'игр')}`, v => `${v.n} ${en1(v.n, 'game', 'games')}`],

        // ── do'stlar ──
        "Do'st qidirish": ['Поиск друзей', 'Find friends'],
        "Ism yoki @username": ['Имя или @username', 'Name or @username'],
        "Do'stlarim": ['Мои друзья', 'My friends'],
        "Stol yarating, so'ng kutish xonasida do'stingizni «Chaqirish» tugmasi bilan chaqiring — unga o'yinda yoki Telegram'da xabar boradi.":
            ['Создайте стол и в комнате ожидания позовите друга кнопкой «Позвать» — он получит сообщение в игре или в Telegram.',
             'Create a table, then call a friend from the waiting room with «Invite» — they get a message in the game or in Telegram.'],
        "o'yinda": ['в игре', 'playing'], "onlayn": ['онлайн', 'online'], "mehmon": ['гость', 'guest'], "oflayn": ['не в сети', 'offline'],
        "Chaqirish": ['Позвать', 'Invite'],
        "Do'stlardan olib tashlash": ['Удалить из друзей', 'Remove friend'],
        "Hali do'stlar yo'q — yuqorida ism yoki @username bo'yicha qidiring": ['Друзей пока нет — найдите их выше по имени или @username', 'No friends yet — search above by name or @username'],
        "Do'st": ['Друг', 'Friend'],
        "Qo'shish": ['Добавить', 'Add'],
        "+ Qo'shish": ['+ Добавить', '+ Add'],
        "Hech kim topilmadi": ['Никого не нашли', 'Nobody found'],
        "Do'st qo'shildi": ['Друг добавлен', 'Friend added'],
        "Taklif yuborildi": ['Приглашение отправлено', 'Invitation sent'],
        "Telegram orqali taklif yuborildi": ['Приглашение отправлено через Telegram', 'Invitation sent via Telegram'],
        "Yuborildi": ['Отправлено', 'Sent'],
        "Do'stlar ro'yxatidan olib tashlaysizmi?": ['Удалить из списка друзей?', 'Remove from your friends?'],
        "{name} sizni do'stlar ro'yxatiga qo'shdi": ['{name} добавил(а) вас в друзья', '{name} added you as a friend'],
        "{name} sizni chaqiryapti": ['{name} зовёт вас', '{name} is inviting you'],
        "Stol {code} · {a}/{b} o'yinchi": ['Стол {code} · {a}/{b} игроков', 'Table {code} · {a}/{b} players'],
        "Taklif": ['Приглашение', 'Invitation'],
        "Keyinroq": ['Позже', 'Later'],
        "Qo'shilish": ['Присоединиться', 'Join'],
        "Mehmon": ['Гость', 'Guest'],
        "Mehmon hisob": ['Гостевой аккаунт', 'Guest account'],
        "Do'st qilib qo'shish": ['Добавить в друзья', 'Add friend'],
        "Yutuqlar: {a}/{b}": ['Достижения: {a}/{b}', 'Achievements: {a}/{b}'],

        // ── profil, sovg'a, yutuqlar ──
        "Olish": ['Забрать', 'Claim'],
        "Har kuni kirib, seriyani uzmang: 7-kuni eng katta sovg'a. Tangalar faqat o'yin ichida — sotib olinmaydi va pulga almashtirilmaydi.":
            ['Заходите каждый день и не прерывайте серию: на 7-й день — самый большой подарок. Монеты только игровые — не покупаются и не обмениваются на деньги.',
             'Come back every day and keep the streak: day 7 has the biggest gift. Coins are in-game only — never bought or exchanged for money.'],
        "Yutuqlar": ['Достижения', 'Achievements'],
        "G'alabalar": ['Победы', 'Wins'],
        "G'alaba ulushi": ['Доля побед', 'Win rate'],
        "Yutgan raundlar": ['Выиграно раундов', 'Rounds won'],
        "Eng uzun seriya": ['Лучшая серия', 'Best streak'],
        "{d} dan beri": ['с {d}', 'since {d}'],
        "Ochilgan": ['Получено', 'Unlocked'],
        "Yangi yutuq!": ['Новое достижение!', 'New achievement!'],
        "{d}-kun": ['{d}-й день', 'Day {d}'],
        "{n} tangani olish": [v => `Забрать ${v.n} ${pl(v.n, 'монету', 'монеты', 'монет')}`, v => `Claim ${v.n} ${en1(v.n, 'coin', 'coins')}`],
        "Bugungi sovg'a olindi — ertaga qaytib keling": ['Сегодняшний подарок получен — приходите завтра', "Today's gift is claimed — come back tomorrow"],
        "+{n} tanga! {d}-kun": ['+{n} монет! День {d}', '+{n} coins! Day {d}'],
        "G'alaba uchun": ['за победу', 'for the win'],
        "O'yin uchun": ['за игру', 'for playing'],
        // yutuqlar (serverdan o'zbekcha keladi)
        "Birinchi qadam": ['Первый шаг', 'First step'],
        "Birinchi o'yiningizni oxirigacha o'ynang": ['Доиграйте первую партию до конца', 'Finish your first game'],
        "O'yinchi": ['Игрок', 'Player'],
        "10 ta o'yin o'ynang": ['Сыграйте 10 партий', 'Play 10 games'],
        "Tajribali": ['Опытный', 'Experienced'],
        "50 ta o'yin o'ynang": ['Сыграйте 50 партий', 'Play 50 games'],
        "Faxriy o'yinchi": ['Почётный игрок', 'Honoured player'],
        "200 ta o'yin o'ynang": ['Сыграйте 200 партий', 'Play 200 games'],
        "Birinchi g'alaba": ['Первая победа', 'First win'],
        "Birinchi marta o'yinni yuting": ['Выиграйте партию впервые', 'Win a game for the first time'],
        "G'olib": ['Победитель', 'Winner'],
        "10 ta o'yinda g'olib bo'ling": ['Выиграйте 10 партий', 'Win 10 games'],
        "Chempion": ['Чемпион', 'Champion'],
        "50 ta o'yinda g'olib bo'ling": ['Выиграйте 50 партий', 'Win 50 games'],
        "Qo'li yengil": ['Лёгкая рука', 'Light hand'],
        "25 ta raundni birinchi bo'lib tugating": ['Первым закончите 25 раундов', 'Finish first in 25 rounds'],
        "Chaqqon": ['Ловкач', 'Quick hands'],
        "100 ta raundni birinchi bo'lib tugating": ['Первым закончите 100 раундов', 'Finish first in 100 rounds'],
        "Dama bilan": ['Дамой', 'With a queen'],
        "Raundni dama bilan tugating (−20 ball)": ['Закончите раунд дамой (−20 очков)', 'Finish a round with a queen (−20 points)'],
        "Qora dama": ['Пиковая дама', 'Black queen'],
        "Raundni Q♠ bilan tugating (−40 ball)": ['Закончите раунд дамой ♠ (−40 очков)', 'Finish a round with Q♠ (−40 points)'],
        "Aynan 107 ball to'plab, 0 ga qayting": ['Наберите ровно 107 очков и вернитесь к 0', 'Score exactly 107 and drop back to 0'],
        "Qora qirol": ['Пиковый король', 'Black king'],
        "K♠ bilan raqibga 10 marta +4 karta bering": ['10 раз дайте сопернику +4 карты королём ♠', 'Give an opponent +4 cards with K♠ 10 times'],
        "Ketma-ket 3": ['3 подряд', '3 in a row'],
        "Ketma-ket 3 ta o'yinda yuting": ['Выиграйте 3 партии подряд', 'Win 3 games in a row'],
        "Toza g'alaba": ['Чистая победа', 'Clean win'],
        "O'yinni 0 yoki undan kam ball bilan yuting": ['Выиграйте партию с 0 очков или меньше', 'Win a game with 0 points or less'],
        "Jonli raqiblar": ['Живые соперники', 'Live opponents'],
        "Boshqa odamlar bilan 10 ta o'yin o'ynang": ['Сыграйте 10 партий с людьми', 'Play 10 games with other people'],
        "Do'stona": ['Дружелюбный', 'Friendly'],
        "3 ta do'st qo'shing": ['Добавьте 3 друзей', 'Add 3 friends'],
        "Sodiq": ['Верный', 'Loyal'],
        "Kunlik sovg'ani 7 kun ketma-ket oling": ['Забирайте ежедневный подарок 7 дней подряд', 'Claim the daily gift 7 days in a row'],

        // ── bezaklar va sozlamalar ──
        "Bezaklar": ['Оформление', 'Cosmetics'],
        "Karta orqasi": ['Рубашка карт', 'Card back'],
        "Stol": ['Стол', 'Table'],
        "Bezaklar faqat o'yinda topilgan tangalarga olinadi. Ba'zilari yutuq bilan ochiladi.": ['Оформление покупается только за игровые монеты. Некоторые открываются достижениями.', 'Cosmetics are bought only with coins earned in the game. Some unlock with achievements.'],
        "Tanlangan": ['Выбрано', 'Selected'],
        "Tanlash": ['Выбрать', 'Select'],
        "Ko'k klassik": ['Синяя классика', 'Classic blue'],
        "Atlas": ['Атлас', 'Atlas silk'],
        "So'zana": ['Сюзане', 'Suzani'],
        "Yulduzli tun": ['Звёздная ночь', 'Starry night'],
        "Oltin": ['Золото', 'Gold'],
        "Yashil movut": ['Зелёное сукно', 'Green felt'],
        "Ko'k movut": ['Синее сукно', 'Blue felt'],
        "Bordo": ['Бордо', 'Burgundy'],
        "Yong'oq taxta": ['Орех', 'Walnut'],
        "Samarqand ko'ki": ['Самаркандская лазурь', 'Samarkand blue'],
        "Tungi stol": ['Ночной стол', 'Night table'],
        "Bu bezak «{t}» yutug'i bilan ochiladi": ['Откроется с достижением «{t}»', 'Unlocks with the «{t}» achievement'],
        "Tanga yetarli emas": ['Не хватает монет', 'Not enough coins'],
        "«{nm}» bezagini {p} tangaga olasizmi?": ['Купить «{nm}» за {p} монет?', 'Get «{nm}» for {p} coins?'],
        "Yangi bezak: {nm}": ['Новое оформление: {nm}', 'New look: {nm}'],
        "Bu bezak allaqachon sizda": ['У вас уже есть это оформление', 'You already have this'],
        "Avval bu bezakni oling": ['Сначала получите это оформление', 'Get this item first'],
        "Bezak topilmadi": ['Оформление не найдено', 'Item not found'],
        "Sozlamalar": ['Настройки', 'Settings'],
        "Til": ['Язык', 'Language'],
        "Ovozlar": ['Звуки', 'Sounds'],
        "Tebranish": ['Вибрация', 'Vibration'],
        "Ovoz": ['Звук', 'Sound'],
        "Bosh ekranga qo'shish": ['На главный экран', 'Add to home screen'],
        "Telegram orqali kirish kerak": ['Нужно войти через Telegram', 'Sign in with Telegram first'],
        "Mashq o'yiniga taklif qilib bo'lmaydi": ['В тренировку нельзя пригласить', "You can't invite to a practice game"],
        "Telegram bot sozlanmagan": ['Telegram-бот не настроен', 'Telegram bot is not configured'],

        // ── qoidalar va o'rganish ──
        "Qoidalar": ['Правила', 'Rules'],
        "O'ynab o'rganish": ['Учиться играя', 'Learn by playing'],
        "Orqaga": ['Назад', 'Back'],
        "Maqsad": ['Цель', 'Goal'],
        "Qanday yuriladi": ['Как ходить', 'How to play a card'],
        "Maxsus kartalar": ['Особые карты', 'Special cards'],
        "Kartalar bali": ['Очки карт', 'Card points'],
        "Kartalaringizdan <b>birinchi bo'lib</b> qutuling. Raund tugaganda boshqalarning qo'lida qolgan kartalar ularga <b>ball</b> bo'lib yoziladi.":
            ['Избавьтесь от карт <b>первым</b>. Когда раунд закончится, карты, оставшиеся у других, запишутся им в <b>очки</b>.',
             'Get rid of your cards <b>first</b>. When the round ends, cards left in the others\' hands count as <b>points</b> against them.'],
        "Kimdir <b>108</b> ga yetsa — o'yin tugaydi. <b>Eng kam</b> ball to'plagan o'yinchi g'olib.":
            ['Когда кто-то доходит до <b>108</b> — игра заканчивается. Побеждает тот, у кого <b>меньше всех</b> очков.',
             'When someone reaches <b>108</b>, the game ends. The player with the <b>fewest</b> points wins.'],
        "Maydondagi kartaga bir xil <b>mast</b> yoki bir xil <b>qiymat</b> yuriladi.":
            ['На карту на столе кладут карту той же <b>масти</b> или того же <b>достоинства</b>.',
             'Play a card of the same <b>suit</b> or the same <b>rank</b> as the card on the table.'],
        "Mos karta bo'lmasa — dekadan <b>1 ta</b> olasiz («Olaman»). Mos kelsa yurasiz, bo'lmasa «Pas».":
            ['Нет подходящей — берёте <b>1</b> карту из колоды («Беру»). Подошла — ходите, нет — «Пас».',
             'No matching card — draw <b>1</b> from the deck («Draw»). If it fits, play it; if not, «Pass».'],
        "<b>6</b> — keyingi o'yinchi <b>+1</b> karta oladi. 6 bilan javob berilsa, jarima ortib keyingiga o'tadi.":
            ['<b>6</b> — следующий игрок берёт <b>+1</b> карту. Если ответить шестёркой, штраф растёт и переходит дальше.',
             '<b>6</b> — the next player draws <b>+1</b>. Answer with a 6 and the penalty grows and moves on.'],
        "<b>7</b> — keyingi o'yinchi <b>+2</b> karta oladi. 7 bilan javob berish mumkin.":
            ['<b>7</b> — следующий игрок берёт <b>+2</b> карты. Можно ответить семёркой.',
             '<b>7</b> — the next player draws <b>+2</b>. You can answer with a 7.'],
        "<b>K♠</b> — keyingi o'yinchi <b>+4</b> karta oladi.":
            ['<b>K♠</b> — следующий игрок берёт <b>+4</b> карты.', '<b>K♠</b> — the next player draws <b>+4</b>.'],
        "<b>Tuz</b> — keyingi o'yinchi navbatini o'tkazib yuboradi.":
            ['<b>Туз</b> — следующий игрок пропускает ход.', '<b>Ace</b> — the next player skips a turn.'],
        "<b>8</b> — yana o'zingiz yurasiz. 8 bilan raundni tugatib bo'lmaydi.":
            ['<b>8</b> — вы ходите ещё раз. Восьмёркой нельзя закончить раунд.',
             '<b>8</b> — you play again. You cannot finish a round with an 8.'],
        "<b>Dama</b> — istalgan kartaga yuriladi, keyingi mastni siz tanlaysiz. Dama bilan tugatsangiz <b>−20</b>, Q♠ bilan <b>−40</b> ball!":
            ['<b>Дама</b> — кладётся на любую карту, следующую масть выбираете вы. Закончили дамой — <b>−20</b>, дамой ♠ — <b>−40</b> очков!',
             '<b>Queen</b> — goes on any card and you choose the next suit. Finish with a queen: <b>−20</b>, with Q♠: <b>−40</b> points!'],
        "Raund oxirida qo'lda qolgan kartalar:": ['Карты, оставшиеся на руке в конце раунда:', 'Cards left in your hand at the end of a round:'],
        "<b>9</b> — 0 ball. Og'ir kartalardan (tuz, 10) avvalroq qutuling.":
            ['<b>9</b> — 0 очков. Избавляйтесь от тяжёлых карт (туз, 10) пораньше.',
             '<b>9</b> — 0 points. Get rid of heavy cards (ace, 10) early.'],
        "Ballingiz <b>aynan 107</b> bo'lsa — u <b>0</b> ga qaytadi!":
            ['Если у вас <b>ровно 107</b> очков — счёт сбрасывается до <b>0</b>!', 'If your score is <b>exactly 107</b>, it drops back to <b>0</b>!'],
        "Keyingi o'yinchi 1 ta karta oladi (6 bilan javob berish mumkin)": ['Следующий игрок берёт 1 карту (можно ответить шестёркой)', 'Next player draws 1 card (can answer with a 6)'],
        "Keyingi o'yinchi 2 ta karta oladi (7 bilan javob berish mumkin)": ['Следующий игрок берёт 2 карты (можно ответить семёркой)', 'Next player draws 2 cards (can answer with a 7)'],
        "Keyingi o'yinchi 4 ta karta oladi": ['Следующий игрок берёт 4 карты', 'Next player draws 4 cards'],
        "Keyingi o'yinchi navbatini o'tkazib yuboradi": ['Следующий игрок пропускает ход', 'Next player skips a turn'],
        "Yana yurasiz": ['Вы ходите ещё раз', 'You play again'],
        "Istalgan kartaga yuriladi, mast tanlaysiz": ['Кладётся на любую карту, вы выбираете масть', 'Goes on any card, you choose the suit'],
        "Maydonda <b>9♥</b>. Bir xil <b>qiymat</b> (9) yoki bir xil <b>mast</b> (♥) bilan yurish mumkin. Qaysi kartani yurasiz?":
            ['На столе <b>9♥</b>. Можно ходить картой того же <b>достоинства</b> (9) или той же <b>масти</b> (♥). Какой картой пойдёте?',
             'The table shows <b>9♥</b>. You may play the same <b>rank</b> (9) or the same <b>suit</b> (♥). Which card do you play?'],
        "To'g'ri! 9 ga 9 yuriladi — mast muhim emas.": ['Верно! На 9 кладут 9 — масть не важна.', 'Right! A 9 goes on a 9 — the suit does not matter.'],
        "Bu karta na 9, na ♥. Yana urinib ko'ring.": ['Эта карта ни 9, ни ♥. Попробуйте ещё.', 'This card is neither a 9 nor ♥. Try again.'],
        "Maydonda <b>10♠</b>. Endi mast bo'yicha topib ko'ring.": ['На столе <b>10♠</b>. Теперь найдите по масти.', 'The table shows <b>10♠</b>. Now match by suit.'],
        "Barakalla! ♠ ustiga ♠ yuriladi.": ['Молодец! На ♠ кладут ♠.', 'Well done! ♠ goes on ♠.'],
        "Mast (♠) yoki qiymat (10) mos kelishi kerak.": ['Должна совпасть масть (♠) или достоинство (10).', 'The suit (♠) or the rank (10) must match.'],
        "Maydonda <b>10♠</b>, lekin qo'lingizda mos karta yo'q. Nima qilasiz?": ['На столе <b>10♠</b>, но подходящей карты у вас нет. Что делать?', 'The table shows <b>10♠</b>, but you have no matching card. What do you do?'],
        "To'g'ri! Dekadan 1 ta karta olasiz. Mos kelsa — yurasiz, kelmasa «Pas» bosasiz.": ['Верно! Берёте 1 карту из колоды. Подошла — ходите, нет — жмёте «Пас».', 'Right! You draw 1 card. If it fits, play it; if not, tap «Pass».'],
        "Bu kartalar 10♠ ga mos emas. «Olaman» ni bosing.": ['Эти карты не подходят к 10♠. Нажмите «Беру».', 'These cards do not match 10♠. Tap «Draw».'],
        "Raqib <b>7♠</b> yurdi — sizga <b>+2</b>. Lekin <b>7</b> bilan javob bersangiz, jarima ortib keyingi o'yinchiga o'tadi!":
            ['Соперник сыграл <b>7♠</b> — вам <b>+2</b>. Но если ответить <b>7</b>, штраф вырастет и перейдёт к следующему!',
             'Your opponent played <b>7♠</b> — you get <b>+2</b>. But answer with a <b>7</b> and the penalty grows and moves to the next player!'],
        "Zo'r! Endi keyingi o'yinchi +4 karta oladi (yoki u ham 7 bilan javob beradi).": ['Отлично! Теперь следующий берёт +4 (или тоже отвечает семёркой).', 'Great! Now the next player draws +4 (or answers with a 7 too).'],
        "Jarima paytida faqat 7 bilan javob berish mumkin — dama ham yordam bermaydi.": ['Во время штрафа отвечают только семёркой — дама не поможет.', 'During a penalty only a 7 can answer — even a queen will not help.'],
        "Maydonda <b>10♣</b>. <b>Dama</b> istalgan kartaga yuriladi va keyingi mastni o'zingiz tanlaysiz.": ['На столе <b>10♣</b>. <b>Дама</b> кладётся на любую карту, и следующую масть выбираете вы.', 'The table shows <b>10♣</b>. A <b>queen</b> goes on any card and you choose the next suit.'],
        "Ajoyib! Raundni dama bilan tugatsangiz −20, Q♠ bilan esa −40 ball olasiz!": ['Отлично! Закончите раунд дамой — −20, дамой ♠ — −40 очков!', 'Great! Finish a round with a queen for −20, with Q♠ for −40 points!'],
        "Bu karta 10♣ ga mos emas. Damani sinab ko'ring.": ['Эта карта не подходит к 10♣. Попробуйте даму.', 'This card does not match 10♣. Try the queen.'],
        "Raund tugash arafasida. Qo'lda qolgan kartalar <b>ball</b> bo'lib yoziladi (kam ball — yaxshi). Ikkalasi ham mos — qaysi biridan avval qutulasiz?":
            ['Раунд скоро закончится. Оставшиеся на руке карты станут <b>очками</b> (меньше — лучше). Обе подходят — от какой избавитесь сначала?',
             'The round is about to end. Cards left in your hand become <b>points</b> (fewer is better). Both match — which do you get rid of first?'],
        "To'g'ri! Tuz — 11 ball, 9 esa 0 ball. Og'ir kartalardan avval qutuling.": ['Верно! Туз — 11 очков, а 9 — 0. Сначала избавляйтесь от тяжёлых карт.', 'Right! An ace is 11 points, a 9 is 0. Shed heavy cards first.'],
        "9 qo'lda qolsa 0 ball, tuz esa 11 ball. Og'irini avval tashlang.": ['Девятка в руке — 0 очков, туз — 11. Сбросьте тяжёлую сначала.', 'A 9 left in hand is 0 points, an ace is 11. Drop the heavy one first.'],
        "Sizda mos karta bor — yurish foydaliroq.": ['У вас есть подходящая карта — лучше сходить.', 'You have a matching card — playing it is better.'],
        "Tayyorsiz!": ['Вы готовы!', "You're ready!"],
        "Endi botlarga qarshi haqiqiy o'yinda sinab ko'ring.": ['Теперь попробуйте настоящую игру против ботов.', 'Now try a real game against bots.'],
        "Mashq o'yini (maslahat bilan)": ['Тренировка (с подсказками)', 'Practice game (with hints)'],
        "To'liq qoidalar": ['Полные правила', 'Full rules'],
        "Keyingi": ['Далее', 'Next'],

        // ── kutish xonasi ──
        "Stol kodi": ['Код стола', 'Table code'],
        "Do'stlarni taklif qilish": ['Пригласить друзей', 'Invite friends'],
        "Havolani nusxalash": ['Скопировать ссылку', 'Copy link'],
        "Telegram'da": ['В Telegram', 'In Telegram'],
        "Do'stlarni chaqirish": ['Позвать друзей', 'Invite friends'],
        "Bot qo'shish": ['Добавить бота', 'Add a bot'],
        "Stoldan chiqish": ['Выйти из-за стола', 'Leave the table'],
        "{n} o'yinchi": [v => `${v.n} ${pl(v.n, 'игрок', 'игрока', 'игроков')}`, v => `${v.n} ${en1(v.n, 'player', 'players')}`],
        "parolli": ['с паролем', 'password'],
        "yopiq": ['закрытый', 'private'],
        "O'yinchilar {a}/{b}": ['Игроки {a}/{b}', 'Players {a}/{b}'],
        "egasi": ['хозяин', 'host'],
        "bot": ['бот', 'bot'],
        "siz": ['вы', 'you'],
        "uzilgan": ['отключён', 'offline'],
        "Olib tashlash": ['Убрать', 'Remove'],
        "O'yin tugadi. Yangi o'yinni boshlash mumkin.": ['Игра окончена. Можно начать новую.', 'The game is over. You can start a new one.'],
        "O'yin tugadi. Stol egasi yangi o'yinni boshlashini kuting.": ['Игра окончена. Подождите, пока хозяин начнёт новую.', 'The game is over. Wait for the host to start a new one.'],
        "Stol to'lishi bilan o'yin boshlanadi": ['Игра начнётся, как только стол заполнится', 'The game starts as soon as the table is full'],
        "Stol egasi o'yinni boshlashini kuting": ['Подождите, пока хозяин начнёт игру', 'Wait for the host to start the game'],
        "Do'stingizga havolani yuboring yoki bot qo'shing": ['Отправьте другу ссылку или добавьте бота', 'Send a friend the link or add a bot'],
        "Yangi o'yin": ['Новая игра', 'New game'],
        "Yana mashq": ['Ещё тренировка', 'Practice again'],
        "{s} soniyada bo'sh joylarga botlar qo'shilib o'yin boshlanadi": ['Через {s} с свободные места займут боты и игра начнётся', 'In {s} s bots fill the empty seats and the game starts'],
        "Boshlanmoqda…": ['Начинается…', 'Starting…'],
        "Havola nusxalandi": ['Ссылка скопирована', 'Link copied'],
        "Havolani nusxalang:": ['Скопируйте ссылку:', 'Copy the link:'],
        "108 o'ynaymizmi? Stol: {code}": ['Сыграем в 108? Стол: {code}', 'Up for a game of 108? Table: {code}'],
        "108 karta o'yini": ['Карточная игра 108', '108 card game'],
        "Stoldan chiqasizmi? O'yin davom etadi, siz o'rningizga kompyuter o'ynaydi.": ['Выйти из-за стола? Игра продолжится, за вас сыграет компьютер.', 'Leave the table? The game goes on and the computer plays for you.'],
        "Hozirgi o'yindan chiqasizmi? O'rningizga kompyuter o'ynaydi.": ['Выйти из текущей игры? За вас сыграет компьютер.', 'Leave the current game? The computer will play for you.'],

        // ── o'yin stoli ──
        "Raund": ['Раунд', 'Round'],
        "Deka": ['Колода', 'Deck'],
        "Rejim": ['Режим', 'Mode'],
        "Mashq": ['Тренировка', 'Practice'],
        "Chiqish": ['Выйти', 'Leave'],
        "Karta olish": ['Взять карту', 'Draw a card'],
        "{n} ta": [v => `${v.n} ${pl(v.n, 'карта', 'карты', 'карт')}`, v => `${v.n} ${en1(v.n, 'card', 'cards')}`],
        "Raund tugadi": ['Раунд окончен', 'Round over'],
        "Tayyor": ['Готов', 'Ready'],
        "Batafsil hisob": ['Подробный счёт', 'Detailed score'],
        "Ball:": ['Очки:', 'Score:'],
        "Raund hozir tugasa qo'lingizdagi kartalar shuncha ball beradi (9 lar hisoblanmaydi)": ['Столько очков дадут карты на руке, если раунд закончится сейчас (девятки не считаются)', 'Points your hand would score if the round ended now (9s do not count)'],
        "Qo'lda:": ['В руке:', 'In hand:'],
        "Raund:": ['Раунд:', 'Round:'],
        "Kartalar kutilmoqda…": ['Ждём карты…', 'Waiting for cards…'],
        "Olaman": ['Беру', 'Draw'],
        "+{n} olaman": ['Беру +{n}', 'Draw +{n}'],
        "Kutilmoqda…": ['Ожидание…', 'Waiting…'],
        "Pas": ['Пас', 'Pass'],
        "pas": ['пас', 'pass'],
        "Maslahat": ['Подсказка', 'Hint'],
        "Hisoblar": ['Счёт', 'Scores'],
        "Kompyuter siz o'rningizga o'ynayapti": ['Компьютер играет за вас', 'The computer is playing for you'],
        "Qaytdim": ['Я вернулся', "I'm back"],
        "Mast Tanlang": ['Выберите масть', 'Choose a suit'],
        "Qo'lingizdagi kartaga qarab tanlang:": ['Выбирайте по картам на руке:', 'Choose based on the cards in your hand:'],
        "Pika": ['Пики', 'Spades'], "Chirva": ['Червы', 'Hearts'], "G'isht": ['Бубны', 'Diamonds'], "Chillik": ['Трефы', 'Clubs'],
        "Raund Tugadi": ['Раунд окончен', 'Round over'],
        "Menyuga": ['В меню', 'Menu'],
        "Parolli stol": ['Стол с паролем', 'Password-protected table'],
        "Stol egasidan parolni so'rang": ['Спросите пароль у хозяина стола', 'Ask the host for the password'],
        "Bekor": ['Отмена', 'Cancel'],
        "Siz": ['Вы', 'You'],
        "Siz:": ['Вы:', 'You:'],
        "Jami": ['Итого', 'Total'],
        "Jami:": ['Итого:', 'Total:'],
        "· Jami:": ['· Итого:', '· Total:'],
        "Ulanmoqda…": ['Подключение…', 'Connecting…'],
        "Ulandi": ['Подключено', 'Connected'],
        "Xato": ['Ошибка', 'Error'],
        "Xato {n}": ['Ошибка {n}', 'Error {n}'],
        "Uzildi": ['Отключено', 'Disconnected'],
        "Boshqa oynada": ['В другом окне', 'In another window'],
        "Aloqa yo'q, qayta ulanmoqda…": ['Нет связи, переподключение…', 'No connection, reconnecting…'],
        "deka bo'sh — pas": ['колода пуста — пас', 'deck empty — pass'],
        "Deka bo'sh! Navbat o'tkazildi.": ['Колода пуста! Ход передан.', 'The deck is empty! Turn passed.'],
        "Deka qayta aralashtirilyapti…": ['Колода перемешивается…', 'Reshuffling the deck…'],
        "Raund {n} boshlandi!": ['Раунд {n} начался!', 'Round {n} has started!'],
        "Karta oldingiz. Yuring yoki \"Pas\" bosing.": ['Вы взяли карту. Ходите или нажмите «Пас».', 'You drew a card. Play it or tap «Pass».'],
        "karta oldi": ['взял(а) карту', 'drew a card'],
        "+{n} jarima oldi": ['взял(а) +{n} штрафных', 'took +{n} penalty'],
        "{name} +{n} jarima karta oldi!": [v => `${v.name}: +${v.n} ${pl(v.n, 'штрафная карта', 'штрафные карты', 'штрафных карт')}!`, v => `${v.name}: +${v.n} penalty ${en1(v.n, 'card', 'cards')}!`],
        "{name} uzildi — o'rniga kompyuter o'ynaydi": ['{name} отключился — за него играет компьютер', '{name} disconnected — the computer plays for them'],
        "{name} qaytdi": ['{name} вернулся', '{name} is back'],
        "{name} 107 → 0 ga qaytdi!": ['{name}: 107 → 0!', '{name}: 107 → 0!'],
        "{n} ball": [v => `${v.n} ${pl(v.n, 'очко', 'очка', 'очков')}`, v => `${v.n} ${en1(v.n, 'point', 'points')}`],
        "Kartasi qolmadi": ['Карт не осталось', 'No cards left'],
        "qolmadi": ['пусто', 'empty'],
        "Raund natijasi": ['Итог раунда', 'Round result'],
        "Boshqalar kutilmoqda…": ['Ждём остальных…', 'Waiting for others…'],
        "Siz g'olib bo'ldingiz!": ['Вы победили!', 'You won!'],
        "G'olib: {name}": ['Победитель: {name}', 'Winner: {name}'],
        "Raund hisobi": ['Счёт раунда', 'Round score'],
        "O'yin G'olibi — Siz!": ['Победитель игры — вы!', 'You won the game!'],
        "O'yin Tugadi!": ['Игра окончена!', 'Game over!'],
        "{a}/{b} tayyor": ['{a}/{b} готовы', '{a}/{b} ready'],
        "Keyingi raund {s} soniyada": ['Следующий раунд через {s} с', 'Next round in {s} s'],
        "Keyingi raund {s} soniyada · {a}/{b} tayyor": ['Следующий раунд через {s} с · {a}/{b} готовы', 'Next round in {s} s · {a}/{b} ready'],
        "Boshlanmoqda… · {a}/{b} tayyor": ['Начинается… · {a}/{b} готовы', 'Starting… · {a}/{b} ready'],
        "Qo'lingiz bo'sh": ['Рука пуста', 'Your hand is empty'],
        "Mening kartalarim": ['Мои карты', 'My cards'],
        "Hozir siz navbatda emassiz!": ['Сейчас не ваш ход!', "It's not your turn!"],
        "Avval yuring yoki \"Yo'q\" tugmasini bosing!": ['Сначала сходите или нажмите «Пас»!', 'Play first or tap «Pass»!'],
        "Avval yuring yoki \"Pas\" bosing": ['Сначала сходите или нажмите «Пас»', 'Play first or tap «Pass»'],
        "+{n} karta oling yoki javob bering!": ['Возьмите +{n} или ответьте!', 'Take +{n} or answer!'],
        "Sizning navbatingiz!": ['Ваш ход!', 'Your turn!'],
        "{name} yurmoqda…": ['{name} ходит…', '{name} is playing…'],
        "Vaqt tugadi — siz o'rningizga yurildi": ['Время вышло — за вас сходили', 'Time is up — a move was made for you'],
        "O'yin boshqa oynada ochildi": ['Игра открыта в другом окне', 'The game was opened in another window'],
        // maslahatlar (mashq o'yini)
        "{card} bilan javob bering — jarima ortib keyingi o'yinchiga o'tadi.": ['Ответьте картой {card} — штраф вырастет и перейдёт к следующему.', 'Answer with {card} — the penalty grows and moves to the next player.'],
        "Javob beradigan karta yo'q — jarimani oling.": ['Нечем ответить — возьмите штрафные карты.', 'Nothing to answer with — take the penalty.'],
        "Mos karta yo'q — dekadan 1 ta oling.": ['Подходящей карты нет — возьмите 1 из колоды.', 'No matching card — draw 1 from the deck.'],
        "Olingan karta ham mos kelmadi — «Pas» bosing.": ['Взятая карта тоже не подошла — нажмите «Пас».', 'The drawn card does not fit either — tap «Pass».'],
        "Oxirgi karta — dama! Raundni dama bilan tugatsangiz minus ball olasiz.": ['Последняя карта — дама! Закончите раунд дамой и получите минус очки.', 'Last card is a queen! Finish the round with it for minus points.'],
        "Boshqa mos karta yo'q — damani yuring va {suit} mastini tanlang (qo'lingizda ko'p).": ['Других подходящих нет — сыграйте даму и выберите {suit} (их у вас больше всего).', 'No other match — play the queen and choose {suit} (you hold the most of it).'],
        "{card} — oxirgi kartangiz, raundni tugatasiz!": ['{card} — ваша последняя карта, вы закончите раунд!', '{card} is your last card — you finish the round!'],
        "{card} yuring — 8 dan keyin yana o'zingiz yurasiz.": ['Сыграйте {card} — после 8 вы снова ходите.', 'Play {card} — after an 8 you play again.'],
        "{card} yuring — keyingi o'yinchi jarima kartalarini oladi.": ['Сыграйте {card} — следующий игрок возьмёт штрафные карты.', 'Play {card} — the next player takes penalty cards.'],
        "{card} yuring — keyingi o'yinchi navbatini o'tkazib yuboradi.": ['Сыграйте {card} — следующий игрок пропустит ход.', 'Play {card} — the next player skips a turn.'],
        "{card} — og'ir karta ({pts} ball). Undan avvalroq qutuling.": ['{card} — тяжёлая карта ({pts} очков). Избавьтесь от неё пораньше.', '{card} is a heavy card ({pts} points). Get rid of it early.'],
        "{card} yuring — mast yoki qiymat mos keladi.": ['Сыграйте {card} — совпадает масть или достоинство.', 'Play {card} — the suit or rank matches.'],

        // ── server xatolari ──
        "Kamida 2 o'yinchi kerak! (\"Bot qo'shish\" mumkin)": ['Нужно минимум 2 игрока! (можно «Добавить бота»)', 'At least 2 players needed! (you can «Add a bot»)'],
        "Avval do'st sifatida qo'shing": ['Сначала добавьте в друзья', 'Add them as a friend first'],
        "Avval stol yarating yoki stolga o'tiring": ['Сначала создайте стол или сядьте за стол', 'Create or join a table first'],
        "Avval yerdan karta oling!": ['Сначала возьмите карту!', 'Draw a card first!'],
        "Biroz kuting — taklif yuborilgan": ['Подождите — приглашение уже отправлено', 'Please wait — an invitation was already sent'],
        "Bot topilmadi": ['Бот не найден', 'Bot not found'],
        "Bu stolda o'yin allaqachon boshlangan": ['За этим столом игра уже началась', 'A game has already started at this table'],
        "Bugungi sovg'ani olgansiz — ertaga qaytib keling!": ['Сегодняшний подарок уже получен — приходите завтра!', 'You already claimed today\'s gift — come back tomorrow!'],
        "Buni faqat stol egasi qila oladi": ['Это может только хозяин стола', 'Only the host can do that'],
        "Do'stingiz allaqachon stolda": ['Друг уже за столом', 'Your friend is already at the table'],
        "Do'stingiz hozir onlayn emas": ['Друг сейчас не в сети', 'Your friend is offline right now'],
        "Do'stlar soni chegarasiga yetdingiz": ['Достигнут лимит друзей', 'You have reached the friend limit'],
        "Foydalanuvchi topilmadi": ['Пользователь не найден', 'User not found'],
        "Ism 2–20 belgidan iborat bo'lsin": ['Имя — от 2 до 20 символов', 'Name must be 2–20 characters'],
        "Mehmon sifatida kirish o'chirilgan": ['Гостевой вход отключён', 'Guest sign-in is disabled'],
        "Noto'g'ri foydalanuvchi": ['Неверный пользователь', 'Invalid user'],
        "O'yin allaqachon boshlangan!": ['Игра уже началась!', 'The game has already started!'],
        "O'yin boshlangan": ['Игра началась', 'The game has started'],
        "O'yin faol emas!": ['Игра не идёт!', 'No game in progress!'],
        "O'yin hali tugamagan": ['Игра ещё не закончена', 'The game is not over yet'],
        "O'yinchilar soni 2–4 bo'lishi kerak": ['Игроков должно быть 2–4', 'There must be 2–4 players'],
        "O'yinni stol egasi boshlaydi": ['Игру начинает хозяин стола', 'The host starts the game'],
        "O'zingizni qo'sha olmaysiz": ['Нельзя добавить себя', "You can't add yourself"],
        "Parol juda uzun": ['Пароль слишком длинный', 'Password is too long'],
        "Parol noto'g'ri": ['Неверный пароль', 'Wrong password'],
        "Siz bu stolda emassiz": ['Вы не за этим столом', 'You are not at this table'],
        "Siz hech qaysi stolda emassiz": ['Вы не за столом', 'You are not at any table'],
        "Siz navbatda emassiz!": ['Сейчас не ваш ход!', "It's not your turn!"],
        "Sizda bu karta yo'q!": ['У вас нет этой карты!', "You don't have that card!"],
        "Stol to'liq": ['Стол заполнен', 'The table is full'],
        "Stol to'liq ({n} o'yinchi)": ['Стол заполнен ({n} игрока)', 'The table is full ({n} players)'],
        "Stol topilmadi: {code}": ['Стол не найден: {code}', 'Table not found: {code}'],
        "Stolda bo'sh joy yo'q yoki o'yin boshlangan": ['Нет свободных мест или игра уже началась', 'No free seats or the game has started'],
        "Telegram imzosi noto'g'ri": ['Неверная подпись Telegram', 'Invalid Telegram signature'],
        "Telegram ma'lumoti eskirgan, qayta kiring": ['Данные Telegram устарели, войдите снова', 'Telegram data expired, sign in again'],
        "Telegram orqali kirish sozlanmagan": ['Вход через Telegram не настроен', 'Telegram sign-in is not configured'],
        "Maslahat faqat mashq o'yinida": ['Подсказки — только в тренировке', 'Hints are only available in practice games'],
        "Kirish kerak": ['Нужно войти', 'Please sign in'],
        "Karta ma'lumoti to'liq emas": ['Неполные данные карты', 'Incomplete card data'],
    };

    // ── tarjima mexanizmi ──
    const exact = new Map(), patterns = [];
    const NUM = new Set(['n', 'a', 'b', 's', 'd', 'p', 'pts']);   // faqat son o'rinlari
    const idx = LANG === 'ru' ? 0 : 1;
    for (const k in D) {
        const val = D[k][idx];
        if (k.indexOf('{') >= 0) {
            const names = [];
            const re = new RegExp('^' + k.replace(/[.*+?^$()|[\]\\]/g, '\\$&')
                .replace(/\{(\w+)\}/g, (m, n) => { names.push(n); return NUM.has(n) ? '([-+−]?[\\d][\\d\\s.,]*)' : '(.+?)'; }) + '$');
            patterns.push({ re, names, val });
        }
        exact.set(k, val);
    }
    function fill(val, vars) {
        if (typeof val === 'function') return val(vars);
        return val.replace(/\{(\w+)\}/g, (m, n) => (vars[n] !== undefined ? vars[n] : m));
    }
    function core(s, depth) {
        if (exact.has(s)) { const v = exact.get(s); return typeof v === 'function' ? null : v; }
        for (const p of patterns) {
            const m = p.re.exec(s);
            if (!m) continue;
            const vars = {};
            // o'rindagi qiymat ham tarjima qilinadi ("Siz" → "Вы")
            p.names.forEach((n, i) => { vars[n] = depth < 2 ? (look(m[i + 1], depth + 1) ?? m[i + 1]) : m[i + 1]; });
            return fill(p.val, vars);
        }
        return null;
    }
    const HAS_LETTER = /\p{L}/u;
    function look(s, depth) {
        if (!s || !HAS_LETTER.test(s)) return null;
        let r = core(s, depth || 0);
        if (r !== null) return r;
        const m = /^([^\p{L}\p{N}«"(+]*)(.*?)([^\p{L}\p{N}»")!?.…]*)$/su.exec(s);
        if (m && (m[1] || m[3]) && m[2]) {
            r = core(m[2], depth || 0);
            if (r !== null) return m[1] + r + m[3];
        }
        return null;
    }

    /** Matnni tanlangan tilga o'giradi. vars bo'lsa — kalit shablon sifatida ishlatiladi */
    function tr(s, vars) {
        if (s === undefined || s === null) return '';
        s = String(s);
        if (vars) {
            if (LANG === 'uz') return fill(s, vars);
            const v = exact.get(s);
            if (v !== undefined) return fill(v, vars);
            const r = look(fill(s, vars));
            return r !== null ? r : fill(s, vars);
        }
        if (LANG === 'uz') return s;
        const r = look(s);
        return r !== null ? r : s;
    }

    // ── sahifani tarjima qilish ──
    const ATTRS = ['placeholder', 'title'];
    function skip(el) { return el && el.closest && el.closest('[translate="no"],script,style'); }
    function doText(node) {
        const v = node.nodeValue;
        if (!v || !HAS_LETTER.test(v)) return;
        const t = v.trim();
        const r = look(t);
        if (r !== null && r !== t) node.nodeValue = v.replace(t, r);
    }
    function doAttrs(el) {
        for (const a of ATTRS) {
            const v = el.getAttribute && el.getAttribute(a);
            if (v) { const r = look(v.trim()); if (r !== null && r !== v) el.setAttribute(a, r); }
        }
    }
    function walk(root) {
        if (root.nodeType === 3) { if (!skip(root.parentElement)) doText(root); return; }
        if (root.nodeType !== 1 || skip(root)) return;
        doAttrs(root);
        const w = document.createTreeWalker(root, NodeFilter.SHOW_ELEMENT | NodeFilter.SHOW_TEXT, {
            acceptNode: n => (n.nodeType === 1 && (n.getAttribute('translate') === 'no' || n.tagName === 'SCRIPT' || n.tagName === 'STYLE'))
                ? NodeFilter.FILTER_REJECT : NodeFilter.FILTER_ACCEPT
        });
        let n;
        while ((n = w.nextNode())) n.nodeType === 3 ? doText(n) : doAttrs(n);
    }
    function start() {
        document.documentElement.lang = LANG;
        if (LANG === 'uz') return;
        walk(document.body);
        new MutationObserver(list => {
            for (const m of list) {
                if (m.type === 'childList') m.addedNodes.forEach(walk);
                else if (m.type === 'characterData') { if (!skip(m.target.parentElement)) doText(m.target); }
                else if (m.type === 'attributes') doAttrs(m.target);
            }
        }).observe(document.body, { childList: true, subtree: true, characterData: true, attributes: true, attributeFilter: ATTRS });
    }
    if (document.body) start(); else document.addEventListener('DOMContentLoaded', start);

    function setLang(l) {
        if (l !== 'uz' && l !== 'ru' && l !== 'en') return;
        localStorage.setItem('g108_lang', l);
        location.reload();
    }

    window.LANG = LANG;
    window.LOCALE = LOCALE;
    window.tr = tr;
    window.setLang = setLang;
})();
