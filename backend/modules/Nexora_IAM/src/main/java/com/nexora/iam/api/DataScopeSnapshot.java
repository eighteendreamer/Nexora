package com.nexora.iam.api;

import java.util.List;

/**
 * 数据范围只读快照。
 *
 * <p>业务模块取到本快照后<strong>自行拼查询条件</strong>——
 * 「哪些列是部门列」只有业务模块自己知道，让 IAM 生成 SQL 会迫使它了解
 * 所有业务表结构（{@code 01-module-design.md} §8.3）。
 *
 * @param dataScopeType   范围类型：ALL / ORGANIZATION / DEPARTMENT_AND_SUB /
 *                        DEPARTMENT / SELF / CUSTOM
 * @param organizationIds 企业标识列表，非企业范围时为空
 * @param departmentIds   部门标识列表（部门及子树时已展开）
 * @param selfUserId      本人用户标识，仅 {@code SELF} 有值
 */
public record DataScopeSnapshot(
        String dataScopeType,
        List<Long> organizationIds,
        List<Long> departmentIds,
        Long selfUserId) {

    public DataScopeSnapshot {
        organizationIds = organizationIds == null ? List.of() : List.copyOf(organizationIds);
        departmentIds = departmentIds == null ? List.of() : List.copyOf(departmentIds);
    }
}
