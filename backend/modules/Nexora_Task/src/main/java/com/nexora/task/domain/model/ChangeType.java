package com.nexora.task.domain.model;

/**
 * 变更记录的分类（<strong>展示分类</strong>，不是领域语义）。
 *
 * <p>它由命令服务从 {@link ChangeSet} 里的 {@code fieldName} 映射而来
 * （与 M07 的 {@code ChangeType} 同名同义）：聚合本身<strong>只</strong>知道
 * 「哪个字段变了」。
 *
 * <table border="1">
 *   <caption>字段名 → 变更类型</caption>
 *   <tr><th>{@code ChangeSet} 里的字段</th><th>写入的 {@code change_type}</th></tr>
 *   <tr><td>{@code status}</td><td>{@code STATUS}</td></tr>
 *   <tr><td>{@code parentId} / {@code path} / {@code depth}</td><td>{@code HIERARCHY}</td></tr>
 *   <tr><td>{@code projectId}</td><td>{@code LINK}</td></tr>
 *   <tr><td>其它</td><td>{@code FIELD}</td></tr>
 * </table>
 *
 * <p><strong>为什么不让聚合直接产生 {@code changeType}</strong>：它是前端的展示分类
 * （「历史」标签页按类型分组），分类规则放在<strong>一处</strong>（映射函数），
 * 避免每个聚合方法都要记得传对类型。
 *
 * <p>库层 {@code ck_task_change_log_field} 要求
 * {@code (change_type = 'FIELD') = (field_name IS NOT NULL)}：
 * 只有 {@code FIELD} 携带 {@code field_name}，其余三种<strong>必须没有</strong>
 * （「状态」本身就是被改的东西，再写一个 {@code field_name = 'status'} 是冗余）。
 */
public enum ChangeType {

    /** 字段级变更（{@code field_name} 必填）。 */
    FIELD,

    /** 状态流转（{@code field_name} 必须为空）。 */
    STATUS,

    /** 层级变更：移动任务（{@code field_name} 必须为空）。 */
    HIERARCHY,

    /** 关联变更：需求 / 标签关联（{@code field_name} 必须为空）。 */
    LINK;

    /**
     * 该类型是否携带 {@code field_name}。
     *
     * @return {@code FIELD} 返回 {@code true}
     */
    public boolean carriesFieldName() {
        return this == FIELD;
    }
}
