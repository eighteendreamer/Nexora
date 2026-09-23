package com.nexora.task.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.Objects;

/**
 * 任务变更记录（<strong>只追加、不可变</strong>，照抄 M07 的
 * {@code RequirementChangeLog}）。
 *
 * <p>它与 M05 的审计记录同构：一旦写下就不再修改。因此：
 *
 * <table border="1">
 *   <caption>不可变的实现方式</caption>
 *   <tr><th>手段</th><th>说明</th></tr>
 *   <tr><td>没有 {@code updatedAt} / {@code updatedBy} 字段</td>
 *       <td>本表用 {@code changedAt} 作为唯一时间戳。「不可变表无 {@code updated_*}」
 *           这条例外在 M05 的 {@code audit_log} 上第一次适用，M07 第二次，
 *           这里第三次（{@code 03-database-design.md} §2.3）</td></tr>
 *   <tr><td>仓储接口<strong>不提供</strong> {@code update} / {@code delete}</td>
 *       <td><strong>用接口形状强制不可变</strong>，比「约定不要改」可靠</td></tr>
 * </table>
 *
 * <p><strong>与审计的区别</strong>：变更记录服务于<strong>业务用户</strong>
 * （任务详情页的「历史」标签），审计服务于<strong>安全与合规</strong>。两者都要。
 * 因此本表<strong>随任务物理删除而级联删除</strong>（{@code ON DELETE CASCADE}）——
 * 任务不存在了，没有页面能展示这些记录。而审计必须留存。
 *
 * <p><strong>值的脱敏纪律</strong>（{@code 02-domain-model.md} §7.3）：
 * {@code oldValue} / {@code newValue} <strong>不写</strong>任务描述正文、评论正文、
 * 自定义字段取值、附件 {@code storageKey}、任何凭据。正文的变更只记「变了」
 * （两个值都是 {@code null}）。
 *
 * @param id                 主键，未持久化时为 {@code null}
 * @param tenantId           租户标识
 * @param taskId             所属任务
 * @param changeType         变更分类
 * @param fieldName          字段名；{@code changeType = FIELD} 时必填，其它类型必须为空
 * @param oldValue           旧值（已脱敏），可为 {@code null}
 * @param newValue           新值（已脱敏），可为 {@code null}
 * @param operatorId         操作人<strong>账号标识</strong>（与 {@code created_by} 同空间）
 * @param operatorEmployeeId 操作人<strong>员工标识</strong>，可为 {@code null}
 * @param asRole             操作人身份名（{@link AsRole}）
 * @param changedAt          变更时间
 */
public record TaskChangeLog(
        Long id,
        long tenantId,
        long taskId,
        ChangeType changeType,
        String fieldName,
        String oldValue,
        String newValue,
        String operatorId,
        Long operatorEmployeeId,
        AsRole asRole,
        Instant changedAt) {

    /** 值的最大长度，与库层 {@code task_change_log.old_value varchar(512)} 一致。 */
    public static final int MAX_VALUE_LENGTH = 512;

    /**
     * 构造变更记录并校验不变式。
     *
     * <p><strong>{@code AsRole} 是枚举，因此「非法身份名」在编译期就被排除</strong>
     * （M07 用 {@code String} 时需要在运行时比对允许集合）。这里仍显式
     * {@code requireNonNull}，因为「漏传身份名」是一个真实的调用错误。
     *
     * @throws NexoraException 字段名与类型不匹配、操作人为空或值超长
     */
    public TaskChangeLog {
        Objects.requireNonNull(changeType, "变更分类不能为空");
        Objects.requireNonNull(asRole, "身份名不能为空");
        Objects.requireNonNull(changedAt, "变更时间不能为空");
        if (operatorId == null || operatorId.isBlank()) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "变更记录必须携带操作人账号标识");
        }
        if (changeType.carriesFieldName() != (fieldName != null)) {
            // 库层 ck_task_change_log_field 同一条规则（双向蕴含）
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "change_type=" + changeType + " 与 field_name=" + fieldName + " 不匹配");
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
     * @param taskId             所属任务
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
    public static TaskChangeLog append(
            long tenantId,
            long taskId,
            ChangeType changeType,
            String fieldName,
            String oldValue,
            String newValue,
            String operatorId,
            Long operatorEmployeeId,
            AsRole asRole,
            Instant changedAt) {
        return new TaskChangeLog(
                null, tenantId, taskId, changeType, fieldName, oldValue, newValue,
                operatorId, operatorEmployeeId, asRole, changedAt);
    }

    /**
     * 字段名 → 变更分类的<strong>唯一映射</strong>。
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
     *   <tr><td>{@code requirementIds} / {@code labelIds}</td><td>{@code LINK}</td></tr>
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
            case "requirementIds", "labelIds" -> ChangeType.LINK;
            default -> ChangeType.FIELD;
        };
    }
}
