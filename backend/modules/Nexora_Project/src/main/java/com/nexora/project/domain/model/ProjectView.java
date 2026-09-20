package com.nexora.project.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.Objects;

/**
 * 项目视图（聚合根：保存的视图定义）。
 *
 * <p><strong>只保存视图定义，不含业务数据</strong>：看板 / 列表里显示的内容是 M08 的任务与缺陷，
 * M06 只提供维度（迭代、标签、成员）与保存下来的查询条件。
 *
 * <p><strong>可见性规则</strong>：
 *
 * <table border="1">
 *   <caption>视图可见性</caption>
 *   <tr><th>情形</th><th>可见者</th><th>失败形状</th></tr>
 *   <tr><td>{@code shared = false}</td><td>仅 {@code ownerId}</td>
 *       <td>他人访问返回 404（不泄露「这个视图存在但你没权限」）</td></tr>
 *   <tr><td>{@code shared = true}</td><td>项目内所有 {@code ACTIVE} 成员</td>
 *       <td>—</td></tr>
 * </table>
 *
 * <p>修改 / 删除权限是「{@code ownerId} 本人 <strong>或</strong> 项目 {@code OWNER}」——
 * 前者由本聚合的 {@link #isOwnedBy(String)} 判定，后者由项目角色策略判定，
 * 两者是 <strong>OR</strong> 关系，因此不能只看其中一个。
 *
 * @param id        主键，未持久化时为 {@code null}
 * @param tenantId  租户标识
 * @param projectId 所属项目
 * @param name      视图名，长度 ≤ 128
 * @param layout    布局
 * @param filter    筛选条件，可为 {@code null}（无筛选）
 * @param groupBy   分组维度（如 {@code status} / {@code assignee} / {@code label}），可为 {@code null}
 * @param sortSpec  排序规格（如 {@code priority:desc,updatedAt:desc}），可为 {@code null}
 * @param shared    是否共享给项目成员
 * @param ownerId   创建者标识（不可为空；私有视图的可见性依据）
 * @param createdAt 创建时间
 * @param createdBy 创建人
 * @param updatedAt 更新时间
 * @param updatedBy 更新人
 */
public record ProjectView(
        Long id,
        long tenantId,
        long projectId,
        String name,
        ViewLayout layout,
        ViewFilter filter,
        String groupBy,
        String sortSpec,
        boolean shared,
        String ownerId,
        Instant createdAt,
        String createdBy,
        Instant updatedAt,
        String updatedBy) {

    /** 视图名最大长度，与库层 {@code project_view.name varchar(128)} 一致。 */
    public static final int MAX_NAME_LENGTH = 128;

    /** 分组维度最大长度，与库层 {@code project_view.group_by varchar(64)} 一致。 */
    public static final int MAX_GROUP_BY_LENGTH = 64;

    /** 排序规格最大长度，与库层 {@code project_view.sort_spec varchar(256)} 一致。 */
    public static final int MAX_SORT_SPEC_LENGTH = 256;

    /**
     * 构造视图并校验不变式。
     *
     * @throws NexoraException 名称为空或超长、布局为空、创建者为空，或分组 / 排序超长
     */
    public ProjectView {
        Objects.requireNonNull(layout, "视图布局不能为空");
        assertName(name);
        if (ownerId == null || ownerId.isBlank()) {
            // 与库层 ck_project_view_owner_not_blank 同一语义：没有 ownerId 的私有视图无人可见
            throw new NexoraException(ErrorCode.BAD_REQUEST, "视图创建者标识不能为空");
        }
        assertMaxLength(groupBy, MAX_GROUP_BY_LENGTH, "视图分组维度");
        assertMaxLength(sortSpec, MAX_SORT_SPEC_LENGTH, "视图排序规格");
    }

    /**
     * 新建视图。
     *
     * <p>「单项目视图上限 100」由应用层判定（上限值来自配置）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @param name      视图名
     * @param layout    布局
     * @param filter    筛选条件，可为 {@code null}
     * @param groupBy   分组维度，可为 {@code null}
     * @param sortSpec  排序规格，可为 {@code null}
     * @param shared    是否共享
     * @param ownerId   创建者标识
     * @param operator  操作人
     * @return 新视图
     */
    public static ProjectView create(
            long tenantId,
            long projectId,
            String name,
            ViewLayout layout,
            ViewFilter filter,
            String groupBy,
            String sortSpec,
            boolean shared,
            String ownerId,
            String operator) {
        Instant now = Instant.now();
        return new ProjectView(
                null, tenantId, projectId, name, layout, filter, groupBy, sortSpec,
                shared, ownerId, now, operator, now, operator);
    }

    /**
     * 更新视图定义（名称 / 布局 / 筛选 / 分组 / 排序）。
     *
     * <p>不改 {@code ownerId}：视图归属一旦确定就不应转移——转移会让「私有视图只对
     * 创建者可见」这条规则变得难以解释（原来的创建者会突然看不到自己建的视图）。
     *
     * @param newName     新名称
     * @param newLayout   新布局
     * @param newFilter   新筛选条件，可为 {@code null}
     * @param newGroupBy  新分组维度，可为 {@code null}
     * @param newSortSpec 新排序规格，可为 {@code null}
     * @param operator    操作人
     * @return 变更后的视图
     */
    public ProjectView updateBasicInfo(
            String newName,
            ViewLayout newLayout,
            ViewFilter newFilter,
            String newGroupBy,
            String newSortSpec,
            String operator) {
        return new ProjectView(
                id, tenantId, projectId, newName, newLayout, newFilter, newGroupBy, newSortSpec,
                shared, ownerId, createdAt, createdBy, Instant.now(), operator);
    }

    /**
     * 变更共享范围。
     *
     * @param newShared 是否共享给项目成员
     * @param operator  操作人
     * @return 变更后的视图
     */
    public ProjectView changeSharing(boolean newShared, String operator) {
        return new ProjectView(
                id, tenantId, projectId, name, layout, filter, groupBy, sortSpec,
                newShared, ownerId, createdAt, createdBy, Instant.now(), operator);
    }

    /**
     * 是否由指定账号创建。
     *
     * @param candidateOwnerId 候选账号标识，可为 {@code null}
     * @return 归属匹配返回 {@code true}
     */
    public boolean isOwnedBy(String candidateOwnerId) {
        return ownerId.equals(candidateOwnerId);
    }

    private static void assertName(String name) {
        String trimmed = name == null ? null : name.trim();
        if (trimmed == null || trimmed.isEmpty()) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "视图名称不能为空");
        }
        if (trimmed.length() > MAX_NAME_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "视图名称长度不能超过 " + MAX_NAME_LENGTH + "，实际：" + trimmed.length());
        }
    }

    private static void assertMaxLength(String value, int max, String field) {
        if (value != null && value.length() > max) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    field + "长度不能超过 " + max + "，实际：" + value.length());
        }
    }
}
