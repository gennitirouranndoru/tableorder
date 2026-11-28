-- ロック回数を追加する（US-10 の受け入れ条件 7、技術設計書 8.1）。
-- ロックするたびにロック時間を 2 倍にするため、最後にログインに成功してから何回ロックしたかを保持する。
ALTER TABLE admin_account
    ADD COLUMN lock_count INT NOT NULL DEFAULT 0 COMMENT '最後にログインに成功してからロックした回数' AFTER locked_until,
    ADD CONSTRAINT ck_admin_account_lock_count CHECK (lock_count >= 0);
