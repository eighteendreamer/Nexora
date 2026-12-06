package com.nexora.organization.application.command;

/**
 * 创建员工档案命令。创建后状态为 {@code PENDING}（待入职）。
 *
 * @param employeeNo 工号，租户内唯一
 * @param name       姓名
 * @param email      邮箱，可为 {@code null}
 * @param phone      手机号，可为 {@code null}
 * @param positionId 岗位标识，可为 {@code null}
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record CreateEmployeeCommand(
        String employeeNo,
        String name,
        String email,
        String phone,
        Long positionId,
        String employmentType,
        String workLocation,
        Long managerEmployeeId) {

    /** 兼容旧 5 参构造。 */
    public CreateEmployeeCommand(
            String employeeNo, String name, String email, String phone, Long positionId) {
        this(employeeNo, name, email, phone, positionId, null, null, null);
    }
}
