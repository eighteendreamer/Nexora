package com.nexora.testcase.domain.model;

/**
 * 变更记录的分类（<strong>展示分类</strong>，不是领域语义）。
 *
 * <p>它由命令服务从 {@link ChangeSet} 里的 {@code fieldName} 映射而来
 * （与 M07 / M08 的 {@code ChangeType} 同名同义）：聚合本身<strong>只</strong>知道
 * 「哪个字段变了」。
 *
 * <table border="1">
 *   <caption>字段名 → 变更类型</caption>
 *   <tr><th>{@code ChangeSet} 里的字段</th><th>写入的 {@code change_type}</th></tr>
 *   <tr><td>{@code status}</td><td>{@code STATUS}</td></tr>
 *   <tr><td>{@code steps}</td><td>{@code STEPS}</td></tr>
 *   <tr><td>{@code testSuiteId}</td><td>{@code LINK}</td></tr>
 *   <tr><td>{@code requirementId} / {@code taskId} / {@code linkIds}</td>
 *       <td>{@code LINK}</td></tr>
 *   <tr><td>{@code tagIds}</td><td>{@code TAG}</td></tr>
 *   <tr><td>{@code versionNo}</td><td>{@code VERSION}</td></tr>
 *   <tr><td>创建</td><td>{@code CREATED}</td></tr>
 *   <tr><td>其它</td><td>{@code UPDATED}</td></tr>
 * </table>
 *
 * <p><strong>取值的完整清单必须与库层的
 * {@code ck_test_case_change_log_type} 逐字一致</strong>：
 * {@code CREATED} / {@code UPDATED} / {@code STATUS} / {@code STEPS} /
 * {@code LINK} / {@code TAG} / {@code VERSION}。
 * 两边不一致的后果是<strong>静默失败</strong>——领域层放行但库层拒绝。
 *
 * <p><strong>为什么不让聚合直接产生 {@code changeType}</strong>：它是前端的展示分类
 * （「历史」标签页按类型分组），分类规则放在<strong>一处</strong>（映射函数），
 * 避免每个聚合方法都要记得传对类型。
 */
public enum ChangeType {

    /** 创建（{@code field_name} 必须为空）。 */
    CREATED,

    /** 字段级变更（{@code field_name} 必填）。 */
    UPDATED,

    /** 状态流转（{@code field_name} 必须为空）。 */
    STATUS,

    /** 步骤整组替换（{@code field_name} 必须为空——「步骤」本身就是被改的东西）。 */
    STEPS,

    /** 外部链接变更（{@code field_name} 必须为空）。 */
    LINK,

    /** 标签集合变更（{@code field_name} 必须为空）。 */
    TAG,

    /** 生成新版本（{@code field_name} 必须为空）。 */
    VERSION;

    /**
     * 该类型是否携带 {@code field_name}。
     *
     * @return {@code UPDATED} 返回 {@code true}
     */
    public boolean carriesFieldName() {
        return this == UPDATED;
    }

    /**
     * 由字段名映射为变更类型（<strong>唯一的映射实现</strong>）。
     *
     * <p>{@code null} 或空字段名 → {@link #STATUS} 以外的最宽松默认值
     * {@link #UPDATED}（因为只有 {@code UPDATED} 允许无 {@code field_name}
     * 的字段级写入；其它类型都在映射表里显式给出）。
     *
     * @param fieldName 聚合字段名
     * @return 变更类型
     */
    public static ChangeType fromFieldName(String fieldName) {
        if (fieldName == null || fieldName.isBlank()) {
            return UPDATED;
        }
        return switch (fieldName) {
            case "status" -> STATUS;
            case "steps" -> STEPS;
            case "testSuiteId", "requirementId", "taskId", "linkIds" -> LINK;
            case "tagIds" -> TAG;
            case "versionNo" -> VERSION;
            default -> UPDATED;
        };
    }
}
