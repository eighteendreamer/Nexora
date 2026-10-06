package com.nexora.server.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.domain.ServerErrorCode;
import java.time.Instant;
import java.util.regex.Pattern;

/**
 * 服务器标签（<strong>独立于 M06 的 {@code project_label}</strong>）。
 *
 * <p>依据 {@code 02-domain-model.md} §一 与 {@code 00-scope.md} D6。
 *
 * <h2>⚠️ 为什么不复用 M06 的标签</h2>
 * <p>M06 的标签以 {@code project_id} 为<strong>第一维</strong>，
 * 而<strong>服务器不属于任何项目</strong>。
 * 硬套会让 {@code project_id} 变成 {@code null}，
 * 而 M06 的标签表<strong>没有这一列</strong>。
 *
 * <p>代价是「标签」在仓库里有<strong>两套</strong> ——
 * 但它们本来就是<strong>两个域的两件事</strong>（研发 vs 运维）。
 */
public class ServerTag {

    /** 颜色格式：{@code #RGB} 或 {@code #RRGGBB}（与 M06 同形）。 */
    private static final Pattern COLOR =
            Pattern.compile("^#[0-9a-fA-F]{3}([0-9a-fA-F]{3})?$");

    /** 名称上限。 */
    private static final int NAME_MAX = 64;

    /** 标识。 */
    private Long id;

    /** 租户标识。 */
    private final long tenantId;

    /** 名称。 */
    private String name;

    /** 颜色，可为 {@code null}。 */
    private String color;

    /** 排序值。 */
    private int sortOrder;

    /** 创建时间。 */
    private final Instant createdAt;

    /** 创建人（审计字段）。 */
    private String createdBy;

    /**
     * 新建标签。
     *
     * @param tenantId  租户标识
     * @param name      名称
     * @param color     颜色，可为 {@code null}
     * @param sortOrder 排序值
     * @throws NexoraException 参数不合法
     */
    public ServerTag(long tenantId, String name, String color, int sortOrder) {
        if (tenantId <= 0L) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_TAG_NOT_FOUND, "租户标识必须为正数");
        }
        this.tenantId = tenantId;
        this.name = normalizeName(name);
        this.color = normalizeColor(color);
        this.sortOrder = sortOrder;
        this.createdAt = Instant.now();
    }

    /**
     * 从持久化状态重建（仓储专用）。
     *
     * @param id        标识
     * @param tenantId  租户标识
     * @param name      名称
     * @param color     颜色
     * @param sortOrder 排序值
     * @param createdAt 创建时间
     * @param createdBy 创建人
     * @return 聚合
     */
    public static ServerTag restore(
            Long id, long tenantId, String name, String color, int sortOrder,
            Instant createdAt, String createdBy) {
        ServerTag tag = new ServerTag(tenantId, name, color, sortOrder);
        tag.id = id;
        tag.createdBy = createdBy;
        return tag;
    }

    /**
     * 改名与改颜色。
     *
     * @param newName  新名称
     * @param newColor 新颜色
     * @throws NexoraException 参数不合法
     */
    public void update(String newName, String newColor) {
        this.name = normalizeName(newName);
        this.color = normalizeColor(newColor);
    }

    /**
     * 改排序值。
     *
     * @param newSortOrder 新排序值
     */
    public void reorder(int newSortOrder) {
        this.sortOrder = newSortOrder;
    }

    /**
     * 归一化名称。
     *
     * @param name 名称
     * @return 名称
     */
    private static String normalizeName(String name) {
        if (name == null || name.isBlank()) {
            throw new NexoraException(ServerErrorCode.SERVER_TAG_NOT_FOUND, "标签名称不能为空");
        }
        String trimmed = name.trim();
        if (trimmed.length() > NAME_MAX) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_TAG_NOT_FOUND,
                    "标签名称不能超过 " + NAME_MAX + " 个字符");
        }
        return trimmed;
    }

    /**
     * 归一化颜色（空白视为 {@code null}）。
     *
     * <p>⚠️ 格式校验与库层 {@code ck_server_tag_color_format} 同源。
     * 两层都做：应用层给出**可读的错误**，库层给出**不可绕过的保证**。
     *
     * @param color 颜色
     * @return 归一化结果
     */
    private static String normalizeColor(String color) {
        if (color == null || color.isBlank()) {
            return null;
        }
        String trimmed = color.trim();
        if (!COLOR.matcher(trimmed).matches()) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_TAG_COLOR_INVALID,
                    "标签颜色必须是 #RGB 或 #RRGGBB，实际：" + trimmed);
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
    public String name() {
        return name;
    }

    /**
     * 取颜色。
     *
     * @return 颜色，可能为 {@code null}
     */
    public String color() {
        return color;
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
     * 取创建时间。
     *
     * @return 创建时间
     */
    public Instant createdAt() {
        return createdAt;
    }

    /**
     * 取创建人。
     *
     * @return 创建人
     */
    public String createdBy() {
        return createdBy;
    }
}
