-- 2-bosqich: profil, statistika, yutuqlar, kunlik sovg'a, do'stlar.
-- Tangalar FAQAT virtual: sotib olinmaydi, pulga almashtirilmaydi.
ALTER TABLE users ADD COLUMN coins BIGINT NOT NULL DEFAULT 500;
ALTER TABLE users ADD COLUMN gift_date DATE;
ALTER TABLE users ADD COLUMN gift_streak INT NOT NULL DEFAULT 0;

CREATE TABLE user_stats (
    user_id                BIGINT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    games                  INT NOT NULL DEFAULT 0,
    wins                   INT NOT NULL DEFAULT 0,
    online_games           INT NOT NULL DEFAULT 0,   -- kamida 2 ta odam o'ynagan o'yinlar
    rounds_won             INT NOT NULL DEFAULT 0,
    queen_finishes         INT NOT NULL DEFAULT 0,   -- raundni dama bilan tugatgan (−20)
    spades_queen_finishes  INT NOT NULL DEFAULT 0,   -- Q♠ bilan tugatgan (−40)
    resets_107             INT NOT NULL DEFAULT 0,
    spades_kings           INT NOT NULL DEFAULT 0,   -- K♠ (+4) yurgan
    clean_wins             INT NOT NULL DEFAULT 0,   -- 0 yoki undan kam ball bilan yutgan
    win_streak             INT NOT NULL DEFAULT 0,
    best_streak            INT NOT NULL DEFAULT 0
);

CREATE TABLE user_achievements (
    user_id      BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    code         VARCHAR(32) NOT NULL,
    unlocked_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, code)
);

-- Do'stlik ikki tomonlama yoziladi (A→B va B→A)
CREATE TABLE friends (
    user_id     BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    friend_id   BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, friend_id)
);
CREATE INDEX idx_friends_friend ON friends(friend_id);
CREATE INDEX idx_grp_result ON game_result_players(result_id);
CREATE INDEX idx_gr_finished ON game_results(finished_at);
