package com.nexora.requirement.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;

/**
 * 需求模板（独立聚合，与需求<strong>没有「属于」关系</strong>，只是「用于创建」）。
 *
 * <p><strong>刻意不存正文模板</strong>（{@code 01-module-design.md} §4.4.1）：
 * 正文骨架是<strong>内容规范</strong>，属知识库范畴。若把骨架存进模板，就会引出
 * 「骨架里的占位符怎么替换」「骨架怎么版本化」等一串问题，而没有模块来承接它们。
 * 因此只存<strong>默认值组合</strong>。
 *
 * <p><strong>{@code projectId} 可空</strong>：{@code null} = <strong>租户级模板</strong>
 * （全租户可用），非空 = 项目级模板。唯一性必须用<strong>两个部分唯一索引</strong>
 * （决策 D37）——若合并成一个 {@code UNIQUE (tenant_id, project_id, name)}，
 * 由于 SQL 里 <strong>{@code NULL} 不等于 {@code NULL}</strong>，
 * 租户级模板可以<strong>无限重名</strong>，且这是一个<strong>静默失效</strong>。
 *
 * <p><strong>{@code defaultDueOffsetDays} 是偏移而不是绝对日期</strong>（决策 D38）：
 * 绝对日期会让模板「过期」——2026 年建的模板，2027 年用它创建的需求截止日期还是 2026 年。
 * 偏移可以表达「提交后 14 天内完成」这样的规则。
 *
 * <p><strong>{@code defaultCustomFields} 的默认值<strong>不在本类校验</strong></strong>
 * （{@code 03-database-design.md} §5.3）：保存时合法不代表将来合法（字段定义会变）。
 * 校验发生在「从模板创建需求」时——由 {@code RequirementCustomFieldValidator} 完成，
 * 失败时明确提示「模板 X 的字段 Y 默认值已失效」，而不是静默忽略
 * （静默忽略会让用户以为默认值生效了，比报错更糟）。
 *
 * @param id                      主键，未持久化时为 {@code null}
 * @param tenantId                租户标识
 * @param projectId               项目归属；{@code null} = 租户级模板
 * @param name                    模板名（1–128 字符）
 * @param description             模板说明，可为 {@code null}
 * @param defaultType             默认类型，可为 {@code null}
 * @param defaultPriority         默认优先级（M04 {@code PRIORITY} 的 code），可为 {@code null}
 * @param defaultOwnerEmployeeId  默认负责人，可为 {@code null}
 * @param defaultDueOffsetDays    相对创建日的偏移（0–365），可为 {@code null}
 * @param defaultCustomFields     自定义字段默认值（{@code {定义id: 值}}），可为 {@code null}
 * @param enabled                 是否启用（停用后不出现在「从模板创建」的下拉里）
 * @param version                 乐观锁版本
 * @param createdAt               创建时间
 * @param createdBy               创建人账号标识，可为 {@code null}
 * @param updatedAt               更新时间
 * @param updatedBy               更新人账号标识，可为 {@code null}
 */
public record RequirementTemplate(
        Long id,
        long tenantId,
        Long projectId,
        String name,
        String description,
        RequirementType defaultType,
        String defaultPriority,
        Long defaultOwnerEmployeeId,
        Integer defaultDueOffsetDays,
        Map<Long, String> defaultCustomFields,
        boolean enabled,
        long version,
        Instant createdAt,
        String createdBy,
        Instant updatedAt,
        String updatedBy) {

    /** 模板名最大长度，与库层 {@code requirement_template.name varchar(128)} 一致。 */
    public static final int MAX_NAME_LENGTH = 128;

    /** 模板说明最大长度，与库层 {@code description varchar(2000)} 一致。 */
    public static final int MAX_DESCRIPTION_LENGTH = 2000;

    /** 截止偏移的上限（天），与库层 {@code ck_requirement_template_due_offset} 一致。 */
    public static final int MAX_DUE_OFFSET_DAYS = 365;

    /**
     * 构造模板并校验不变式。
     *
     * @throws NexoraException 必填字段缺失或取值越界
     */
    public RequirementTemplate {
        Objects.requireNonNull(name, "模板名不能为空");
        String trimmed = name.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_NAME_LENGTH) {
            // 契约里没有「模板名非法」这一项（REQUIREMENT_TEMPLATE_NAME_CONFLICT 是重名），
            // 用平台通用 400，与 M06 对「描述超长」的处理一致
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "模板名长度必须在 1.." + MAX_NAME_LENGTH + " 之间，实际：" + name.length());
        }
        name = trimmed;
        if (description != null && description.length() > MAX_DESCRIPTION_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "模板说明长度不能超过 " + MAX_DESCRIPTION_LENGTH
                            + "，实际：" + description.length());
        }
        if (tenantId <= 0) {
            throw new NexoraException(ErrorCode.TENANT_REQUIRED, "模板必须归属某个租户");
        }
        if (projectId != null && projectId <= 0) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "项目标识必须为正数：" + projectId);
        }
        if (defaultDueOffsetDays != null
                && (defaultDueOffsetDays < 0 || defaultDueOffsetDays > MAX_DUE_OFFSET_DAYS)) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "截止偏移必须在 0.." + MAX_DUE_OFFSET_DAYS + " 天之间，实际："
                            + defaultDueOffsetDays);
        }
        defaultCustomFields = defaultCustomFields == null
                ? Map.of() : Map.copyOf(defaultCustomFields);
    }

    /**
     * 新建模板（启用，版本 0）。
     *
     * @param tenantId                租户标识
     * @param projectId               项目归属，{@code null} = 租户级模板
     * @param name                    模板名
     * @param description             模板说明，可为 {@code null}
     * @param defaultType             默认类型，可为 {@code null}
     * @param defaultPriority         默认优先级，可为 {@code null}
     * @param defaultOwnerEmployeeId  默认负责人，可为 {@code null}
     * @param defaultDueOffsetDays    截止偏移，可为 {@code null}
     * @param defaultCustomFields     自定义字段默认值，可为 {@code null}
     * @param createdBy               创建人账号标识，可为 {@code null}
     * @return 新模板
     */
    public static RequirementTemplate create(
            long tenantId,
            Long projectId,
            String name,
            String description,
            RequirementType defaultType,
            String defaultPriority,
            Long defaultOwnerEmployeeId,
            Integer defaultDueOffsetDays,
            Map<Long, String> defaultCustomFields,
            String createdBy) {
        Instant now = Instant.now();
        return new RequirementTemplate(
                null, tenantId, projectId, name, description, defaultType, defaultPriority,
                defaultOwnerEmployeeId, defaultDueOffsetDays, defaultCustomFields, true, 0L,
                now, createdBy, now, createdBy);
    }

    /**
     * 更新模板内容（名称 / 说明 / 默认值）。
     *
     * <p><strong>不修改 {@code enabled}</strong>：启停是独立动作，与内容修改分开，
     * 避免「保存内容时顺手把停用的模板改回启用」。
     *
     * @param newName                 新名称
     * @param newDescription          新说明，可为 {@code null}
     * @param newDefaultType          新默认类型，可为 {@code null}
     * @param newDefaultPriority      新默认优先级，可为 {@code null}
     * @param newDefaultOwner         新默认负责人，可为 {@code null}
     * @param newDefaultDueOffsetDays 新截止偏移，可为 {@code null}
     * @param newDefaultCustomFields  新自定义字段默认值，可为 {@code null}
     * @param operator                操作人账号标识
     * @return 变更后的模板
     */
    public RequirementTemplate update(
            String newName,
            String newDescription,
            RequirementType newDefaultType,
            String newDefaultPriority,
            Long newDefaultOwner,
            Integer newDefaultDueOffsetDays,
            Map<Long, String> newDefaultCustomFields,
            String operator) {
        return new RequirementTemplate(
                id, tenantId, projectId, newName, newDescription, newDefaultType,
                newDefaultPriority, newDefaultOwner, newDefaultDueOffsetDays,
                newDefaultCustomFields, enabled, version, createdAt, createdBy,
                Instant.now(), operator);
    }

    /**
     * 启用 / 停用模板。
     *
     * @param newEnabled 目标启用状态
     * @param operator   操作人账号标识
     * @return 变更后的模板
     */
    public RequirementTemplate changeEnabled(boolean newEnabled, String operator) {
        return new RequirementTemplate(
                id, tenantId, projectId, name, description, defaultType, defaultPriority,
                defaultOwnerEmployeeId, defaultDueOffsetDays, defaultCustomFields, newEnabled,
                version, createdAt, createdBy, Instant.now(), operator);
    }

    /**
     * 是否为租户级模板（全租户可用）。
     *
     * @return 无项目返回 {@code true}
     */
    public boolean isTenantLevel() {
        return projectId == null;
    }

    /**
     * 是否对指定项目可用（项目级模板只对该项目可用，租户级模板对所有项目可用）。
     *
     * @param targetProjectId 目标项目标识
     * @return 可用返回 {@code true}
     */
    public boolean availableFor(Long targetProjectId) {
        return enabled && (projectId == null || projectId.equals(targetProjectId));
    }
}
