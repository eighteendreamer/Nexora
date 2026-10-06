package com.nexora.resource.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.resource.domain.ResourceErrorCode;
import java.time.Instant;

/**
 * 应用（{@code 02-domain-model.md} §三）—— <strong>本模块唯一的「真聚合」</strong>。
 *
 * <h2>⚠️⚠️ 为什么只有它是聚合，而「发现出来的资源」不是</h2>
 * <p>「这台机器上有一个叫 X 的容器」—— 平台<strong>不能拒绝</strong>它、
 * <strong>不能修改</strong>它，唯一能做的是<strong>如实记录</strong>。
 * 给它做聚合会得到一个「所有方法都是 setter、没有任何校验」的类。
 *
 * <p>而本类承载的是<strong>用户的决定</strong>（「这个应用属于哪个项目」）——
 * 它有<strong>不变式可守</strong>。
 *
 * <p><strong>判据：「我能不能拒绝这个输入」是区分「聚合」与「观测记录」的唯一问题。</strong>
 *
 * <h2>⚠️⚠️ 「建议」<u>不在这里</u>（{@code 02-domain-model} §3.1）</h2>
 * <p>平台的建议（「这个 compose 项目名像项目 A 的」）是<strong>读时现算的纯函数结果</strong>，
 * <strong>不落库、不在本类里</strong>。
 *
 * <p>于是「用户的决定 vs 平台的推断」是<strong>结构性的</strong>区分：
 * <strong>存下来的 = 用户的决定；算出来的 = 平台的推断。</strong>
 * <p>⚠️ 这比一个标志位更强 —— 标志位可能被写错（忘记设、设反），
 * 而「存 vs 算」<strong>不可能写错</strong>。
 *
 * <h2>⚠️ 不变式</h2>
 * <ol>
 *   <li>{@code tenantId > 0} 且 {@code serverId > 0}；</li>
 *   <li>{@code key} 非空；</li>
 *   <li><strong>{@code projectId} 非空 ⟺ {@code confirmedAt} 非空</strong>（双向）——
 *       「确认了但没选项目」与「选了项目但没确认」都是自相矛盾的。</li>
 * </ol>
 */
public class ResourceApplication {

    /** 展示名最长 320 字符（与 {@code app_key} 同宽）。 */
    private static final int DISPLAY_NAME_MAX = 320;

    private Long id;
    private final long tenantId;
    private final long serverId;

    /** 应用的身份（{@code compose:<名>} / {@code container:<名>}）。 */
    private final ApplicationKey key;

    private String displayName;

    /** ⚠️ **用户的决定** —— 非空 ⟺ 用户确认过关联。 */
    private Long projectId;

    /** 谁确认的（审计用）。 */
    private String confirmedBy;

    /** 什么时候确认的（**与 {@code projectId} 同生共死**，见不变式 3）。 */
    private Instant confirmedAt;

    private long version;
    // ⚠️ 刻意**不是 final**：`restore` 必须能把库里存的时间写回来。
    //    初稿把它写成 final，于是 restore 里**赋不进去** ——
    //    而它会**静默**保留构造器给的 `Instant.now()`：
    //    「2026-08-27 创建的服务器」在界面上显示成「刚刚创建」，且**不报错**。
    private Instant createdAt;
    private Instant updatedAt;
    private final String createdBy;
    private String updatedBy;

    /**
     * 新建一个应用（<strong>尚未关联项目</strong>）。
     *
     * <p>⚠️ 新发现出来的应用**恒为「未关联」** ——
     * 平台<strong>不会</strong>替用户做关联的决定（{@code 00-scope} D3）。
     *
     * @param tenantId    租户标识
     * @param serverId    服务器标识
     * @param key         应用身份
     * @param displayName 展示名
     * @param operator    操作人（发现流程的触发者）
     */
    public ResourceApplication(
            long tenantId, long serverId, ApplicationKey key, String displayName, String operator) {
        requirePositive(tenantId, "租户标识");
        requirePositive(serverId, "服务器标识");
        this.tenantId = tenantId;
        this.serverId = serverId;
        this.key = requireKey(key);
        this.displayName = requireDisplayName(displayName);
        this.projectId = null;
        this.confirmedBy = null;
        this.confirmedAt = null;
        this.version = 0L;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
        this.createdBy = operator;
        this.updatedBy = operator;
    }

    /**
     * 从持久化状态重建（<strong>仓储专用</strong>）。
     *
     * @param id          标识
     * @param tenantId    租户标识
     * @param serverId    服务器标识
     * @param key         应用身份
     * @param displayName 展示名
     * @param projectId   已确认的项目（可为 {@code null}）
     * @param confirmedBy 确认人（可为 {@code null}）
     * @param confirmedAt 确认时间（可为 {@code null}）
     * @param version     乐观锁版本
     * @param createdAt   创建时间
     * @param updatedAt   更新时间
     * @param createdBy   创建人
     * @param updatedBy   更新人
     * @return 聚合
     */
    public static ResourceApplication restore(
            Long id, long tenantId, long serverId, String key, String displayName,
            Long projectId, String confirmedBy, Instant confirmedAt,
            long version, Instant createdAt, Instant updatedAt,
            String createdBy, String updatedBy) {
        ResourceApplication application = new ResourceApplication(
                tenantId, serverId, new ApplicationKey(key), displayName, createdBy);
        application.id = id;
        application.projectId = projectId;
        application.confirmedBy = confirmedBy;
        application.confirmedAt = confirmedAt;
        application.version = version;
        // ⚠️ createdAt **必须**写回来（它是可变字段，见字段声明的注释）
        application.createdAt = createdAt;
        application.updatedAt = updatedAt;
        application.updatedBy = updatedBy;
        application.requireLinkShape();
        return application;
    }

    /**
     * 确认关联到某个项目（<strong>用户的决定</strong>）。
     *
     * <p>⚠️ 它<strong>只能由用户操作调用</strong> ——
     * 发现流程<strong>没有</strong>调用它的路径（因为「建议」不落库，发现根本不知道要写什么）。
     * <strong>这是结构性保障，不是纪律。</strong>
     *
     * @param projectId 目标项目
     * @param operator  操作人
     * @throws NexoraException 项目标识非法
     */
    public void confirmLink(long projectId, String operator) {
        requirePositive(projectId, "项目标识");
        this.projectId = projectId;
        this.confirmedBy = operator;
        this.confirmedAt = Instant.now();
        this.updatedAt = this.confirmedAt;
        this.updatedBy = operator;
        requireLinkShape();
    }

    /**
     * 取消关联（**回到「未关联」**）。
     *
     * <p>⚠️ 它把 {@code projectId} 与 {@code confirmedAt} <strong>一起清空</strong> ——
     * 因为不变式 3 要求二者同生共死。
     * <p>⚠️ 「我确认它**不属于任何项目**」这个语义<strong>在 v1 不表达</strong>
     * （要表达它需要额外一列，见 {@code 02-domain-model} §3.1 的代价表）。
     *
     * @param operator 操作人
     */
    public void unlink(String operator) {
        this.projectId = null;
        this.confirmedBy = null;
        this.confirmedAt = null;
        this.updatedAt = Instant.now();
        this.updatedBy = operator;
        requireLinkShape();
    }

    /**
     * 更新展示名（发现时机器上的名字可能变）。
     *
     * @param displayName 新展示名
     */
    public void rename(String displayName) {
        this.displayName = requireDisplayName(displayName);
        this.updatedAt = Instant.now();
    }

    /**
     * ⚠️ 不变式 3：{@code projectId} 非空 ⟺ {@code confirmedAt} 非空。
     *
     * @throws NexoraException 两者不一致
     */
    private void requireLinkShape() {
        boolean hasProject = projectId != null;
        boolean hasConfirmedAt = confirmedAt != null;
        if (hasProject != hasConfirmedAt) {
            throw new NexoraException(
                    ResourceErrorCode.RESOURCE_UNSAFE_NAME,
                    "应用关联的形状不合法：projectId 与 confirmedAt 必须同时有或同时无");
        }
    }

    /**
     * 是否已确认关联。
     *
     * @return {@code true} 表示用户确认过
     */
    public boolean isLinked() {
        return projectId != null;
    }

    private static void requirePositive(long value, String label) {
        if (value <= 0) {
            throw new NexoraException(
                    ResourceErrorCode.RESOURCE_UNSAFE_NAME, label + "必须为正数");
        }
    }

    private static ApplicationKey requireKey(ApplicationKey key) {
        if (key == null) {
            throw new NexoraException(ResourceErrorCode.RESOURCE_UNSAFE_NAME, "应用身份不能为空");
        }
        return key;
    }

    private static String requireDisplayName(String displayName) {
        if (displayName == null || displayName.isBlank()) {
            throw new NexoraException(ResourceErrorCode.RESOURCE_UNSAFE_NAME, "应用展示名不能为空");
        }
        String trimmed = displayName.trim();
        if (trimmed.length() > DISPLAY_NAME_MAX) {
            throw new NexoraException(
                    ResourceErrorCode.RESOURCE_UNSAFE_NAME,
                    "应用展示名不能超过 " + DISPLAY_NAME_MAX + " 个字符");
        }
        return trimmed;
    }

    /**
     * 标识。
     *
     * @return 标识，未持久化时为 {@code null}
     */
    public Long id() {
        return id;
    }

    /**
     * 租户标识。
     *
     * @return 租户标识
     */
    public long tenantId() {
        return tenantId;
    }

    /**
     * 服务器标识。
     *
     * @return 服务器标识
     */
    public long serverId() {
        return serverId;
    }

    /**
     * 应用身份。
     *
     * @return 身份
     */
    public ApplicationKey key() {
        return key;
    }

    /**
     * 展示名。
     *
     * @return 展示名
     */
    public String displayName() {
        return displayName;
    }

    /**
     * 已确认的项目（**用户的决定**）。
     *
     * @return 项目标识；未关联时为 {@code null}
     */
    public Long projectId() {
        return projectId;
    }

    /**
     * 确认人。
     *
     * @return 操作人；未关联时为 {@code null}
     */
    public String confirmedBy() {
        return confirmedBy;
    }

    /**
     * 确认时间。
     *
     * @return 时间；未关联时为 {@code null}
     */
    public Instant confirmedAt() {
        return confirmedAt;
    }

    /**
     * 乐观锁版本。
     *
     * @return 版本
     */
    public long version() {
        return version;
    }

    /**
     * 创建时间。
     *
     * @return 创建时间
     */
    public Instant createdAt() {
        return createdAt;
    }

    /**
     * 更新时间。
     *
     * @return 更新时间
     */
    public Instant updatedAt() {
        return updatedAt;
    }

    /**
     * 创建人。
     *
     * @return 创建人
     */
    public String createdBy() {
        return createdBy;
    }

    /**
     * 更新人。
     *
     * @return 更新人
     */
    public String updatedBy() {
        return updatedBy;
    }
}
