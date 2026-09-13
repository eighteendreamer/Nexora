package com.nexora.organization.domain;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * Nexora_Organization 模块错误码。
 *
 * <p>对应 {@code 04-api-contract.md} §1.3，并补充值对象构造校验所需的码。
 * 定义在本模块而非堆进 {@code Nexora_Core.ErrorCode}，避免平台通用错误码枚举
 * 被各业务模块持续污染（AGENTS.md：不把 Common / Utils 变成业务垃圾桶）。
 *
 * <p>平台级通用码（{@code CONFIRMATION_REQUIRED}、{@code MODULE_DISABLED}、
 * {@code VALIDATION_ERROR} 等）复用 {@link com.nexora.core.common.exception.ErrorCode}，
 * 本枚举不重复定义。
 */
public enum OrganizationErrorCode implements NexoraError {

    // ---------------------------------------------------------------- 企业

    /** 企业不存在。 */
    ORGANIZATION_NOT_FOUND("ORGANIZATION_NOT_FOUND", "企业不存在", HttpStatus.NOT_FOUND),

    /** 企业编码已被占用。 */
    ORGANIZATION_CODE_DUPLICATED(
            "ORGANIZATION_CODE_DUPLICATED", "企业编码已存在", HttpStatus.CONFLICT),

    /** 企业已停用，不可新增下级。 */
    ORGANIZATION_DISABLED("ORGANIZATION_DISABLED", "企业已停用，不可新增下级", HttpStatus.CONFLICT),

    /** 企业编码格式不合法。 */
    ORGANIZATION_CODE_INVALID("ORGANIZATION_CODE_INVALID", "企业编码格式不合法", HttpStatus.BAD_REQUEST),

    /** 企业名称不合法。 */
    ORGANIZATION_NAME_INVALID("ORGANIZATION_NAME_INVALID", "企业名称不合法", HttpStatus.BAD_REQUEST),

    // ---------------------------------------------------------------- 部门

    /** 部门不存在。 */
    DEPARTMENT_NOT_FOUND("DEPARTMENT_NOT_FOUND", "部门不存在", HttpStatus.NOT_FOUND),

    /** 部门编码已存在。 */
    DEPARTMENT_CODE_DUPLICATED("DEPARTMENT_CODE_DUPLICATED", "部门编码已存在", HttpStatus.CONFLICT),

    /** 不能把部门移动到自身或自身后代之下。 */
    DEPARTMENT_CYCLE("DEPARTMENT_CYCLE", "不能把部门移动到自身或自身后代之下", HttpStatus.CONFLICT),

    /** 部门存在下级，需先处理。 */
    DEPARTMENT_HAS_CHILDREN("DEPARTMENT_HAS_CHILDREN", "部门存在下级，需先处理", HttpStatus.CONFLICT),

    /** 部门下仍有在职员工。 */
    DEPARTMENT_NOT_EMPTY("DEPARTMENT_NOT_EMPTY", "部门下仍有在职员工", HttpStatus.CONFLICT),

    /** 部门负责人不是本部门员工。 */
    DEPARTMENT_LEADER_INVALID("DEPARTMENT_LEADER_INVALID", "部门负责人不是本部门员工", HttpStatus.BAD_REQUEST),

    /** 部门编码格式不合法。 */
    DEPARTMENT_CODE_INVALID("DEPARTMENT_CODE_INVALID", "部门编码格式不合法", HttpStatus.BAD_REQUEST),

    /** 部门名称不合法。 */
    DEPARTMENT_NAME_INVALID("DEPARTMENT_NAME_INVALID", "部门名称不合法", HttpStatus.BAD_REQUEST),

    /** 部门物化路径格式不合法或与上级不一致。 */
    DEPARTMENT_PATH_INVALID("DEPARTMENT_PATH_INVALID", "部门物化路径不合法", HttpStatus.BAD_REQUEST),

    // ---------------------------------------------------------------- 团队

    /** 团队不存在。 */
    TEAM_NOT_FOUND("TEAM_NOT_FOUND", "团队不存在", HttpStatus.NOT_FOUND),

    /** 团队编码已存在。 */
    TEAM_CODE_DUPLICATED("TEAM_CODE_DUPLICATED", "团队编码已存在", HttpStatus.CONFLICT),

    /** 团队编码格式不合法。 */
    TEAM_CODE_INVALID("TEAM_CODE_INVALID", "团队编码格式不合法", HttpStatus.BAD_REQUEST),

    /** 团队名称不合法。 */
    TEAM_NAME_INVALID("TEAM_NAME_INVALID", "团队名称不合法", HttpStatus.BAD_REQUEST),

    // ---------------------------------------------------------------- 岗位

    /** 岗位不存在。 */
    POSITION_NOT_FOUND("POSITION_NOT_FOUND", "岗位不存在", HttpStatus.NOT_FOUND),

    /** 岗位编码已存在。 */
    POSITION_CODE_DUPLICATED("POSITION_CODE_DUPLICATED", "岗位编码已存在", HttpStatus.CONFLICT),

    /** 岗位编码格式不合法。 */
    POSITION_CODE_INVALID("POSITION_CODE_INVALID", "岗位编码格式不合法", HttpStatus.BAD_REQUEST),

    /** 岗位名称不合法。 */
    POSITION_NAME_INVALID("POSITION_NAME_INVALID", "岗位名称不合法", HttpStatus.BAD_REQUEST),

    // ---------------------------------------------------------------- 员工

    /** 员工不存在。 */
    EMPLOYEE_NOT_FOUND("EMPLOYEE_NOT_FOUND", "员工不存在", HttpStatus.NOT_FOUND),

    /** 工号已存在。 */
    EMPLOYEE_NO_DUPLICATED("EMPLOYEE_NO_DUPLICATED", "工号已存在", HttpStatus.CONFLICT),

    /** 员工已离职，不可变更归属。 */
    EMPLOYEE_RESIGNED("EMPLOYEE_RESIGNED", "员工已离职，不可变更归属", HttpStatus.CONFLICT),

    /** 该员工已绑定账号。 */
    EMPLOYEE_ALREADY_BOUND("EMPLOYEE_ALREADY_BOUND", "该员工已绑定账号", HttpStatus.CONFLICT),

    /** 员工非在职状态。 */
    EMPLOYEE_NOT_ACTIVE("EMPLOYEE_NOT_ACTIVE", "员工非在职状态", HttpStatus.CONFLICT),

    /** 工号格式不合法。 */
    EMPLOYEE_NO_INVALID("EMPLOYEE_NO_INVALID", "工号格式不合法", HttpStatus.BAD_REQUEST),

    /** 员工姓名不合法。 */
    EMPLOYEE_NAME_INVALID("EMPLOYEE_NAME_INVALID", "员工姓名不合法", HttpStatus.BAD_REQUEST),

    /** 邮箱格式不合法。 */
    EMAIL_INVALID("EMAIL_INVALID", "邮箱格式不合法", HttpStatus.BAD_REQUEST),

    /** 手机号格式不合法。 */
    PHONE_INVALID("PHONE_INVALID", "手机号格式不合法", HttpStatus.BAD_REQUEST),

    /** 离职日期早于入职日期。 */
    EMPLOYEE_RESIGN_DATE_INVALID(
            "EMPLOYEE_RESIGN_DATE_INVALID", "离职日期不能早于入职日期", HttpStatus.BAD_REQUEST),

    /** 员工-部门关系已存在。 */
    EMPLOYEE_DEPARTMENT_DUPLICATED(
            "EMPLOYEE_DEPARTMENT_DUPLICATED", "该员工已属于此部门", HttpStatus.CONFLICT),

    /** 员工-团队关系已存在。 */
    EMPLOYEE_TEAM_DUPLICATED("EMPLOYEE_TEAM_DUPLICATED", "该员工已属于此团队", HttpStatus.CONFLICT),

    /** 员工-部门关系不存在。 */
    EMPLOYEE_DEPARTMENT_NOT_FOUND(
            "EMPLOYEE_DEPARTMENT_NOT_FOUND", "员工不属于该部门", HttpStatus.NOT_FOUND),

    /** 员工-团队关系不存在。 */
    EMPLOYEE_TEAM_NOT_FOUND("EMPLOYEE_TEAM_NOT_FOUND", "员工不属于该团队", HttpStatus.NOT_FOUND),

    // ---------------------------------------------------------------- 邀请

    /** 邀请不存在。 */
    INVITATION_NOT_FOUND("INVITATION_NOT_FOUND", "邀请不存在", HttpStatus.NOT_FOUND),

    /** 邀请已过期。 */
    INVITATION_EXPIRED("INVITATION_EXPIRED", "邀请已过期", HttpStatus.CONFLICT),

    /** 邀请已被接受。 */
    INVITATION_ALREADY_ACCEPTED("INVITATION_ALREADY_ACCEPTED", "邀请已被接受", HttpStatus.CONFLICT),

    /** 邀请已被撤销。 */
    INVITATION_REVOKED("INVITATION_REVOKED", "邀请已被撤销", HttpStatus.CONFLICT),

    // ---------------------------------------------------------------- 通用

    /** 当前状态不允许该操作。 */
    ILLEGAL_STATUS_TRANSITION(
            "ILLEGAL_STATUS_TRANSITION", "当前状态不允许该操作", HttpStatus.CONFLICT);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;

    OrganizationErrorCode(String code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }

    @Override
    public HttpStatus httpStatus() {
        return httpStatus;
    }
}
