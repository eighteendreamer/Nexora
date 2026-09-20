package com.nexora.project.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.Objects;

/**
 * 项目标签（聚合根：分类维度）。
 *
 * <p><strong>标签属于项目、不跨项目共享</strong>（决策 D29）：
 *
 * <table border="1">
 *   <caption>两种方案的取舍</caption>
 *   <tr><th>方案</th><th>说明</th></tr>
 *   <tr><td><strong>A（本稿）</strong>：带 {@code projectId}，项目内私有</td>
 *       <td>与参考实现 Plane 的 Label 模型一致（Plane 的 Label 挂在 Project 下）；
 *           §16 的实体清单里<strong>没有关联表</strong>，说明标签本就是「项目的标签」</td></tr>
 *   <tr><td>B：租户级标签库 + 关联表</td>
 *       <td>可跨项目复用，但会引入「改一个标签影响多个项目」的隐性影响面</td></tr>
 * </table>
 *
 * <p><strong>代价</strong>：跨项目统一标签（如「高优」）需要人工在各项目里各建一份。
 * <strong>这是有意的</strong>——「同一个标签名在不同项目里含义不同」是常态
 * （项目 A 的「紧急」是线上事故，项目 B 的「紧急」是客户投诉），强行共享会制造歧义。
 *
 * <p>注意：参考实现 Plane 实际<strong>支持</strong>工作区级标签（{@code project} 可为
 * {@code NULL}），因此本决策是<strong>与 Plane 的主动分歧</strong>而不是「跟随 Plane」
 * （见 {@code 08-reference-projects.md} P4 的查证修正）。
 *
 * @param id        主键，未持久化时为 {@code null}
 * @param tenantId  租户标识
 * @param projectId 所属项目
 * @param code      标签编码（项目内唯一，<strong>创建后不可改</strong>——它会被 M08 引用）
 * @param name      标签名称，长度 ≤ 64
 * @param color     颜色，可为 {@code null}
 * @param sortOrder 排序序号，≥ 0
 * @param createdAt 创建时间
 * @param createdBy 创建人
 * @param updatedAt 更新时间
 * @param updatedBy 更新人
 */
public record ProjectLabel(
        Long id,
        long tenantId,
        long projectId,
        LabelCode code,
        String name,
        LabelColor color,
        int sortOrder,
        Instant createdAt,
        String createdBy,
        Instant updatedAt,
        String updatedBy) {

    /** 名称最大长度，与库层 {@code project_label.name varchar(64)} 一致。 */
    public static final int MAX_NAME_LENGTH = 64;

    /**
     * 构造标签并校验不变式。
     *
     * @throws NexoraException 编码为空、名称为空或超长、排序为负
     */
    public ProjectLabel {
        Objects.requireNonNull(code, "标签编码不能为空");
        assertName(name);
        if (sortOrder < 0) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "标签排序序号不能为负，实际：" + sortOrder);
        }
    }

    /**
     * 新建标签。
     *
     * <p>「编码在项目内唯一」由库层 {@code uk_project_label} 保证，应用层先查一次
     * 只是为了给出可读的 {@code PROJECT_LABEL_CODE_DUPLICATE} 而不是唯一键冲突。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @param code      标签编码
     * @param name      标签名称
     * @param color     颜色，可为 {@code null}
     * @param sortOrder 排序序号
     * @param operator  操作人
     * @return 新标签
     */
    public static ProjectLabel create(
            long tenantId,
            long projectId,
            LabelCode code,
            String name,
            LabelColor color,
            int sortOrder,
            String operator) {
        Instant now = Instant.now();
        return new ProjectLabel(
                null, tenantId, projectId, code, name, color, sortOrder,
                now, operator, now, operator);
    }

    /**
     * 更新标签（名称 / 颜色 / 排序）。
     *
     * <p><strong>编码不在可改字段里</strong>：它会被 M08 引用，改名会断链
     * （与项目编码不可变更同一理由）。
     *
     * @param newName    新名称
     * @param newColor   新颜色，可为 {@code null}
     * @param newSortOrder 新排序序号
     * @param operator   操作人
     * @return 变更后的标签
     */
    public ProjectLabel updateBasicInfo(
            String newName, LabelColor newColor, int newSortOrder, String operator) {
        return new ProjectLabel(
                id, tenantId, projectId, code, newName, newColor, newSortOrder,
                createdAt, createdBy, Instant.now(), operator);
    }

    private static void assertName(String name) {
        String trimmed = name == null ? null : name.trim();
        if (trimmed == null || trimmed.isEmpty()) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "标签名称不能为空");
        }
        if (trimmed.length() > MAX_NAME_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "标签名称长度不能超过 " + MAX_NAME_LENGTH + "，实际：" + trimmed.length());
        }
    }
}
