package com.nexora.organization.api;

/**
 * 部门只读快照。
 *
 * <p>只含标识与必要标量，不含领域实体（{@code 04-api-contract.md} §8）。
 * 带上 {@code path} 与 {@code level}：调用方常需要判断两个部门的层级关系，
 * 物化路径是判断该关系最省的依据，不必再回查本模块。
 *
 * @param id               部门标识
 * @param tenantId         所属租户标识
 * @param organizationId   所属企业标识
 * @param parentId         上级部门标识，根部门为 {@code null}
 * @param path             物化路径，形如 {@code /1/5/}
 * @param level            层级，根部门为 1
 * @param code             部门编码
 * @param name             部门名称
 * @param status           部门状态
 * @param leaderEmployeeId 负责人员工标识，可为 {@code null}
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record DepartmentSnapshot(
        long id,
        long tenantId,
        long organizationId,
        Long parentId,
        String path,
        int level,
        String code,
        String name,
        String status,
        Long leaderEmployeeId) {
}
