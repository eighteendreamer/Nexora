package com.nexora.cicd.domain.model;

import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;

/**
 * Git 仓库（聚合根，{@code 02-domain-model.md} §二 —— 外部 Git 的引用 + webhook token）。
 *
 * <h2>⚠️ 不可变字段（创建后固定）</h2>
 * <ul>
 *   <li>{@code providerKind}：换 provider = 新建（{@code 02} §2.3 的行为表没有改它）；</li>
 *   <li>{@code repoUrl}：{@code 04} 端点 3 逐字「改名/分支/启停」——**无 URL**；</li>
 *   <li>{@code checkoutSecretKey}：v1 **只在创建时设置**（行为表同样没有改它——
 *       ⚠️ 改引用键 = 删建，已登记为可增强项；`07` §7.3 已按此回写）。</li>
 * </ul>
 *
 * <h2>⚠️ token 的形态</h2>
 * <p>聚合只持有 **哈希**（{@code webhookTokenHash}）——明文在
 * {@link WebhookToken#generate()} → 回显一次 → 丢弃的路径上（签发三段式）。
 * {@link #rotateWebhookToken(WebhookToken, String, Instant)} 换哈希 = 旧 token **立即失效**。
 *
 * <h2>⚠️ 版本递增不在这里</h2>
 * <p>与 M17 同口径：乐观锁的 version 递增**只在仓储一处**（新版本 = 期望版本 + 1）——
 * 聚合只保证「行为改了就要 touch」。
 */
public class GitRepository {

    private Long id;

    private final long tenantId;

    private RepositoryName name;

    private final GitProviderKind providerKind;

    private final RepoUrl repoUrl;

    private BranchName defaultBranch;

    /** ⚠️ 只存哈希（SHA-256 hex——{@link WebhookToken#sha256Hex(String)} 是唯一实现）。 */
    private String webhookTokenHash;

    /** checkout 凭据的**键名**引用（不是密文——脚本侧 {@code $NX_SECRET_<KEY>}；创建后不可改）。 */
    private final String checkoutSecretKey;

    private boolean enabled;

    private long version;

    private final Instant createdAt;

    private final String createdBy;

    private Instant updatedAt;

    private String updatedBy;

    /** 软删时间（{@code null} = 未删除；部分唯一索引依赖它释放名字与 token 路由）。 */
    private Instant deletedAt;

    /**
     * 新建仓库（{@code enabled}、version 0、未删除；**同时签发 webhook token**）。
     *
     * @param tenantId         租户
     * @param name             名称
     * @param providerKind     提供商（不可变）
     * @param repoUrl          地址（不可变）
     * @param defaultBranch    默认分支
     * @param webhookToken     新签发的 token（明文只用于取哈希——本方法不保存明文）
     * @param checkoutSecretKey checkout 密钥键名（可空；不可变）
     * @param operator         操作者
     * @param now              时间
     */
    public GitRepository(
            long tenantId,
            RepositoryName name,
            GitProviderKind providerKind,
            RepoUrl repoUrl,
            BranchName defaultBranch,
            WebhookToken webhookToken,
            String checkoutSecretKey,
            String operator,
            Instant now) {
        this(tenantId, name, providerKind, repoUrl, defaultBranch,
                require(webhookToken, "webhook token").hash(), checkoutSecretKey, operator, now);
    }

    /** 全状态私有构造（共享状态初始化——创建与恢复都走它；哈希**直传**）。 */
    private GitRepository(
            long tenantId,
            RepositoryName name,
            GitProviderKind providerKind,
            RepoUrl repoUrl,
            BranchName defaultBranch,
            String webhookTokenHash,
            String checkoutSecretKey,
            String operator,
            Instant now) {
        this.id = null;
        this.tenantId = tenantId;
        this.name = require(name, "仓库名称");
        this.providerKind = require(providerKind, "Git 提供商");
        this.repoUrl = require(repoUrl, "仓库地址");
        this.defaultBranch = require(defaultBranch, "默认分支");
        this.webhookTokenHash = require(webhookTokenHash, "webhook token 哈希");
        this.checkoutSecretKey = requireCheckoutSecretKey(checkoutSecretKey);
        this.enabled = true;
        this.version = 0;
        this.createdAt = now;
        this.createdBy = operator;
        this.updatedAt = now;
        this.updatedBy = operator;
        this.deletedAt = null;
    }

    /**
     * 从持久层恢复（仓储专用）。
     *
     * @param id               主键
     * @param tenantId         租户
     * @param name             名称
     * @param providerKind     提供商
     * @param repoUrl          地址
     * @param defaultBranch    默认分支
     * @param webhookTokenHash token 哈希（**已存的哈希，不是明文**）
     * @param checkoutSecretKey checkout 密钥键名（可空）
     * @param enabled          启用态
     * @param version          版本
     * @param createdAt        创建时间
     * @param createdBy        创建人
     * @param updatedAt        更新时间
     * @param updatedBy        更新人
     * @param deletedAt        软删时间（可空）
     * @return 聚合
     */
    public static GitRepository restore(
            Long id,
            long tenantId,
            RepositoryName name,
            GitProviderKind providerKind,
            RepoUrl repoUrl,
            BranchName defaultBranch,
            String webhookTokenHash,
            String checkoutSecretKey,
            boolean enabled,
            long version,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy,
            Instant deletedAt) {
        GitRepository repository = new GitRepository(
                tenantId, name, providerKind, repoUrl, defaultBranch,
                webhookTokenHash, checkoutSecretKey, createdBy, createdAt);
        repository.id = id;
        repository.enabled = enabled;
        repository.version = version;
        repository.updatedAt = updatedAt;
        repository.updatedBy = updatedBy;
        repository.deletedAt = deletedAt;
        return repository;
    }

    // ────────────────────────── 行为 ──────────────────────────

    /**
     * 改名。
     *
     * @param newName  新名称
     * @param operator 操作者
     * @param now      时间
     */
    public void rename(RepositoryName newName, String operator, Instant now) {
        requireNotDeleted();
        this.name = require(newName, "仓库名称");
        touch(operator, now);
    }

    /**
     * 改默认分支。
     *
     * @param newBranch 新分支
     * @param operator  操作者
     * @param now       时间
     */
    public void changeBranch(BranchName newBranch, String operator, Instant now) {
        requireNotDeleted();
        this.defaultBranch = require(newBranch, "默认分支");
        touch(operator, now);
    }

    /** 停用（**幂等**：已停用则 no-op——不 touch、不涨版本）。 */
    public void disable(String operator, Instant now) {
        requireNotDeleted();
        if (!enabled) {
            return;
        }
        this.enabled = false;
        touch(operator, now);
    }

    /** 启用（**幂等**：已启用则 no-op）。 */
    public void enable(String operator, Instant now) {
        requireNotDeleted();
        if (enabled) {
            return;
        }
        this.enabled = true;
        touch(operator, now);
    }

    /**
     * 轮换 webhook token（**旧 token 立即失效**——哈希替换）。
     *
     * @param newToken 新签发的 token
     * @param operator 操作者
     * @param now      时间
     */
    public void rotateWebhookToken(WebhookToken newToken, String operator, Instant now) {
        requireNotDeleted();
        this.webhookTokenHash = require(newToken, "webhook token").hash();
        touch(operator, now);
    }

    /**
     * 软删（**幂等**：已删则 no-op）。软删后一切写行为拒。
     * ⚠️ 部分唯一索引（名字 + token 路由）因 {@code deleted_at} 非空而**释放**——
     * 同名的仓库与同 token 的路由此后可被重建（照 M17）。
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

    /** 是否可接受 webhook / 可被引用（启用且未删）。 */
    public boolean isUsable() {
        return enabled && !isDeleted();
    }

    // ────────────────────────── 取值 ──────────────────────────

    public Long id() {
        return id;
    }

    public long tenantId() {
        return tenantId;
    }

    public RepositoryName name() {
        return name;
    }

    public GitProviderKind providerKind() {
        return providerKind;
    }

    public RepoUrl repoUrl() {
        return repoUrl;
    }

    public BranchName defaultBranch() {
        return defaultBranch;
    }

    public String webhookTokenHash() {
        return webhookTokenHash;
    }

    public String checkoutSecretKey() {
        return checkoutSecretKey;
    }

    public boolean enabled() {
        return enabled;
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

    public Instant deletedAt() {
        return deletedAt;
    }

    // ────────────────────────── 内部 ──────────────────────────

    /** 软删后一切写行为拒（404 语义——「不存在」比「已删除」少一个外泄面）。 */
    private void requireNotDeleted() {
        if (isDeleted()) {
            throw new NexoraException(CiErrorCode.CI_REPOSITORY_NOT_FOUND, "仓库不存在");
        }
    }

    private void touch(String operator, Instant now) {
        this.updatedAt = now;
        this.updatedBy = operator;
    }

    private static <T> T require(T value, String field) {
        if (value == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, field + "不能为空");
        }
        return value;
    }

    /**
     * checkout 密钥键名：可空；若有必须是**秘密键名的形状**
     * （{@code ^[A-Z][A-Z0-9_]{0,63}$}——与库层 {@code ck_ci_repository_secret_key_shape}
     * 同源；不满足时库层会以 23514 拒绝，但那会变成 500——不变式必须在构造器里）。
     */
    private static String requireCheckoutSecretKey(String checkoutSecretKey) {
        if (checkoutSecretKey == null || checkoutSecretKey.isBlank()) {
            return null;
        }
        String trimmed = checkoutSecretKey.trim();
        if (!trimmed.matches("^[A-Z][A-Z0-9_]{0,63}$")) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "checkout 密钥键名必须以字母开头、只含大写字母 / 数字 / 下划线，且不超过 64 个字符");
        }
        return trimmed;
    }
}
