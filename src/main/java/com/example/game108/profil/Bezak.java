package com.example.game108.profil;

/**
 * Bezaklar: karta orqasi va stol rangi. Narxi — faqat virtual tangada.
 * Ba'zilari tangaga emas, yutuqqa ochiladi ({@code requires}).
 * Ko'rinishi mijozda (CSS) — kod bo'yicha.
 */
public enum Bezak {
    BACK_KLASSIK   (Tur.BACK,  "Ko'k klassik",     0,    null),
    BACK_ATLAS     (Tur.BACK,  "Atlas",            800,  null),
    BACK_SUZANI    (Tur.BACK,  "So'zana",          1200, null),
    BACK_TUN       (Tur.BACK,  "Yulduzli tun",     1500, null),
    BACK_OLTIN     (Tur.BACK,  "Oltin",            3000, null),
    BACK_CHEMPION  (Tur.BACK,  "Chempion",         0,    Yutuq.WINS_10),
    TABLE_YASHIL   (Tur.TABLE, "Yashil movut",     0,    null),
    TABLE_KOK      (Tur.TABLE, "Ko'k movut",       600,  null),
    TABLE_BORDO    (Tur.TABLE, "Bordo",            900,  null),
    TABLE_YONGOQ   (Tur.TABLE, "Yong'oq taxta",    1500, null),
    TABLE_SAMARQAND(Tur.TABLE, "Samarqand ko'ki",  2500, null),
    TABLE_TUN      (Tur.TABLE, "Tungi stol",       0,    Yutuq.STREAK_3);

    public enum Tur { BACK, TABLE }

    public final Tur tur;
    public final String nom;
    public final int narx;
    public final Yutuq requires;

    Bezak(Tur tur, String nom, int narx, Yutuq requires) {
        this.tur = tur; this.nom = nom; this.narx = narx; this.requires = requires;
    }

    /** Tekin va yutuq talab qilmaydigan — hammada bor */
    public boolean standart() { return narx == 0 && requires == null; }

    public static Bezak standart(Tur tur) { return tur == Tur.BACK ? BACK_KLASSIK : TABLE_YASHIL; }

    public static Bezak of(String code) {
        try { return valueOf(code == null ? "" : code.trim().toUpperCase(java.util.Locale.ROOT)); }
        catch (IllegalArgumentException e) { throw new IllegalArgumentException("Bezak topilmadi"); }
    }
}
