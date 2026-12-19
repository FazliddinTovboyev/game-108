package com.example.game108.profil;

import java.util.function.ToIntFunction;

/**
 * Yutuqlar (achievements). Har biri statistikadagi bitta ko'rsatkichga bog'langan:
 * ko'rsatkich {@code target} ga yetganda ochiladi va {@code reward} virtual tanga beradi.
 */
public enum Yutuq {
    FIRST_GAME   ("🎴", "Birinchi qadam",    "Birinchi o'yiningizni oxirigacha o'ynang",         Statistika::games,               1,   50),
    GAMES_10     ("🃏", "O'yinchi",          "10 ta o'yin o'ynang",                              Statistika::games,              10,  100),
    GAMES_50     ("🎲", "Tajribali",         "50 ta o'yin o'ynang",                              Statistika::games,              50,  300),
    GAMES_200    ("🏛", "Faxriy o'yinchi",   "200 ta o'yin o'ynang",                             Statistika::games,             200, 1000),
    FIRST_WIN    ("🏆", "Birinchi g'alaba",  "Birinchi marta o'yinni yuting",                    Statistika::wins,                1,  100),
    WINS_10      ("🥇", "G'olib",            "10 ta o'yinda g'olib bo'ling",                     Statistika::wins,               10,  300),
    WINS_50      ("👑", "Chempion",          "50 ta o'yinda g'olib bo'ling",                     Statistika::wins,               50, 1000),
    ROUNDS_25    ("✋", "Qo'li yengil",      "25 ta raundni birinchi bo'lib tugating",           Statistika::roundsWon,          25,  150),
    ROUNDS_100   ("⚡", "Chaqqon",           "100 ta raundni birinchi bo'lib tugating",          Statistika::roundsWon,         100,  500),
    QUEEN_FINISH ("👸", "Dama bilan",        "Raundni dama bilan tugating (−20 ball)",           Statistika::queenFinishes,       1,  100),
    SPADES_QUEEN ("🖤", "Qora dama",         "Raundni Q♠ bilan tugating (−40 ball)",             Statistika::spadesQueenFinishes, 1,  200),
    RESET_107    ("🔄", "107 → 0",           "Aynan 107 ball to'plab, 0 ga qayting",             Statistika::resets107,           1,  200),
    SPADES_KING  ("🗡", "Qora qirol",        "K♠ bilan raqibga 10 marta +4 karta bering",        Statistika::spadesKings,        10,  150),
    STREAK_3     ("🔥", "Ketma-ket 3",       "Ketma-ket 3 ta o'yinda yuting",                    Statistika::bestStreak,          3,  300),
    CLEAN_WIN    ("✨", "Toza g'alaba",      "O'yinni 0 yoki undan kam ball bilan yuting",       Statistika::cleanWins,           1,  300),
    ONLINE_10    ("🌐", "Jonli raqiblar",    "Boshqa odamlar bilan 10 ta o'yin o'ynang",         Statistika::onlineGames,        10,  200),
    FRIENDS_3    ("👥", "Do'stona",          "3 ta do'st qo'shing",                              Statistika::friends,             3,  100),
    GIFT_7       ("🎁", "Sodiq",             "Kunlik sovg'ani 7 kun ketma-ket oling",            Statistika::giftStreak,          7,  300);

    public final String emoji, title, desc;
    public final ToIntFunction<Statistika> metric;
    public final int target, reward;

    Yutuq(String emoji, String title, String desc, ToIntFunction<Statistika> metric, int target, int reward) {
        this.emoji = emoji; this.title = title; this.desc = desc;
        this.metric = metric; this.target = target; this.reward = reward;
    }

    public int progress(Statistika s) { return Math.min(target, metric.applyAsInt(s)); }
    public boolean reached(Statistika s) { return metric.applyAsInt(s) >= target; }
}
