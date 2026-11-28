-- 管理者の初期パスワードを登録する（技術設計書 7.6）。
-- 初期パスワードは README に記載する。ここには BCrypt のハッシュ値（コスト 10）だけを置く。
-- 本番運用時は初回ログイン後に必ず変更する。
INSERT INTO admin_account (id, password_hash, failed_login_count, locked_until)
VALUES (1, '$2a$10$U84f8WLtBSFY.JbsDpdGL.ZM251DvAQKwD5VBChdHlqpt/iX9MUj6', 0, NULL);
