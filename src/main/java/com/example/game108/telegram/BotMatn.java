package com.example.game108.telegram;

import java.util.Map;

/** Bot matnlari uch tilda (Telegram'dagi language_code bo'yicha: uz — standart, ru, en) */
final class BotMatn {

    private BotMatn() {}

    static int til(String languageCode) {
        String l = languageCode == null ? "" : languageCode.toLowerCase();
        if (l.startsWith("uz")) return 0;
        if (l.startsWith("ru") || l.startsWith("kk") || l.startsWith("ky") || l.startsWith("tg")
                || l.startsWith("be") || l.startsWith("uk")) return 1;
        if (l.startsWith("en")) return 2;
        return 0;
    }

    static String get(String key, int til) {
        String[] v = M.get(key);
        if (v == null) return key;
        return v[Math.max(0, Math.min(v.length - 1, til))];
    }

    static String get(String key, int til, Object... args) { return get(key, til).formatted(args); }

    private static final Map<String, String[]> M = Map.ofEntries(
            Map.entry("play", new String[]{"🃏 O'ynash", "🃏 Играть", "🃏 Play"}),
            Map.entry("practice", new String[]{"🎓 Mashq o'yini", "🎓 Тренировка", "🎓 Practice"}),
            Map.entry("invite_btn", new String[]{"👥 Do'stni taklif qilish", "👥 Пригласить друга", "👥 Invite a friend"}),
            Map.entry("join_btn", new String[]{"🃏 Stolga o'tirish", "🃏 Сесть за стол", "🃏 Join the table"}),
            Map.entry("start", new String[]{
                    "🃏 Game 108 — o'zbekcha «108» karta o'yini.\n\nDo'stlar bilan yoki botlarga qarshi onlayn o'ynang: "
                            + "tez o'yin, o'z stolingiz, parolli stol va taklif havolalari. Yangi bo'lsangiz — «Mashq o'yini» maslahat bilan o'rgatadi.",
                    "🃏 Game 108 — узбекская карточная игра «108».\n\nИграйте онлайн с друзьями или против ботов: "
                            + "быстрая игра, свой стол, стол с паролем и ссылки-приглашения. Новичкам — «Тренировка» с подсказками.",
                    "🃏 Game 108 — the Uzbek card game «108».\n\nPlay online with friends or against bots: "
                            + "quick game, your own table, password tables and invite links. New? «Practice» teaches you with hints."}),
            Map.entry("login_ok", new String[]{"✅ Kirish tasdiqlandi! Saytga qayting — o'yin ochildi.",
                    "✅ Вход подтверждён! Вернитесь на сайт — игра открыта.", "✅ Sign-in confirmed! Go back to the site — the game is open."}),
            Map.entry("login_old", new String[]{"⌛ Bu havola eskirgan. Saytda «Telegram orqali kirish»ni qayta bosing.",
                    "⌛ Ссылка устарела. Нажмите «Войти через Telegram» на сайте ещё раз.", "⌛ This link has expired. Tap «Sign in with Telegram» on the site again."}),
            Map.entry("invited", new String[]{"🃏 Sizni 108 o'yiniga taklif qilishdi! Stol: %s",
                    "🃏 Вас пригласили в игру 108! Стол: %s", "🃏 You are invited to a game of 108! Table: %s"}),
            Map.entry("other", new String[]{"O'yinni ochish uchun /start bosing.", "Чтобы открыть игру, нажмите /start.", "Tap /start to open the game."}),
            Map.entry("help", new String[]{"""
                    📖 Qisqacha qoidalar
                    • Kartani mast yoki qiymati bo'yicha yuring; mos karta bo'lmasa — 1 ta karta oling, keyin «Pas».
                    • 6 → keyingisiga +1, 7 → +2, K♠ → +4 karta (6 ga 6, 7 ga 7 bilan javob beriladi).
                    • 8 — yana o'zingiz yurasiz (8 bilan tugatib bo'lmaydi).
                    • Tuz (A) — keyingi o'yinchi navbatni o'tkazadi.
                    • Dama (Q) — istalgan kartaga, mastni o'zingiz tanlaysiz. Dama bilan tugatsangiz −20, Q♠ bilan −40.
                    • Raund oxirida qo'ldagi kartalar ballga qo'shiladi (9 lar hisoblanmaydi).
                    • Ball aynan 107 bo'lsa — 0 ga qaytadi. Kimdir 108 ga yetsa o'yin tugaydi, eng kam ball yutadi.""", """
                    📖 Правила кратко
                    • Ходите картой той же масти или достоинства; нет подходящей — возьмите 1 карту, затем «Пас».
                    • 6 → следующему +1, 7 → +2, K♠ → +4 карты (на 6 отвечают 6, на 7 — 7).
                    • 8 — ходите ещё раз (восьмёркой закончить нельзя).
                    • Туз (A) — следующий игрок пропускает ход.
                    • Дама (Q) — на любую карту, масть выбираете вы. Закончили дамой — −20, дамой ♠ — −40.
                    • В конце раунда карты на руке идут в очки (девятки не считаются).
                    • Ровно 107 очков — сброс до 0. Кто-то дошёл до 108 — игра окончена, побеждает тот, у кого меньше очков.""", """
                    📖 Rules in short
                    • Play a card of the same suit or rank; no match — draw 1 card, then «Pass».
                    • 6 → next player +1, 7 → +2, K♠ → +4 cards (answer a 6 with a 6, a 7 with a 7).
                    • 8 — you play again (you cannot finish with an 8).
                    • Ace — the next player skips a turn.
                    • Queen — goes on any card, you choose the suit. Finish with a queen: −20, with Q♠: −40.
                    • At the end of a round the cards in your hand become points (9s do not count).
                    • Exactly 107 points drops to 0. When someone reaches 108 the game ends; the fewest points wins."""}),
            Map.entry("cmd_start", new String[]{"O'yinni ochish", "Открыть игру", "Open the game"}),
            Map.entry("cmd_help", new String[]{"Qoidalar qisqacha", "Правила кратко", "Rules in short"}),
            Map.entry("short_desc", new String[]{"108 — o'zbekcha karta o'yini: do'stlar bilan onlayn, botlarga qarshi mashq.",
                    "108 — узбекская карточная игра: онлайн с друзьями и тренировка с ботами.",
                    "108 — the Uzbek card game: online with friends, practice against bots."}),
            Map.entry("desc", new String[]{"🃏 «108» karta o'yini — Telegram ichida.\n\n• Do'stlar bilan onlayn stol\n• Botlarga qarshi maslahatli mashq\n• Reyting, yutuqlar, kunlik sovg'a\n\nTangalar faqat o'yin ichida — pulga almashtirilmaydi.",
                    "🃏 Карточная игра «108» — прямо в Telegram.\n\n• Онлайн-стол с друзьями\n• Тренировка против ботов с подсказками\n• Рейтинг, достижения, ежедневный подарок\n\nМонеты только игровые — на деньги не обмениваются.",
                    "🃏 The «108» card game — right inside Telegram.\n\n• Online tables with friends\n• Practice against bots with hints\n• Rating, achievements, daily gift\n\nCoins are in-game only — never exchanged for money."}),
            Map.entry("inl_title", new String[]{"🃏 108 o'ynashga taklif", "🃏 Приглашение в 108", "🃏 Invite to play 108"}),
            Map.entry("inl_desc", new String[]{"Do'stlaringizni karta o'yiniga chaqiring", "Позовите друзей в карточную игру", "Call your friends to a card game"}),
            Map.entry("inl_text", new String[]{"🃏 108 o'ynaymizmi? Tugmani bosing — o'yin Telegram ichida ochiladi.",
                    "🃏 Сыграем в 108? Нажмите кнопку — игра откроется прямо в Telegram.",
                    "🃏 Up for a game of 108? Tap the button — the game opens right in Telegram."}),
            Map.entry("inl_table_title", new String[]{"🃏 %s stoliga taklif", "🃏 Приглашение за стол %s", "🃏 Invite to table %s"}),
            Map.entry("inl_table_desc", new String[]{"%d/%d o'yinchi · bo'sh joy bor", "%d/%d игроков · есть места", "%d/%d players · seats free"}),
            Map.entry("inl_table_text", new String[]{"🃏 108 o'ynaymizmi? Stol: %s\nTugmani bosing va stolga o'tiring.",
                    "🃏 Сыграем в 108? Стол: %s\nНажмите кнопку и садитесь за стол.",
                    "🃏 Up for a game of 108? Table: %s\nTap the button to take a seat."}),
            Map.entry("share_text", new String[]{"🃏 %s sizni 108 o'yiniga chaqiryapti! Stol: %s",
                    "🃏 %s зовёт вас сыграть в 108! Стол: %s", "🃏 %s invites you to play 108! Table: %s"})
    );
}
