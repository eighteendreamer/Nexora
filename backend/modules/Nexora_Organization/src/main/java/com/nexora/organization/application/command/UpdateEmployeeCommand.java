package com.nexora.organization.application.command;

/**
 * 修改员工档案命令。工号不可修改，故不在此列。
 *
 * <p>字段为 {@code null} 表示不修改该字段。
 *
 * @param name       新姓名，可为 {@code null}
 * @param email      新邮箱，可为 {@code null}
 * @param phone      新手机号，可为 {@code null}
 * @param positionId 新岗位标识，可为 {@code null}
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record UpdateEmployeeCommand(
        String name,
        String email,
        String phone,
        Long positionId,
        String employmentType,
        String workLocation,
        Long managerEmployeeId,
        Boolean clearManager,
        String userId,
        Boolean clearUser) {

    /** 兼容旧 4 参构造。 */
    public UpdateEmployeeCommand(String name, String email, String phone, Long positionId) {
        this(name, email, phone, positionId, null, null, null, null, null, null);
    }

    /** 兼容旧 8 参构造。 */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public UpdateEmployeeCommand(
            String name,
            String email,
            String phone,
            Long positionId,
            String employmentType,
            String workLocation,
            Long managerEmployeeId,
            Boolean clearManager) {
        this(name, email, phone, positionId, employmentType, workLocation, managerEmployeeId,
                clearManager, null, null);
    }
}
