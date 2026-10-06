-- V1003：修正 ck_server_credential_secret_prefix 的判定
--
-- ⚠️⚠️ 这是一个**修正已交付缺陷**的迁移，不是新增功能。
--
-- ## 原缺陷
--
-- V1000 里写的是：
--
--     CONSTRAINT ck_server_credential_secret_prefix
--         CHECK (encrypted_secret LIKE 'v%:'),
--
-- 而 PostgreSQL 的 LIKE 中 `%` 匹配**任意长度**的字符序列，且模式必须**整串匹配**。
-- 因此 `'v%:'` 的语义是「以 v 开头，**且以 : 结尾**」—— 不是「以 v<数字>: 开头」。
--
-- 实测（本机 PG 18）：
--
--     SELECT 'v1:AAAA' LIKE 'v%:'   -- f     ← 真实密文永远不满足
--     SELECT 'v1:AAAA' LIKE 'v%:%'  -- t     ← 这才是原意
--     SELECT 'v1:AAAA' ~ '^v[0-9]+:'-- t
--
-- 而真实密文的形态是 `v1:<base64>`（`SecretFormat.encode`：keyVersion + ':' + base64），
-- **末尾是 base64 字符，不可能是冒号**。
--
-- ## 后果
--
-- **任何凭据都插不进去** —— 创建凭据、轮换凭据、以及所有依赖凭据的功能
-- 全部在第一次写库时报 `ck_server_credential_secret_prefix` 违反。
-- 也就是说 M10 的凭据功能**从交付起就是坏的**。
--
-- ## 为什么之前没被发现
--
-- 它是「约束写错」而不是「约束缺失」，因此：
--   * 编译、启动、迁移全部成功（约束语法合法）；
--   * 代码审查很难看出来（`LIKE 'v%:'` 读起来确实像「v 开头」）；
--   * **只有真正插一条凭据才会暴露** —— 而当时没有任何凭据的集成测试。
--
-- 修复方式是补上凭据的集成测试（`ServerPersistenceIntegrationTest`），
-- 它是本缺陷暴露出来的直接原因。
--
-- ## 为什么用新迁移而不是改 V1000
--
-- ⚠️ **修改已应用的迁移会破坏 Flyway 校验和**，导致应用启动直接失败
-- （M07 的 V701 与 M09 都踩过同一个坑）。迁移目录下**只有「新增」这一个动作**。
--
-- ## 为什么用正则而不是补一个 `%`
--
-- `LIKE 'v%:%'` 也能用，但它仍然允许 `vfoo:bar`（版本号不是数字）。
-- `~ '^v[0-9]+:'` 与 Java 侧 `SecretFormat.requireKeyVersion` 的判定**逐字同源**
-- （`v` + 一位以上数字），因此库层与应用层对「什么才算合法密文」只有一个答案。
--
-- 约束名**保持不变** —— 改名会让「谁在引用这个约束」的答案散掉，
-- 而这里修的是判定，不是它的身份。

ALTER TABLE infra.server_credential
    DROP CONSTRAINT ck_server_credential_secret_prefix;

ALTER TABLE infra.server_credential
    ADD CONSTRAINT ck_server_credential_secret_prefix
        CHECK (encrypted_secret ~ '^v[0-9]+:');

COMMENT ON CONSTRAINT ck_server_credential_secret_prefix ON infra.server_credential IS
    '密文必须以 v<数字>: 开头（与 Java 的 SecretFormat.requireKeyVersion 同源）。'
    '它拦住「忘了加密、把明文存进去了」——明文（SSH 私钥以 -----BEGIN 开头，'
    '密码是任意串）不会是这个形式。⚠️ V1003 修正：原判定 LIKE ''v%:'' '
    '实际要求「以冒号结尾」，导致任何密文都插不进去。';
