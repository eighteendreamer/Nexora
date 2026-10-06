package com.nexora.server.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.domain.ServerErrorCode;
import java.time.Instant;

/**
 * 服务器分组（<strong>平铺，无层级</strong>）。
 *
 * <p>依据 {@code 02-domain-model.md} §一 与 {@code 00-scope.md} D5。
 *
 * <h2>⚠️ 刻意没有 {@code parentId}</h2>
 * <p>§20 只说「Server Group」，<strong>没说层级</strong>。
 * 做成树会引入「移动子树」「删除级联」「路径物化」等<strong>一整类</strong>问题
 * （M07 与 M09 各踩过一次）。
 * <p>若确需层级，加 {@code parent_id} + 路径列是一次<strong>加法</strong>，不是重构。
 *
 * <h2>⚠️ 删除的约束在应用层，不在本聚合</h2>
 * <p>「组内有服务器则不能删」（{@code SERVER_GROUP_NOT_EMPTY}）需要查库 ——
 * 与 {@link ServerCredential#retire(java.util.List)} 同一取舍：
 * <strong>规则在聚合里、数据从外面给</strong>。
 * 本类提供 {@link #remove(java.util.List)} 接收「组内的服务器名」。
 */
public class ServerGroup {

    /** 标识。 */
    private Long id;

    /** 租户标识。 */
    private final long tenantId;

    /** 名称。 */
    private ServerName name;

    /** 描述。 */
    private String description;

    /** 排序值。 */
    private int sortOrder;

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
     * 新建分组。
     *
     * @param tenantId    租户标识
     * @param name        名称
     * @param description 描述，可为 {@code null}
     * @param sortOrder   排序值
     * @throws NexoraException 参数不合法
     */
    public ServerGroup(long tenantId, ServerName name, String description, int sortOrder) {
        if (tenantId <= 0L) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_GROUP_NOT_FOUND, "租户标识必须为正数");
        }
        if (name == null) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_GROUP_NOT_FOUND, "分组名称不能为空");
        }
        this.tenantId = tenantId;
        this.name = name;
        this.description = normalizeDescription(description);
        this.sortOrder = sortOrder;
        this.version = 0L;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    /**
     * 从持久化状态重建（仓储专用）。
     *
     * @param id          标识
     * @param tenantId    租户标识
     * @param name        名称
     * @param description 描述
     * @param sortOrder   排序值
     * @param version     乐观锁版本
     * @param createdAt   创建时间
     * @param updatedAt   更新时间
     * @param createdBy   创建人
     * @param updatedBy   更新人
     * @return 聚合
     */
    public static ServerGroup restore(
            Long id, long tenantId, String name, String description,
            int sortOrder, long version, Instant createdAt, Instant updatedAt,
            String createdBy, String updatedBy) {
        ServerGroup group =
                new ServerGroup(tenantId, new ServerName(name), description, sortOrder);
        group.id = id;
        group.version = version;
        group.updatedAt = updatedAt;
        group.createdBy = createdBy;
        group.updatedBy = updatedBy;
        return group;
    }

    /**
     * 改名与改描述。
     *
     * @param newName       新名称
     * @param newDescription 新描述
     * @throws NexoraException 名称不合法
     */
    public void update(ServerName newName, String newDescription) {
        if (newName == null) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_GROUP_NOT_FOUND, "分组名称不能为空");
        }
        this.name = newName;
        this.description = normalizeDescription(newDescription);
        this.updatedAt = Instant.now();
    }

    /**
     * 改排序值。
     *
     * @param newSortOrder 新排序值
     */
    public void reorder(int newSortOrder) {
        this.sortOrder = newSortOrder;
        this.updatedAt = Instant.now();
    }

    /**
     * 校验可以删除。
     *
     * <p>⚠️ 与 {@link ServerCredential#retire(java.util.List)} 同一形态：
     * 「组内有服务器」需要查库，因此<strong>数据由调用方给</strong>，
     * 但判定在聚合里 —— 否则「先查再删」会变成一条<strong>可被绕过的约定</strong>。
     *
     * @param serverNamesInGroup 组内的服务器名（空表示可删）
     * @throws NexoraException 组内仍有服务器
     */
    public void requireRemovable(java.util.List<String> serverNamesInGroup) {
        if (serverNamesInGroup != null && !serverNamesInGroup.isEmpty()) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_GROUP_NOT_EMPTY,
                    "分组内仍有 " + serverNamesInGroup.size() + " 台服务器，无法删除："
                            + String.join("、", serverNamesInGroup));
        }
    }

    /**
     * 归一化描述（空白视为 {@code null}）。
     *
     * @param description 描述
     * @return 归一化结果
     */
    private static String normalizeDescription(String description) {
        if (description == null || description.isBlank()) {
            return null;
        }
        String trimmed = description.trim();
        if (trimmed.length() > 500) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_GROUP_NOT_FOUND, "分组描述不能超过 500 个字符");
        }
        return trimmed;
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
    public ServerName name() {
        return name;
    }

    /**
     * 取描述。
     *
     * @return 描述
     */
    public String description() {
        return description;
    }

    /**
     * 取排序值。
     *
     * @return 排序值
     */
    public int sortOrder() {
        return sortOrder;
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

}
