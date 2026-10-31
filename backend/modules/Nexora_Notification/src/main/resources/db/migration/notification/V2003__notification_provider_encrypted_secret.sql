-- O-49（2026-10-31）：Provider 凭据真正落地。
--
-- 背景（实测）：`credential_ref` 被定义为「密钥管理里的键名」，而平台**没有**这个存储
-- （Core 只有 `SecretCipher` 加解密器，不是密钥库）。两个条件互相锁死：
--   · `SmtpChannelTransport` 见到 credentialRef 就 fail-closed（拒绝裸连）；
--   · `findUsableByChannel` 又要求 `credential_ref IS NOT NULL` 才算可用。
-- ⇒ 真实渠道的投递**从交付起就发不出去**，而界面上一切正常。
--
-- 改法：复用 M10（`server_credential.encrypted_secret`）与 M14/M17 的**同一约定** ——
-- 凭据**加密后存在实体自己的列里**，密钥在环境变量，密文在库，两者分离（实施文档 §57）。
--
-- ⚠️ 本表仍然**没有明文凭据**：`config`（jsonb）里出现 password/secret/apiKey/token
-- 键仍被 `ck_notification_provider_config_no_secret` 拒绝；本列存的是
-- `SecretCipher` 产出的密文（自包含串 `v1:base64(nonce||ct||tag)`）。
--
-- ⚠️ `credential_ref` 保留但**废弃**：不删列是因为删列会让「已配置过键名的老行」
-- 无从追溯；它不再参与「可用」判定，也不再由接口写入（见 COMMENT）。
ALTER TABLE platform.notification_provider
    ADD COLUMN encrypted_secret text;

-- ⚠️ 形状约束：密文必须带密钥版本前缀（`v1:` …）。
--    没有它的话，「有人把明文口令塞进这一列」在库层**完全看不出来** ——
--    而那正是本模块最不能犯的错（明文密钥落库）。
--    ⚠️ 用 `~` 而不是 `LIKE`：PG 的 LIKE 是**整串匹配**，`LIKE 'v%:'` 的真实语义是
--    「以 v 开头**且以冒号结尾**」——真实密文 `v1:<base64>` 永远不满足，
--    约束会静默变成「只允许空值」（M10 的 V1003 就是这么坏掉的）。
ALTER TABLE platform.notification_provider
    ADD CONSTRAINT ck_notification_provider_secret_shape
        CHECK (encrypted_secret IS NULL OR encrypted_secret ~ '^v[0-9]+:');

COMMENT ON COLUMN platform.notification_provider.encrypted_secret IS
    '凭据密文（SecretCipher 产出，形如 v1:base64）。⚠️ 明文永不落库（O-49）';

COMMENT ON COLUMN platform.notification_provider.credential_ref IS
    '⚠️ 已废弃（O-49，2026-10-31）：原设计为「密钥管理里的键名」，而平台没有该存储。'
    '不再参与可用性判定、不再由接口写入；仅为追溯保留。凭据请用 encrypted_secret';

COMMENT ON TABLE platform.notification_provider IS
    '投递 Provider 配置。⚠️ 不得存明文凭据 —— 密文单独一列（encrypted_secret，O-49）';
