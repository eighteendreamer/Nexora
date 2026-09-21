package com.nexora.requirement.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;

/**
 * 需求变更记录（<strong>只追加、不可变</strong>）。
 *
 * <p>它与 M05 的审计记录同构：一旦写下就不再修改。因此：
 *
 * <table border="1">
 *   <caption>不可变的实现方式</caption>
 *   <tr><th>手段</th><th>说明</th></tr>
 *   <tr><td>没有 {@code updatedAt} / {@code updatedBy} 字段</td>
 *       <td>本表用 {@code changedAt} 作为唯一时间戳。这与 M05 的 {@code audit_log} 同一处理
 *           ——「不可变表无 {@code updated_*}」这条例外在 M07 第二次适用</td></tr>
 *   <tr><td>仓储接口<strong>不提供</strong> {@code update} / {@code delete}</td>
 *       <td><strong>用接口形状强制不可变</strong>，与 M05 的 {@code AuditLogRepository}
 *           同一做法。这比「约定不要改」可靠</td></tr>
 * </table>
 *
 * <p><strong>与审计的区别</strong>（{@code 01-module-design.md} §4.6.1）：
 * 变更记录服务于<strong>业务用户</strong>（需求详情页的「历史」标签），
 * 审计服务于<strong>安全与合规</strong>。两者都要，不能只做一样。
 * 因此本表<strong>随需求物理删除而级联删除</strong>（{@code ON DELETE CASCADE}，决策 D34）——
 * 需求不存在了，没有页面能展示这些记录。而审计必须留存。
 *
 * <p><strong>值的脱敏纪律</strong>（{@code 01-module-design.md} §4.6.2）：
 * {@code oldValue} / {@code newValue} <strong>不写</strong>需求正文与自定义字段取值
 * （正文可能几千字，写进 {@code varchar(512)} 会被截断，截断后的「旧值」比没有更误导）。
 * 正文与驳回 / 取消理由的变更只记「变了」（两个值都是 {@code null}）。
 *
 * @param id                 主键，未持久化时为 {@code null}
 * @param tenantId           租户标识
 * @param requirementId      所属需求
 * @param changeType         变更分类
 * @param fieldName          字段名；{@code changeType = FIELD} 时必填，其它类型必须为空
 * @param oldValue           旧值（已脱敏），可为 {@code null}
 * @param newValue           新值（已脱敏），可为 {@code null}
 * @param operatorId         操作人<strong>账号标识</strong>（与 {@code created_by} 同空间）
 * @param operatorEmployeeId 操作人<strong>员工标识</strong>，可为 {@code null}
 * @param asRole             操作人身份名（{@code OWNER} / {@code MEMBER} / {@code VIEWER} /
 *                           {@code GOVERNOR} / {@code SYSTEM}）
 * @param changedAt          变更时间
 */
public record RequirementChangeLog(
        Long id,
        long tenantId,
        long requirementId,
        ChangeType changeType,
        String fieldName,
        String oldValue,
        String newValue,
        String operatorId,
        Long operatorEmployeeId,
        String asRole,
        Instant changedAt) {

    /** 值的最大长度，与库层 {@code requirement_change_log.old_value varchar(512)} 一致。 */
    public static final int MAX_VALUE_LENGTH = 512;

    /**
     * 库层 {@code ck_requirement_change_log_as_role} 允许的身份名集合。
     *
     * <p><strong>注意它不含 {@code NONE}</strong>：{@code RequirementActor.auditRoleName()}
     * 对「非成员且非治理者」返回 {@code NONE}，而写路径要求 ≥ {@code MEMBER} 或治理者，
     * 因此 {@code NONE} 不应出现在变更记录里。若出现，说明某个写路径绕过了
     * {@code RequirementAccessPolicy}——此处<strong>直接拒绝</strong>，
     * 让它以清晰的错误暴露，而不是撞上库层 CHECK 后报「约束违反」。
     */
    private static final Set<String> ALLOWED_ROLES =
            Set.of("OWNER", "MEMBER", "VIEWER", "GOVERNOR", "SYSTEM");

    /**
     * 构造变更记录并校验不变式。
     *
     * @throws NexoraException 字段名与类型不匹配、操作人为空或身份名非法
     */
    public RequirementChangeLog {
        Objects.requireNonNull(changeType, "变更分类不能为空");
        Objects.requireNonNull(changedAt, "变更时间不能为空");
        if (operatorId == null || operatorId.isBlank()) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "变更记录必须携带操作人账号标识");
        }
        if (changeType.carriesFieldName() != (fieldName != null)) {
            // 库层 ck_requirement_change_log_field 同一条规则（双向蕴含）
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "change_type=" + changeType + " 与 field_name=" + fieldName + " 不匹配");
        }
        if (!ALLOWED_ROLES.contains(asRole)) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "非法的身份名 as_role=" + asRole);
        }
        if (oldValue != null && oldValue.length() > MAX_VALUE_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "变更记录的旧值长度不能超过 " + MAX_VALUE_LENGTH + "，实际：" + oldValue.length());
        }
        if (newValue != null && newValue.length() > MAX_VALUE_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "变更记录的新值长度不能超过 " + MAX_VALUE_LENGTH + "，实际：" + newValue.length());
        }
    }

    /**
     * 追加一条变更记录。
     *
     * @param tenantId           租户标识
     * @param requirementId      所属需求
     * @param changeType         变更分类
     * @param fieldName          字段名
     * @param oldValue           旧值（已脱敏），可为 {@code null}
     * @param newValue           新值（已脱敏），可为 {@code null}
     * @param operatorId         操作人账号标识
     * @param operatorEmployeeId 操作人员工标识，可为 {@code null}
     * @param asRole             身份名
     * @param changedAt          变更时间
     * @return 新的变更记录
     */
    public static RequirementChangeLog append(
            long tenantId,
            long requirementId,
            ChangeType changeType,
            String fieldName,
            String oldValue,
            String newValue,
            String operatorId,
            Long operatorEmployeeId,
            String asRole,
            Instant changedAt) {
        return new RequirementChangeLog(
                null, tenantId, requirementId, changeType, fieldName, oldValue, newValue,
                operatorId, operatorEmployeeId, asRole, changedAt);
    }

    /**
     * 字段名 → 变更分类的<strong>唯一映射</strong>（决策 D36）。
     *
     * <p>{@code changeType} 是<strong>展示分类</strong>（前端「历史」标签页按类型分组），
     * 而不是领域语义——聚合只知道「哪个字段变了」。把映射收在一处，
     * 避免每个命令服务各自判断而漂移。
     *
     * <table border="1">
     *   <caption>映射规则</caption>
     *   <tr><th>{@code ChangeSet} 里的字段</th><th>写入的 {@code change_type}</th></tr>
     *   <tr><td>{@code status}</td><td>{@code STATUS}</td></tr>
     *   <tr><td>{@code parentId} / {@code path} / {@code depth}</td><td>{@code HIERARCHY}</td></tr>
     *   <tr><td>{@code projectId}</td><td>{@code LINK}</td></tr>
     *   <tr><td>其它</td><td>{@code FIELD}</td></tr>
     * </table>
     *
     * @param fieldName 字段名
     * @return 变更分类
     */
    public static ChangeType changeTypeOf(String fieldName) {
        Objects.requireNonNull(fieldName, "字段名不能为空");
        return switch (fieldName) {
            case "status" -> ChangeType.STATUS;
            case "parentId", "path", "depth" -> ChangeType.HIERARCHY;
            case "projectId" -> ChangeType.LINK;
            default -> ChangeType.FIELD;
        };
    }
}
