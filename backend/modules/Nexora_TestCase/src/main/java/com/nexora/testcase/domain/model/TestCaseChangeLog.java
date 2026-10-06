package com.nexora.testcase.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.Objects;

/**
 * 用例变更记录（<strong>只追加、不可变</strong>）。
 *
 * <p>依据 {@code 02-domain-model.md} §7.3 的脱敏纪律与
 * {@code 03-database-design.md} §6。
 *
 * <p><strong>不可变由「表的形状」强制</strong>：本类
 * <strong>没有 {@code updatedAt} / {@code updatedBy}</strong>，
 * 也<strong>没有任何修改方法</strong>。逐字照抄 M07 的
 * {@code requirement_change_log}、M08 的 {@code task_change_log}。
 *
 * <p><strong>脱敏纪律</strong>（{@code 02-domain-model.md} §7.3）：
 * {@code oldValue} / {@code newValue} <strong>不写用例正文</strong>
 * （描述 / 前置条件 / 预期结果，可能各 20000 字符，写进 {@code varchar(1000)}
 * 会被截断，截断后的「旧值」比没有更误导），
 * 也不写步骤内容、附件 {@code storageKey}、版本 {@code snapshot}。
 * 这些字段只记「它变了」这个事实（如 {@code "3 步"} / {@code "5 步"}）。
 *
 * <p><strong>{@code changeType} 与 {@code fieldName} 的搭配规则</strong>
 * （由 {@link ChangeType#carriesFieldName()} 唯一决定）：
 *
 * <table border="1">
 *   <caption>fieldName 的必填性</caption>
 *   <tr><th>{@code changeType}</th><th>{@code fieldName}</th></tr>
 *   <tr><td>{@code UPDATED}</td><td><strong>必填</strong></td></tr>
 *   <tr><td>其余 6 种</td><td><strong>必须为空</strong></td></tr>
 * </table>
 */
public class TestCaseChangeLog {

    /** 字段名上限（与库层 {@code varchar(64)} 一致）。 */
    public static final int MAX_FIELD_NAME_LENGTH = 64;

    /** 旧值 / 新值上限（与库层 {@code varchar(1000)} 一致）。 */
    public static final int MAX_VALUE_LENGTH = 1000;

    private final Long id;
    private final long tenantId;
    private final long testCaseId;
    private final ChangeType changeType;
    private final String fieldName;
    private final String oldValue;
    private final String newValue;
    private final Instant createdAt;
    private final String createdBy;

    private TestCaseChangeLog(
            Long id,
            long tenantId,
            long testCaseId,
            ChangeType changeType,
            String fieldName,
            String oldValue,
            String newValue,
            Instant createdAt,
            String createdBy) {
        this.id = id;
        this.tenantId = tenantId;
        this.testCaseId = testCaseId;
        this.changeType = changeType;
        this.fieldName = fieldName;
        this.oldValue = oldValue;
        this.newValue = newValue;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
    }

    /**
     * 追加一条变更记录（<strong>唯一的创建入口，也是本聚合唯一的写操作</strong>）。
     *
     * @param tenantId   租户标识
     * @param testCaseId 所属用例
     * @param changeType 变更分类
     * @param fieldName  字段名（{@code changeType} 为 {@code UPDATED} 时必填，其余必须为空）
     * @param oldValue   旧值（<strong>已脱敏</strong>），可空
     * @param newValue   新值（<strong>已脱敏</strong>），可空
     * @param operator   操作人账号标识
     * @param now        当前时间
     * @return 新变更记录
     */
    public static TestCaseChangeLog append(
            long tenantId,
            long testCaseId,
            ChangeType changeType,
            String fieldName,
            String oldValue,
            String newValue,
            String operator,
            Instant now) {
        if (tenantId <= 0 || testCaseId <= 0) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "变更记录必须归属某个租户与用例：tenantId=" + tenantId
                            + "、testCaseId=" + testCaseId);
        }
        Objects.requireNonNull(changeType, "变更分类不能为空");
        Objects.requireNonNull(now, "当前时间不能为空");

        String normalizedField = normalizeFieldName(fieldName);
        if (changeType.carriesFieldName()) {
            if (normalizedField == null) {
                throw new NexoraException(
                        ErrorCode.BAD_REQUEST,
                        "变更分类 " + changeType + " 必须携带字段名");
            }
        } else if (normalizedField != null) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "变更分类 " + changeType + " 不应携带字段名：fieldName=" + normalizedField);
        }

        return new TestCaseChangeLog(
                null, tenantId, testCaseId, changeType, normalizedField,
                truncate(oldValue), truncate(newValue), now, operator);
    }

    /**
     * 从持久化层重建（<strong>不做业务校验</strong>，数据已被库层约束过）。
     *
     * @return 重建的变更记录
     */
    @SuppressWarnings("ParameterNumber")
    public static TestCaseChangeLog restore(
            Long id, long tenantId, long testCaseId, ChangeType changeType, String fieldName,
            String oldValue, String newValue, Instant createdAt, String createdBy) {
        return new TestCaseChangeLog(id, tenantId, testCaseId, changeType, fieldName,
                oldValue, newValue, createdAt, createdBy);
    }

    // ── 校验辅助 ────────────────────────────────────────────────

    private static String normalizeFieldName(String fieldName) {
        if (fieldName == null) {
            return null;
        }
        String trimmed = fieldName.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_FIELD_NAME_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "字段名不能超过 " + MAX_FIELD_NAME_LENGTH + " 个字符");
        }
        return trimmed;
    }

    /**
     * 截断超长值。
     *
     * <p><strong>这里选择截断而不是拒绝</strong>：变更记录是
     * <strong>旁路信息</strong>——它记不下不该导致主流程失败。
     * 而脱敏纪律已经保证「正文不会进这里」，因此触发截断的只可能是
     * 一个异常长的字段名或标识，此时留下前 1000 字符比让整个命令失败更有价值。
     *
     * <p>⚠️ 但截断<strong>必须可见</strong>：末尾追加 {@code "…"}，
     * 否则读记录的人会以为那就是完整值。
     *
     * @param value 原值
     * @return 截断后的值
     */
    private static String truncate(String value) {
        if (value == null || value.length() <= MAX_VALUE_LENGTH) {
            return value;
        }
        return value.substring(0, MAX_VALUE_LENGTH - 1) + "…";
    }

    // ── 访问器（**无 setter、无任何修改方法**：不可变由类型强制） ──

    /** @return 主键，新建时为 {@code null} */
    public Long id() {
        return id;
    }

    /** @return 租户标识 */
    public long tenantId() {
        return tenantId;
    }

    /** @return 所属用例 */
    public long testCaseId() {
        return testCaseId;
    }

    /** @return 变更分类 */
    public ChangeType changeType() {
        return changeType;
    }

    /** @return 字段名；{@code changeType} 不是 {@code UPDATED} 时为 {@code null} */
    public String fieldName() {
        return fieldName;
    }

    /** @return 旧值（已脱敏），可空 */
    public String oldValue() {
        return oldValue;
    }

    /** @return 新值（已脱敏），可空 */
    public String newValue() {
        return newValue;
    }

    /** @return 创建时间 */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return 创建人 */
    public String createdBy() {
        return createdBy;
    }
}
