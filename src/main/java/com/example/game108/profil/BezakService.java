package com.example.game108.profil;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Bezaklar do'koni: virtual tangaga karta orqasi va stol rangini olish, kiyish.
 * Tangalar faqat o'yinda topiladi — real pulga sotib olinmaydi va almashtirilmaydi.
 */
@Service
@RequiredArgsConstructor
public class BezakService {

    private final JdbcTemplate jdbc;
    private final ProfilService profil;

    public Set<String> owned(long uid) {
        return new HashSet<>(jdbc.queryForList("SELECT code FROM user_items WHERE user_id = ?", String.class, uid));
    }

    /** O'yinchida bormi: standart, sotib olingan yoki yutuq bilan ochilgan */
    boolean has(long uid, Bezak b, Set<String> owned, Set<String> ach) {
        if (b.standart()) return true;
        if (b.requires != null) return ach.contains(b.requires.name());
        return owned.contains(b.name());
    }

    /** Hozir kiyilgan bezaklar: {back, table} */
    public Map<String, String> equipped(long uid) {
        List<String[]> l = jdbc.query("SELECT card_back, table_theme FROM users WHERE id = ?",
                (rs, i) -> new String[]{rs.getString(1), rs.getString(2)}, uid);
        String back = l.isEmpty() || l.get(0)[0] == null ? Bezak.BACK_KLASSIK.name() : l.get(0)[0];
        String table = l.isEmpty() || l.get(0)[1] == null ? Bezak.TABLE_YASHIL.name() : l.get(0)[1];
        return Map.of("back", back, "table", table);
    }

    public Map<String, Object> shop(long uid) {
        Set<String> own = owned(uid), ach = profil.unlocked(uid);
        Map<String, String> eq = equipped(uid);
        List<Map<String, Object>> items = new ArrayList<>();
        for (Bezak b : Bezak.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("code", b.name());
            m.put("type", b.tur.name());
            m.put("name", b.nom);
            m.put("price", b.narx);
            if (b.requires != null) {
                m.put("requires", b.requires.name());
                m.put("requiresTitle", b.requires.title);
                m.put("requiresEmoji", b.requires.emoji);
            }
            m.put("owned", has(uid, b, own, ach));
            m.put("equipped", b.name().equals(eq.get(b.tur == Bezak.Tur.BACK ? "back" : "table")));
            items.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("coins", profil.coins(uid));
        out.put("equipped", eq);
        out.put("items", items);
        return out;
    }

    /** Tangaga sotib oladi va darhol kiyadi */
    public synchronized Map<String, Object> buy(long uid, String code) {
        Bezak b = Bezak.of(code);
        if (has(uid, b, owned(uid), profil.unlocked(uid))) throw new IllegalStateException("Bu bezak allaqachon sizda");
        if (b.requires != null) throw new IllegalStateException("Bu bezak «" + b.requires.title + "» yutug'i bilan ochiladi");
        int n = jdbc.update("UPDATE users SET coins = coins - ? WHERE id = ? AND coins >= ?", b.narx, uid, b.narx);
        if (n == 0) throw new IllegalStateException("Tanga yetarli emas");
        jdbc.update("INSERT INTO user_items (user_id, code) VALUES (?, ?)", uid, b.name());
        equip(uid, b);
        return shop(uid);
    }

    public Map<String, Object> use(long uid, String code) {
        Bezak b = Bezak.of(code);
        if (!has(uid, b, owned(uid), profil.unlocked(uid))) throw new IllegalStateException("Avval bu bezakni oling");
        equip(uid, b);
        return shop(uid);
    }

    private void equip(long uid, Bezak b) {
        String col = b.tur == Bezak.Tur.BACK ? "card_back" : "table_theme";
        jdbc.update("UPDATE users SET " + col + " = ? WHERE id = ?", b.name(), uid);
    }
}
