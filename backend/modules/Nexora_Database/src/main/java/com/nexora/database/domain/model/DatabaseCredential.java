package com.nexora.database.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.database.domain.DatabaseErrorCode;
import java.time.Instant;
import java.util.regex.Pattern;

/**
 * 数据库凭据（独立聚合，与连接 **1:1**，{@code 02} §四）。
 *
 * <p>回答「**以谁的身份**」：{@code username} 明文列（它不是秘密——界面与审计都要显示
 * 「用哪个账号连的」）+ {@code encryptedSecret} 密文列（Core {@code SecretCipher} 产出）。
 *
 * <h2>⚠️⚠️ 类型上不存在「明文密码」字段（形状即防线）</h2>
 * <p>构造器**只接受密文**（并与库层 CHECK 逐字对账：{@code v<数字>:} 前缀 + 非空）——
 * 「忘了加密、把明文存进去」这类事故在**编译期/构造期**就断了，而不是等 dump 数据库时才发现
 * （与 M10 {@code server_credential} 同款判据，V1003 的 {@code LIKE 'v%:'} 事故是它的反面教材）。
 *
 * <p>⚠️ 明文只允许在两处短暂存在（{@code 01} D107）：请求入参（瞬时加密后即丢）
 * 与执行连接那一瞬的解密——本类不接触明文。
 */
public class DatabaseCredential {

    /**
     * 密文前缀（与库层 {@code ck_database_credential_secret_prefix} **逐字同款**）。
     *
     * <p>⚠️ 用 {@code matches}（等价于库层的 {@code ~ '^v[0-9]+:'}）——**不是** {@code LIKE}：
     * PG 的 {@code LIKE 'v%:'} 是整串匹配且要求以 {@code :} 结尾，真实密文（{@code v1:<base64>}）
     * 永远不满足（V1003 实测：M10 凭据功能曾因此「从交付起就是坏的」）。
     */
    private static final Pattern SECRET_PREFIX = Pattern.compile("^v[0-9]+:");

    private Long id;

    private final long tenantId;

    /** ⚠️ 1:1 绑定，**不可改**（换连接 = 新建凭据——{@code 02} §4.2 不变式 3）。 */
    private final long connectionId;

    private CredentialUsername username;

    /** 密文（单一自包含串 {@code v<keyVersion>:base64(nonce‖ciphertext‖tag)}）。 */
    private String encryptedSecret;

    /** 主密钥版本（由 {@code SecretCipher.encrypt()} 的返回值写入——唯一写入点）。 */
    private String keyVersion;

    /** 轮换计数（每次替换 +1——可追溯「换过几把」）。 */
    private int rotationNo;

    private long version;

    private final Instant createdAt;

    private final String createdBy;

    private Instant updatedAt;

    private String updatedBy;

    private Instant deletedAt;

    /**
     * 新建凭据。
     *
     * @param tenantId        租户
     * @param connectionId    连接标识（1:1）
     * @param username        账号名
     * @param encryptedSecret **密文**（构造函数会校验前缀——明文进不来）
     * @param keyVersion      主密钥版本
     * @param operator        操作者
     * @param now             时间
     */
    public DatabaseCredential(
            long tenantId,
            long connectionId,
            CredentialUsername username,
            String encryptedSecret,
            String keyVersion,
            String operator,
            Instant now) {
        this.id = null;
        this.tenantId = TenantContext.requireBusinessId(tenantId);
        this.connectionId = requireConnectionId(connectionId);
        this.username = requireUsername(username);
        this.encryptedSecret = requireSecret(encryptedSecret);
        this.keyVersion = requireKeyVersion(keyVersion);
        this.rotationNo = 0;
        this.version = 0;
        this.createdAt = now;
        this.createdBy = operator;
        this.updatedAt = now;
        this.updatedBy = operator;
        this.deletedAt = null;
    }

    /**
     * 从持久层恢复（**全状态**工厂——仓储专用）。
     *
     * @param id              主键
     * @param tenantId        租户
     * @param connectionId    连接标识
     * @param username        账号名
     * @param encryptedSecret 密文
     * @param keyVersion      主密钥版本
     * @param rotationNo      轮换计数
     * @param version         版本
     * @param createdAt       创建时间
     * @param createdBy       创建人
     * @param updatedAt       更新时间
     * @param updatedBy       更新人
     * @param deletedAt       软删时间（可空）
     * @return 聚合
     */
    public static DatabaseCredential restore(
            Long id,
            long tenantId,
            long connectionId,
            CredentialUsername username,
            String encryptedSecret,
            String keyVersion,
            int rotationNo,
            long version,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy,
            Instant deletedAt) {
        DatabaseCredential credential = new DatabaseCredential(
                tenantId, connectionId, username, encryptedSecret, keyVersion, createdBy, createdAt);
        credential.id = id;
        credential.rotationNo = rotationNo;
        credential.version = version;
        credential.updatedAt = updatedAt;
        credential.updatedBy = updatedBy;
        credential.deletedAt = deletedAt;
        return credential;
    }

    /**
     * 替换凭据（账号 / 密码**成对**替换——半对更新在服务层就拒，{@code 04} §3.3）。
     *
     * <p>轮换计数 +1（「换过几把」要可追溯）；软删后拒（404 语义）。
     *
     * @param newUsername        新账号
     * @param newEncryptedSecret 新密文
     * @param newKeyVersion      新主密钥版本
     * @param operator           操作者
     * @param now                时间
     */
    public void replace(
            CredentialUsername newUsername,
            String newEncryptedSecret,
            String newKeyVersion,
            String operator,
            Instant now) {
        requireNotDeleted();
        this.username = requireUsername(newUsername);
        this.encryptedSecret = requireSecret(newEncryptedSecret);
        this.keyVersion = requireKeyVersion(newKeyVersion);
        this.rotationNo = rotationNo + 1;
        this.updatedAt = now;
        this.updatedBy = operator;
    }

    /**
     * 软删（**幂等**；由连接的软删**连带触发**——{@code 02} §4.3 不提供独立删除端点）。
     *
     * @param at 删除时间
     */
    public void softDelete(Instant at) {
        if (deletedAt != null) {
            return;
        }
        this.deletedAt = at == null ? Instant.now() : at;
        this.updatedAt = this.deletedAt;
    }

    /** 是否已软删。 */
    public boolean isDeleted() {
        return deletedAt != null;
    }

    private void requireNotDeleted() {
        if (isDeleted()) {
            throw new NexoraException(DatabaseErrorCode.DATABASE_CONNECTION_NOT_FOUND, "数据库连接不存在");
        }
    }

    private static long requireConnectionId(long connectionId) {
        if (connectionId <= 0) {
            throw new NexoraException(DatabaseErrorCode.DATABASE_CREDENTIAL_INVALID, "凭据必须绑定连接");
        }
        return connectionId;
    }

    private static CredentialUsername requireUsername(CredentialUsername username) {
        if (username == null) {
            throw new NexoraException(DatabaseErrorCode.DATABASE_CREDENTIAL_INVALID, "数据库账号不能为空");
        }
        return username;
    }

    /** ⚠️ 本类最重要的一条校验：密文必须带 {@code v<数字>:} 前缀（明文进不来）。 */
    private static String requireSecret(String encryptedSecret) {
        if (encryptedSecret == null || encryptedSecret.isBlank()) {
            throw new NexoraException(DatabaseErrorCode.DATABASE_CREDENTIAL_INVALID, "凭据密码不能为空");
        }
        String trimmed = encryptedSecret.trim();
        if (!SECRET_PREFIX.matcher(trimmed).find()) {
            throw new NexoraException(
                    DatabaseErrorCode.DATABASE_CREDENTIAL_INVALID, "凭据必须以密文形态存储（v<版本>: 前缀）");
        }
        return trimmed;
    }

    private static String requireKeyVersion(String keyVersion) {
        if (keyVersion == null || keyVersion.isBlank()) {
            throw new NexoraException(DatabaseErrorCode.DATABASE_CREDENTIAL_INVALID, "主密钥版本不能为空");
        }
        return keyVersion.trim();
    }

    /** @return 主键（未持久化为 null） */
    public Long id() {
        return id;
    }

    /** @return 租户 */
    public long tenantId() {
        return tenantId;
    }

    /** @return 连接标识（1:1） */
    public long connectionId() {
        return connectionId;
    }

    /** @return 账号名（明文——它不是秘密） */
    public CredentialUsername username() {
        return username;
    }

    /** @return 密文（**绝不出现在响应里**——序列化层没有这个字段） */
    public String encryptedSecret() {
        return encryptedSecret;
    }

    /** @return 主密钥版本 */
    public String keyVersion() {
        return keyVersion;
    }

    /** @return 轮换计数 */
    public int rotationNo() {
        return rotationNo;
    }

    /** @return 版本（乐观锁；递增在仓储一处） */
    public long version() {
        return version;
    }

    /** @return 创建时间 */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return 创建人 */
    public String createdBy() {
        return createdBy;
    }

    /** @return 更新时间 */
    public Instant updatedAt() {
        return updatedAt;
    }

    /** @return 更新人 */
    public String updatedBy() {
        return updatedBy;
    }

    /** @return 软删时间（可空） */
    public Instant deletedAt() {
        return deletedAt;
    }
}
