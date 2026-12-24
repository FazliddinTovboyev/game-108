package com.example.game108.profil;

/** Foydalanuvchi statistikasi (user_stats + do'stlar soni + sovg'a seriyasi) */
public record Statistika(int games, int wins, int onlineGames, int roundsWon,
                         int queenFinishes, int spadesQueenFinishes, int resets107, int spadesKings,
                         int cleanWins, int winStreak, int bestStreak, int friends, int giftStreak, int rating) {

    public static Statistika empty(int friends, int giftStreak) {
        return new Statistika(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, friends, giftStreak, 1000);
    }

    public int winRate() { return games == 0 ? 0 : Math.round(wins * 100f / games); }
}
