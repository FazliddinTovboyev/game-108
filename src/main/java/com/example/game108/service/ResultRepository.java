package com.example.game108.service;

import com.example.game108.model.GameState;
import com.example.game108.model.Player;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.util.Comparator;
import java.util.List;

/** Tugagan o'yin natijalarini saqlaydi (reyting va statistika keyingi bosqichda shundan quriladi). */
@Repository
@RequiredArgsConstructor
public class ResultRepository {

    private final JdbcTemplate jdbc;

    public void save(GameState state) {
        GeneratedKeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO game_results (table_code, rounds, players_count) VALUES (?, ?, ?)",
                    new String[]{"id"});
            ps.setString(1, state.getGameId());
            ps.setInt(2, state.getRoundNumber());
            ps.setInt(3, state.getPlayers().size());
            return ps;
        }, kh);
        long resultId = kh.getKey().longValue();

        List<Player> sorted = state.getPlayers().stream()
                .sorted(Comparator.comparingInt(Player::getTotalScore)).toList();
        for (int i = 0; i < sorted.size(); i++) {
            Player p = sorted.get(i);
            Long userId = null;
            if (!p.isBot() && p.getId().startsWith("u")) {
                try { userId = Long.parseLong(p.getId().substring(1)); } catch (NumberFormatException ignored) {}
            }
            jdbc.update("INSERT INTO game_result_players (result_id, user_id, name, is_bot, final_score, place) " +
                            "VALUES (?, ?, ?, ?, ?, ?)",
                    resultId, userId, p.getUsername(), p.isBot(), p.getTotalScore(), i + 1);
        }
    }
}
