package com.nexora.iam.domain.model;

/**
 * 数据范围类型。
 *
 * <p>对应 {@code 02-domain-model.md} §9 与 {@code 05-permission-matrix.md} §5。
 * 数据范围<strong>不参与</strong>功能权限判定，而是由业务模块通过
 * {@code IamQueryFacade} 取到范围快照后自行拼查询条件——「哪些列是部门列」
 * 只有业务模块自己知道（{@code 01-module-design.md} §8.3）。
 *
 * <p>{@link #ordinal()} 的排列刻意从宽到窄，便于解析时取「最宽的范围」。
 */
public enum DataScopeType {

    /** 本租户全部数据，不附加额外条件。 */
    ALL,

    /** 指定企业（可多个）：{@code organization_id IN (...)}。 */
    ORGANIZATION,

    /** 指定部门及其子树：复用 M02 物化路径做前缀匹配。 */
    DEPARTMENT_AND_SUB,

    /** 仅指定部门。 */
    DEPARTMENT,

    /** 仅本人。 */
    SELF,

    /** 自定义表达式，第一阶段不实现解析（决策 D12）。 */
    CUSTOM;

    /**
     * 是否必须给出 {@code dataScopeValue}。
     *
     * @return 企业、部门、部门及子树返回 {@code true}
     */
    public boolean requiresValue() {
        return this == ORGANIZATION || this == DEPARTMENT || this == DEPARTMENT_AND_SUB;
    }
}
