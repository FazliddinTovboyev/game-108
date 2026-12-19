-- 3-bosqich: bezaklar (karta orqasi, stol). Faqat virtual tangaga olinadi — real pulga aloqasi yo'q.
CREATE TABLE user_items (
    user_id    BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    code       VARCHAR(40) NOT NULL,
    bought_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, code)
);
ALTER TABLE users ADD COLUMN card_back VARCHAR(40);
ALTER TABLE users ADD COLUMN table_theme VARCHAR(40);
