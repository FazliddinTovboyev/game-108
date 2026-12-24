-- 5-bosqich: ELO reyting bali. Nol yig'indili — yutgan ballni raqibidan oladi, mag'lub beradi.
-- Hamma 1000 dan boshlaydi, pastki chegara 100. Mashq (bot) va 1 odamli o'yinlar ta'sir qilmaydi.
ALTER TABLE user_stats ADD COLUMN rating INT NOT NULL DEFAULT 1000;
CREATE INDEX idx_stats_rating ON user_stats(rating);
