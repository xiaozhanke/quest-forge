-- 移除 user_ai_credential 冗余的 provider 列，系统收敛为仅支持 DeepSeek
DELETE FROM user_ai_credential a
USING user_ai_credential b
WHERE a.username = b.username
  AND a.id < b.id;

ALTER TABLE user_ai_credential
    DROP CONSTRAINT IF EXISTS uk_ai_cred_user_provider;

ALTER TABLE user_ai_credential
    DROP COLUMN IF EXISTS provider;

ALTER TABLE user_ai_credential
    ADD CONSTRAINT uk_ai_cred_username UNIQUE (username);
