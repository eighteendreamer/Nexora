package com.nexora.server.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.domain.ServerErrorCode;
import java.time.Instant;
import java.util.List;

/**
 * 服务器凭据（<strong>本模块唯一有状态机的聚合</strong>）。
 *
 * <p>依据 {@code 02-domain-model.md} §三。
 *
 * <h2>⚠️ 本聚合<u>不持有明文</u>，只持有密文</h2>
 * <p>{@code encryptedSecret} 是 Core 的 {@code SecretCipher} 产出的密文。
 * <strong>聚合本身不做加解密</strong> —— 那是基础设施层的职责
 * （{@code 01-module-design.md} 的分层：领域层不依赖加解密实现）。
 *
 * <p>因此「把凭据传给 SSH 库」这件事<strong>不在领域层发生</strong>：
 * 仓储读出密文 → 基础设施层解密 → 传给传输层。
 * <strong>领域对象永远看不到明文。</strong>
 *
 * <h2>⚠️ 退役的前置条件在<u>领域方法</u>里强制</h2>
 * <p>{@link #retire(List)} 要求调用方传入「仍引用它的服务器名」列表。
 * <strong>列表非空时拒绝</strong>。
 * <p>为什么由调用方传而不是聚合自己查：聚合<strong>不能查库</strong>。
 * 而「查库再判断」这个动作如果写在应用层，就变成一条<strong>可被绕过的约定</strong> ——
 * 所以判定仍在聚合里，只是数据由调用方提供。
 *
 * <p>⚠️ 这与 M09 的 {@code TestCaseStepList} 是<strong>同一取舍</strong>：
 * 规则在聚合里，数据从外面给。
 */
public class ServerCredential {

    /** 标识，{@code null} 表示尚未持久化。 */
    private Long id;

    /** 租户标识。 */
    private final long tenantId;

    /** 名称。 */
    private CredentialName name;

    /** 类型（创建后不可变 —— 换类型等于换一个凭据）。 */
    private final CredentialType type;

    /** 密文（{@code v<ver>:base64(nonce||ct||tag)}）。 */
    private String encryptedSecret;

    /** 主密钥版本（与密文头一致 —— 由同一个返回值写入）。 */
    private String keyVersion;

    /** 公钥指纹（仅 {@code SSH_KEY}）。 */
    private String fingerprint;

    /** 轮换次数。 */
    private int rotationNo;

    /** 状态。 */
    private CredentialStatus status;

    /** 乐观锁版本。 */
    private long version;

    /** 创建时间。 */
    private final Instant createdAt;

    /** 更新时间。 */
    private Instant updatedAt;

    /** 创建人（审计字段）。 */
    private String createdBy;

    /** 更新人（审计字段）。 */
    private String updatedBy;

    /**
     * 新建凭据。
     *
     * @param tenantId        租户标识
     * @param name            名称
     * @param type            类型
     * @param encryptedSecret 密文（**不是明文**）
     * @param keyVersion      主密钥版本
     * @param fingerprint     公钥指纹（{@code PASSWORD} 时必须为 {@code null}）
     * @throws NexoraException 参数不合法
     */
    public ServerCredential(
            long tenantId,
            CredentialName name,
            CredentialType type,
            String encryptedSecret,
            String keyVersion,
            String fingerprint) {
        requireTenant(tenantId);
        this.tenantId = tenantId;
        this.name = requireName(name);
        this.type = requireType(type);
        this.encryptedSecret = requireSecret(encryptedSecret);
        this.keyVersion = requireKeyVersion(keyVersion);
        this.fingerprint = normalizeFingerprint(type, fingerprint);
        this.rotationNo = 0;
        this.status = CredentialStatus.ACTIVE;
        this.version = 0L;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    /**
     * 从持久化状态重建（<strong>仓储专用</strong>）。
     *
     * <p>⚠️ 本构造器<strong>不做业务校验</strong>（只做非空断言）：
     * 库里的数据已经被库层约束校验过，重建时再校验一遍会让
     * 「约束放宽了但代码没同步」表现为<strong>读不出来</strong> ——
     * 而那时正确的行为是<strong>把数据读出来并让用户看到它</strong>。
     *
     * @param id              标识
     * @param tenantId        租户标识
     * @param name            名称
     * @param type            类型
     * @param encryptedSecret 密文
     * @param keyVersion      主密钥版本
     * @param fingerprint     指纹
     * @param rotationNo      轮换次数
     * @param status          状态
     * @param version         乐观锁版本
     * @param createdAt       创建时间
     * @param updatedAt       更新时间
     * @param createdBy       创建人
     * @param updatedBy       更新人
     * @return 聚合
     */
    public static ServerCredential restore(
            Long id,
            long tenantId,
            String name,
            String type,
            String encryptedSecret,
            String keyVersion,
            String fingerprint,
            int rotationNo,
            String status,
            long version,
            Instant createdAt,
            Instant updatedAt,
            String createdBy,
            String updatedBy) {
        ServerCredential credential = new ServerCredential(
                tenantId, new CredentialName(name), CredentialType.fromCode(type),
                encryptedSecret, keyVersion, fingerprint);
        credential.id = id;
        credential.rotationNo = rotationNo;
        credential.status = CredentialStatus.fromCode(status);
        credential.version = version;
        credential.updatedAt = updatedAt;
        credential.createdBy = createdBy;
        credential.updatedBy = updatedBy;
        return credential;
    }

    /**
     * 轮换凭据内容。
     *
     * <p>⚠️ <strong>轮换后引用它的服务器会被打回 {@code UNKNOWN}</strong>
     * （{@code 02-domain-model.md} §3.4）—— 但那发生在<strong>应用层</strong>
     * （本聚合不知道谁引用它）。本方法只负责改自己。
     *
     * <p>为什么是 {@code UNKNOWN} 而不是 {@code OFFLINE}：
     * {@code OFFLINE} 是<strong>观测结论</strong>（「我连了，连不上」）；
     * 轮换后我们<strong>还没连过</strong>，因此正确的状态是<strong>未知</strong>。
     * 显示 {@code OFFLINE} 会让用户以为「服务器挂了」。
     *
     * @param encryptedSecret 新的密文
     * @param keyVersion      新的主密钥版本
     * @param fingerprint     新的指纹（{@code PASSWORD} 时传 {@code null}）
     * @throws NexoraException 已退役 / 参数不合法
     */
    public void rotate(String encryptedSecret, String keyVersion, String fingerprint) {
        requireActive();
        this.encryptedSecret = requireSecret(encryptedSecret);
        this.keyVersion = requireKeyVersion(keyVersion);
        this.fingerprint = normalizeFingerprint(type, fingerprint);
        this.rotationNo = this.rotationNo + 1;
        this.updatedAt = Instant.now();
    }

    /**
     * 退役。
     *
     * <p>⚠️ <strong>不可逆</strong>：没有反向方法（{@code 02-domain-model.md} §3.3）。
     *
     * @param referencingServerNames 仍引用本凭据的服务器名（**空表示无引用**）
     * @throws NexoraException 已退役 / 仍有引用
     */
    public void retire(List<String> referencingServerNames) {
        requireActive();
        if (referencingServerNames != null && !referencingServerNames.isEmpty()) {
            // ⚠️ 错误信息**列出服务器名**而不是数量 ——
            //    让用户知道要先去哪几台改（02-domain-model.md §3.3）
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_IN_USE,
                    "凭据仍被以下服务器引用，无法退役：" + String.join("、", referencingServerNames));
        }
        this.status = CredentialStatus.RETIRED;
        this.updatedAt = Instant.now();
    }

    /**
     * 改名。
     *
     * @param newName 新名称
     * @throws NexoraException 已退役 / 名称不合法
     */
    public void rename(CredentialName newName) {
        requireActive();
        this.name = requireName(newName);
        this.updatedAt = Instant.now();
    }

    /**
     * 是否可用于连接。
     *
     * @return {@code true} 表示 {@code ACTIVE}
     */
    public boolean isUsable() {
        return status.isUsable();
    }

    /**
     * 校验「可用于连接」。
     *
     * <p>⚠️ 用退役凭据去连是<strong>必然失败</strong>的（密钥可能已泄漏），
     * 因此写路径应当<strong>提前拒绝</strong>，而不是等 SSH 认证失败 ——
     * 后者的报错是「认证失败」，看起来像「密码错了」。
     *
     * @throws NexoraException 已退役
     */
    public void requireUsable() {
        if (!isUsable()) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_RETIRED, "凭据已退役，不能再用于连接");
        }
    }

    /**
     * 校验租户标识。
     *
     * @param tenantId 租户标识
     */
    private static void requireTenant(long tenantId) {
        if (tenantId <= 0L) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID, "租户标识必须为正数");
        }
    }

    /**
     * 校验名称非空。
     *
     * @param name 名称
     * @return 名称
     */
    private static CredentialName requireName(CredentialName name) {
        if (name == null) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID, "凭据名称不能为空");
        }
        return name;
    }

    /**
     * 校验类型非空。
     *
     * @param type 类型
     * @return 类型
     */
    private static CredentialType requireType(CredentialType type) {
        if (type == null) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID, "凭据类型不能为空");
        }
        return type;
    }

    /**
     * 校验密文非空。
     *
     * @param encryptedSecret 密文
     * @return 密文
     */
    private static String requireSecret(String encryptedSecret) {
        if (encryptedSecret == null || encryptedSecret.isBlank()) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID, "凭据内容不能为空");
        }
        // ⚠️ 应用层防线之一：密文必须以 v<数字>: 开头
        //    （库层有 ck_server_credential_secret_prefix，这是它之外的早期发现）
        if (!encryptedSecret.matches("^v\\d+:.*$")) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID,
                    "凭据内容不是合法的密文格式（应为 v<版本>:base64(...)）");
        }
        return encryptedSecret;
    }

    /**
     * 校验主密钥版本。
     *
     * @param keyVersion 版本
     * @return 版本
     */
    private static String requireKeyVersion(String keyVersion) {
        if (keyVersion == null || keyVersion.isBlank()) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID, "主密钥版本不能为空");
        }
        return keyVersion;
    }

    /**
     * 归一化指纹（{@code SSH_KEY} 必须有，{@code PASSWORD} 必须没有）。
     *
     * <p>与库层 {@code ck_server_credential_fingerprint_by_type} 同源。
     *
     * @param type        类型
     * @param fingerprint 指纹
     * @return 归一化后的指纹
     */
    private static String normalizeFingerprint(CredentialType type, String fingerprint) {
        boolean blank = fingerprint == null || fingerprint.isBlank();
        if (type.requiresFingerprint() && blank) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID, "SSH 密钥必须提供公钥指纹");
        }
        if (!type.requiresFingerprint() && !blank) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID, "密码凭据不应带公钥指纹");
        }
        return blank ? null : fingerprint.trim();
    }

    /**
     * 校验当前是 {@code ACTIVE}。
     */
    private void requireActive() {
        if (status.isTerminal()) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_RETIRED, "凭据已退役，不能再修改");
        }
    }

    /**
     * 取标识。
     *
     * @return 标识
     */
    public Long id() {
        return id;
    }

    /**
     * 取租户标识。
     *
     * @return 租户标识
     */
    public long tenantId() {
        return tenantId;
    }

    /**
     * 取名称。
     *
     * @return 名称
     */
    public CredentialName name() {
        return name;
    }

    /**
     * 取类型。
     *
     * @return 类型
     */
    public CredentialType type() {
        return type;
    }

    /**
     * 取密文。
     *
     * <p>⚠️ <strong>调用方必须清楚这是密文</strong>：它只应交给
     * {@code SecretCipher.decrypt}，<strong>绝不应进日志、响应或审计</strong>。
     *
     * @return 密文
     */
    public String encryptedSecret() {
        return encryptedSecret;
    }

    /**
     * 取主密钥版本。
     *
     * @return 版本
     */
    public String keyVersion() {
        return keyVersion;
    }

    /**
     * 取指纹。
     *
     * @return 指纹，可能为 {@code null}
     */
    public String fingerprint() {
        return fingerprint;
    }

    /**
     * 取轮换次数。
     *
     * @return 轮换次数
     */
    public int rotationNo() {
        return rotationNo;
    }

    /**
     * 取状态。
     *
     * @return 状态
     */
    public CredentialStatus status() {
        return status;
    }

    /**
     * 取乐观锁版本。
     *
     * @return 版本
     */
    public long version() {
        return version;
    }

    /**
     * 取创建时间。
     *
     * @return 创建时间
     */
    public Instant createdAt() {
        return createdAt;
    }

    /**
     * 取更新时间。
     *
     * @return 更新时间
     */
    public Instant updatedAt() {
        return updatedAt;
    }

    /**
     * 取创建人。
     *
     * @return 创建人
     */
    public String createdBy() {
        return createdBy;
    }

    /**
     * 取更新人。
     *
     * @return 更新人
     */
    public String updatedBy() {
        return updatedBy;
    }


    @Override
    public String toString() {
        // ⚠️ 刻意不包含 encryptedSecret / fingerprint：
        //    toString 会出现在日志与调试输出里，而 §57 禁止凭据进日志
        return "ServerCredential{id=" + id + ", name=" + name + ", type=" + type
                + ", status=" + status + ", rotationNo=" + rotationNo + "}";
    }
}
