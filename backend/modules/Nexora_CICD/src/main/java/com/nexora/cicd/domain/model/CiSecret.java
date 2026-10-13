package com.nexora.cicd.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;

/**
 * 秘密（配置记录 —— {@code 02-domain-model.md} §五；§57 的 {@code pipeline_secret}）。
 *
 * <h2>⚠️⚠️ write-only 的完整闭环（本类型是其中的一环）</h2>
 * <ul>
 *   <li>API 只回 {@code key} + {@code updatedAt}（**没有任何值字段**——形状即防线，D113）；</li>
 *   <li>库里只有**密文**（{@code encryptedValue}——Core {@code SecretCipher}；
 *       库层 {@code ck_ci_secret_prefix} 用正则防「顺手存明文」）；</li>
 *   <li>本类**没有**返回明文的任何方法（明文只在加密前的一瞬——{@link SecretValue}）；</li>
 *   <li>日志脱敏（D105）+ 审计不写值（§57）在写侧与审计侧各自兜底。</li>
 * </ul>
 *
 * <p>轮换 = **行内替换**（{@code rotation_no + 1}——库表格注释逐字）；作用域语义与
 * {@link CiVariable} 相同（{@code null} = 租户级）。
 */
public class CiSecret {

    private Long id;

    private final long tenantId;

    /** 作用域（{@code null} = 租户级；创建后不可改）。 */
    private final Long pipelineId;

    private final SecretKey key;

    /** **密文**（唯一的值形态；{@code ^{@code v<n>:}...} 前缀——库层 CHECK）。 */
    private String encryptedValue;

    /** 加密密钥版本（{@link com.nexora.core.security.secret.SecretCipher} 的版本化密文）。 */
    private String keyVersion;

    /** 轮换号（写入新值 +1——从 0 起）。 */
    private int rotationNo;

    private long version;

    private final Instant createdAt;

    private final String createdBy;

    private Instant updatedAt;

    private String updatedBy;

    /**
     * 新建秘密（值必须是**已加密**的密文——加密在应用层，本类不碰明文）。
     *
     * @param tenantId       租户
     * @param pipelineId     作用域（{@code null} = 租户级）
     * @param key            键名
     * @param encryptedValue 密文
     * @param keyVersion     密钥版本
     * @param operator       操作者
     * @param now            时间
     */
    public CiSecret(
            long tenantId, Long pipelineId, SecretKey key, String encryptedValue, String keyVersion,
            String operator, Instant now) {
        this.id = null;
        this.tenantId = tenantId;
        this.pipelineId = requireScope(pipelineId);
        this.key = require(key, "秘密键名");
        this.encryptedValue = require(encryptedValue, "秘密密文");
        this.keyVersion = require(keyVersion, "密钥版本");
        this.rotationNo = 0;
        this.version = 0;
        this.createdAt = now;
        this.createdBy = operator;
        this.updatedAt = now;
        this.updatedBy = operator;
    }

    /**
     * 从持久层恢复（仓储专用）。
     *
     * @param id             主键
     * @param tenantId       租户
     * @param pipelineId     作用域（可空）
     * @param key            键名
     * @param encryptedValue 密文
     * @param keyVersion     密钥版本
     * @param rotationNo     轮换号
     * @param version        版本
     * @param createdAt      创建时间
     * @param createdBy      创建人
     * @param updatedAt      更新时间
     * @param updatedBy      更新人
     * @return 秘密
     */
    public static CiSecret restore(
            Long id, long tenantId, Long pipelineId, SecretKey key, String encryptedValue,
            String keyVersion, int rotationNo, long version, Instant createdAt, String createdBy,
            Instant updatedAt, String updatedBy) {
        CiSecret secret = new CiSecret(
                tenantId, pipelineId, key, encryptedValue, keyVersion, createdBy, createdAt);
        secret.id = id;
        secret.rotationNo = rotationNo;
        secret.version = version;
        secret.updatedAt = updatedAt;
        secret.updatedBy = updatedBy;
        return secret;
    }

    /**
     * 轮换（写入新值——{@code rotation_no + 1} 的**行内替换**）。
     *
     * @param newEncryptedValue 新密文（应用层已加密）
     * @param newKeyVersion     新密钥版本
     * @param operator          操作者
     * @param now               时间
     */
    public void rotate(String newEncryptedValue, String newKeyVersion, String operator, Instant now) {
        this.encryptedValue = require(newEncryptedValue, "秘密密文");
        this.keyVersion = require(newKeyVersion, "密钥版本");
        this.rotationNo++;
        this.updatedAt = now;
        this.updatedBy = operator;
    }

    public Long id() {
        return id;
    }

    public long tenantId() {
        return tenantId;
    }

    public Long pipelineId() {
        return pipelineId;
    }

    public SecretKey key() {
        return key;
    }

    public String encryptedValue() {
        return encryptedValue;
    }

    public String keyVersion() {
        return keyVersion;
    }

    public int rotationNo() {
        return rotationNo;
    }

    public long version() {
        return version;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public String createdBy() {
        return createdBy;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public String updatedBy() {
        return updatedBy;
    }

    private static Long requireScope(Long pipelineId) {
        if (pipelineId != null && pipelineId <= 0) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "作用域流水线标识非法");
        }
        return pipelineId;
    }

    private static <T> T require(T value, String field) {
        if (value == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, field + "不能为空");
        }
        return value;
    }
}
