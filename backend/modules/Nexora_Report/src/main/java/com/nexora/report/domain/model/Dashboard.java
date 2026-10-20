package com.nexora.report.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.report.domain.ReportErrorCode;
import java.time.Instant;
import java.util.List;

/**
 * 看板聚合（{@code 02} §四）。
 *
 * <h2>⚠️ {@code relayout} 是「整体替换」语义</h2>
 * <p>传进来的列表就是最终列表 —— 删掉一项 = 它不在列表里（{@code MEMORY.md} 4.18）。
 * ⚠️ 因此持久化**先删后插**（否则「移除某个图表」静默失效）。
 */
public final class Dashboard {

    /** 描述上限。 */
    public static final int MAX_DESCRIPTION_LENGTH = 200;

    private final Long id;
    private final long tenantId;
    private final ReportName name;
    private final String description;
    private final List<DashboardItem> items;
    private final long version;
    private final Instant createdAt;
    private final Instant updatedAt;
    private final Instant deletedAt;

    private Dashboard(
            Long id,
            long tenantId,
            ReportName name,
            String description,
            List<DashboardItem> items,
            long version,
            Instant createdAt,
            Instant updatedAt,
            Instant deletedAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.name = name;
        this.description = description;
        this.items = items;
        this.version = version;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.deletedAt = deletedAt;
    }

    /**
     * 新建看板。
     *
     * @param tenantId    租户
     * @param name        名字
     * @param description 描述（可空）
     * @param items       布局（可空 → 空看板）
     * @param now         时间
     * @return 聚合
     */
    public static Dashboard create(
            long tenantId,
            String name,
            String description,
            List<DashboardItem> items,
            Instant now) {
        return new Dashboard(
                null, tenantId, ReportName.of(name), normalizeDescription(description),
                DashboardItem.parseList(items), 0L, now, now, null);
    }

    /**
     * 从持久化恢复。
     *
     * @param id          标识
     * @param tenantId    租户
     * @param name        名字
     * @param description 描述
     * @param items       布局
     * @param version     版本
     * @param createdAt   创建
     * @param updatedAt   更新
     * @param deletedAt   删除
     * @return 聚合
     */
    public static Dashboard restore(
            Long id,
            long tenantId,
            String name,
            String description,
            List<DashboardItem> items,
            long version,
            Instant createdAt,
            Instant updatedAt,
            Instant deletedAt) {
        return new Dashboard(
                id, tenantId, new ReportName(name), description,
                items == null ? List.of() : List.copyOf(items),
                version, createdAt, updatedAt, deletedAt);
    }

    /**
     * 改名。
     *
     * @param newName 新名字
     * @param now     时间
     * @return 新实例
     */
    public Dashboard rename(String newName, Instant now) {
        return new Dashboard(
                id, tenantId, ReportName.of(newName), description, items, version, createdAt, now,
                deletedAt);
    }

    /**
     * 改描述。
     *
     * @param text 新描述
     * @param now  时间
     * @return 新实例
     */
    public Dashboard changeDescription(String text, Instant now) {
        return new Dashboard(
                id, tenantId, name, normalizeDescription(text), items, version, createdAt, now,
                deletedAt);
    }

    /**
     * 整体替换布局。
     *
     * @param newItems 新布局（可空 → 清空）
     * @param now      时间
     * @return 新实例
     */
    public Dashboard relayout(List<DashboardItem> newItems, Instant now) {
        return new Dashboard(
                id, tenantId, name, description, DashboardItem.parseList(newItems), version,
                createdAt, now, deletedAt);
    }

    /**
     * 软删。
     *
     * @param now 时间
     * @return 新实例
     */
    public Dashboard softDelete(Instant now) {
        if (deletedAt != null) {
            throw new NexoraException(ReportErrorCode.REPORT_ALREADY_DELETED, "该看板已被删除");
        }
        return new Dashboard(
                id, tenantId, name, description, items, version, createdAt, now, now);
    }

    private static String normalizeDescription(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String trimmed = text.trim();
        if (trimmed.length() > MAX_DESCRIPTION_LENGTH) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_NAME_INVALID,
                    "描述不能超过 " + MAX_DESCRIPTION_LENGTH + " 个字符");
        }
        return trimmed;
    }

    /** @return 标识 */
    public Long id() {
        return id;
    }

    /** @return 租户 */
    public long tenantId() {
        return tenantId;
    }

    /** @return 名字 */
    public ReportName name() {
        return name;
    }

    /** @return 描述 */
    public String description() {
        return description;
    }

    /** @return 布局 */
    public List<DashboardItem> items() {
        return items;
    }

    /** @return 版本 */
    public long version() {
        return version;
    }

    /** @return 创建时间 */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return 更新时间 */
    public Instant updatedAt() {
        return updatedAt;
    }

    /** @return 删除时间 */
    public Instant deletedAt() {
        return deletedAt;
    }
}
