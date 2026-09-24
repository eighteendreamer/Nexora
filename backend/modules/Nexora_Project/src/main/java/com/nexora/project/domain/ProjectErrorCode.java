package com.nexora.project.domain;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * Nexora_Project 模块错误码。
 *
 * <p>对应 {@code 04-api-contract.md} §1.3。定义在本模块而非堆进
 * {@code Nexora_Core.ErrorCode}，避免平台通用错误码枚举被各业务模块持续污染
 * （AGENTS.md：不把 Common 变成业务垃圾桶）。
 *
 * <p><strong>三条值得单独说明的取值</strong>：
 *
 * <table border="1">
 *   <caption>需要解释的错误码</caption>
 *   <tr><th>错误码</th><th>为什么这样定</th></tr>
 *   <tr>
 *     <td>{@code PROJECT_NOT_FOUND}</td>
 *     <td>它<strong>同时表示「不存在」与「不可见」</strong>（决策 D58）。返回 403
 *         等于确认「这个 id 存在」，攻击者可以用它枚举项目数量与 id 空间。
 *         因此详情不可见一律 404，错误文案不区分两种情况。</td>
 *   </tr>
 *   <tr>
 *     <td>{@code PROJECT_ARCHIVED}</td>
 *     <td>归档项目的写操作返回 <strong>409 而不是 403</strong>（决策 D83）：
 *         调用者确实有权限，只是对象状态不允许。返回 403 会让前端提示「权限不足」，
 *         把用户引去找管理员。</td>
 *   </tr>
 *   <tr>
 *     <td>{@code PROJECT_DATA_SCOPE_UNSUPPORTED}</td>
 *     <td>按 M03 的实现，{@code CUSTOM} 数据范围已被折叠为 {@code SELF}
 *         （fail-closed），因此本错误码<strong>当前不可达</strong>。
 *         保留它是<strong>防御</strong>：若 M03 将来实现 {@code CUSTOM} 的取值语义，
 *         M06 无需改动就能给出明确的拒绝，而不是静默按某种猜测处理。</td>
 *   </tr>
 * </table>
 */
public enum ProjectErrorCode implements NexoraError {

    /** 项目不存在，或不在当前用户的可见范围内（刻意不区分，见类注释）。 */
    PROJECT_NOT_FOUND("PROJECT_NOT_FOUND", "项目不存在或无权访问", HttpStatus.NOT_FOUND),

    /** 项目编码格式非法（须匹配 {@code ^[A-Z][A-Z0-9]{1,9}$}）。 */
    PROJECT_CODE_INVALID("PROJECT_CODE_INVALID", "项目编码格式非法", HttpStatus.BAD_REQUEST),

    /** 编码在本租户内已被占用。 */
    PROJECT_CODE_DUPLICATE("PROJECT_CODE_DUPLICATE", "项目编码已被占用", HttpStatus.CONFLICT),

    /** 项目名称空白或超长。 */
    PROJECT_NAME_INVALID("PROJECT_NAME_INVALID", "项目名称不合法", HttpStatus.BAD_REQUEST),

    /** 未指定归属企业（或企业标识非正数）。 */
    PROJECT_ORGANIZATION_REQUIRED(
            "PROJECT_ORGANIZATION_REQUIRED", "必须指定项目归属企业", HttpStatus.BAD_REQUEST),

    /** 归属企业不存在或不属于本租户。 */
    PROJECT_ORGANIZATION_NOT_FOUND(
            "PROJECT_ORGANIZATION_NOT_FOUND", "归属企业不存在", HttpStatus.NOT_FOUND),

    /** 归属企业已停用，不可在其下创建项目。 */
    PROJECT_ORGANIZATION_DISABLED(
            "PROJECT_ORGANIZATION_DISABLED", "归属企业已停用", HttpStatus.CONFLICT),

    /** 依赖降级：组织模块不可用，无法校验企业 / 员工。 */
    PROJECT_ORGANIZATION_UNAVAILABLE(
            "PROJECT_ORGANIZATION_UNAVAILABLE", "组织模块不可用，暂时无法完成该操作",
            HttpStatus.SERVICE_UNAVAILABLE),

    /** 项目已归档，内容只读。 */
    PROJECT_ARCHIVED("PROJECT_ARCHIVED", "项目已归档，内容只读", HttpStatus.CONFLICT),

    /** 项目未归档，无法执行恢复。 */
    PROJECT_NOT_ARCHIVED("PROJECT_NOT_ARCHIVED", "项目未归档，无法恢复", HttpStatus.CONFLICT),

    /** 乐观锁冲突（{@code version} 不匹配）。 */
    PROJECT_CONCURRENT_MODIFICATION(
            "PROJECT_CONCURRENT_MODIFICATION", "项目已被他人修改，请刷新后重试", HttpStatus.CONFLICT),

    /** 指定的负责人不存在或不在该项目成员中。 */
    PROJECT_LEAD_NOT_FOUND(
            "PROJECT_LEAD_NOT_FOUND", "指定的负责人不在项目成员中", HttpStatus.NOT_FOUND),

    /** 项目成员不存在（或已 {@code INACTIVE}，不参与角色变更）。 */
    PROJECT_MEMBER_NOT_FOUND("PROJECT_MEMBER_NOT_FOUND", "项目成员不存在", HttpStatus.NOT_FOUND),

    /** 该员工已是项目成员。 */
    PROJECT_MEMBER_DUPLICATE("PROJECT_MEMBER_DUPLICATE", "该员工已是项目成员", HttpStatus.CONFLICT),

    /** 员工不存在或不属于本租户。 */
    PROJECT_MEMBER_EMPLOYEE_NOT_FOUND(
            "PROJECT_MEMBER_EMPLOYEE_NOT_FOUND", "员工不存在", HttpStatus.NOT_FOUND),

    /**
     * 员工当前状态不可加入项目（待入职 / 已离职 / 已禁用）。
     *
     * <p>抛出时由 {@code ProjectAccessGuard} 用员工的具体状态覆盖本条默认文案
     * （决策 O-22）：默认文案只是兜底，不能把「待入职」误说成「已离职或已禁用」。
     */
    PROJECT_MEMBER_EMPLOYEE_INACTIVE(
            "PROJECT_MEMBER_EMPLOYEE_INACTIVE",
            "员工当前状态不可加入项目（待入职 / 已离职 / 已禁用）",
            HttpStatus.CONFLICT),

    /** 成员数已达上限（默认 500，可配置）。 */
    PROJECT_MEMBER_LIMIT_EXCEEDED(
            "PROJECT_MEMBER_LIMIT_EXCEEDED", "项目成员数已达上限", HttpStatus.BAD_REQUEST),

    /** 不能移除或降级项目最后一个负责人。 */
    PROJECT_LAST_OWNER_REMOVAL(
            "PROJECT_LAST_OWNER_REMOVAL", "不能移除或降级项目最后一个负责人", HttpStatus.CONFLICT),

    /** 项目内角色不足（如 {@code VIEWER} 尝试写）。 */
    PROJECT_ROLE_INSUFFICIENT(
            "PROJECT_ROLE_INSUFFICIENT", "项目内角色不足", HttpStatus.FORBIDDEN),

    /** 迭代不存在。 */
    PROJECT_CYCLE_NOT_FOUND("PROJECT_CYCLE_NOT_FOUND", "迭代不存在", HttpStatus.NOT_FOUND),

    /** 迭代状态不允许该操作（如已有 {@code ACTIVE} 迭代时再激活）。 */
    PROJECT_CYCLE_STATE_INVALID(
            "PROJECT_CYCLE_STATE_INVALID", "迭代状态不允许该操作", HttpStatus.CONFLICT),

    /** 迭代起止日期非法（{@code start > end}）。 */
    PROJECT_CYCLE_DATE_INVALID(
            "PROJECT_CYCLE_DATE_INVALID", "迭代起止日期非法", HttpStatus.BAD_REQUEST),

    /** 里程碑不存在。 */
    PROJECT_MILESTONE_NOT_FOUND(
            "PROJECT_MILESTONE_NOT_FOUND", "里程碑不存在", HttpStatus.NOT_FOUND),

    /** 标签不存在。 */
    PROJECT_LABEL_NOT_FOUND("PROJECT_LABEL_NOT_FOUND", "标签不存在", HttpStatus.NOT_FOUND),

    /** 标签编码在该项目内已存在。 */
    PROJECT_LABEL_CODE_DUPLICATE(
            "PROJECT_LABEL_CODE_DUPLICATE", "标签编码在该项目内已存在", HttpStatus.CONFLICT),

    /** 标签颜色格式非法。 */
    PROJECT_LABEL_COLOR_INVALID(
            "PROJECT_LABEL_COLOR_INVALID", "标签颜色格式非法", HttpStatus.BAD_REQUEST),

    /** 视图不存在，或为他人私有视图（不泄露存在性）。 */
    PROJECT_VIEW_NOT_FOUND("PROJECT_VIEW_NOT_FOUND", "视图不存在", HttpStatus.NOT_FOUND),

    /** 视图数已达上限（默认 100）。 */
    PROJECT_VIEW_LIMIT_EXCEEDED(
            "PROJECT_VIEW_LIMIT_EXCEEDED", "项目视图数已达上限", HttpStatus.BAD_REQUEST),

    /** 视图布局不在枚举内。 */
    PROJECT_VIEW_LAYOUT_INVALID(
            "PROJECT_VIEW_LAYOUT_INVALID", "视图布局非法", HttpStatus.BAD_REQUEST),

    /** 视图筛选条件不是合法 JSON 或超长。 */
    PROJECT_VIEW_FILTER_INVALID(
            "PROJECT_VIEW_FILTER_INVALID", "视图筛选条件非法", HttpStatus.BAD_REQUEST),

    /** 自定义字段定义不存在（或不属于 {@code entityType = project}）。 */
    PROJECT_CUSTOM_FIELD_UNKNOWN(
            "PROJECT_CUSTOM_FIELD_UNKNOWN", "自定义字段不存在", HttpStatus.BAD_REQUEST),

    /** 该自定义字段已停用。 */
    PROJECT_CUSTOM_FIELD_DISABLED(
            "PROJECT_CUSTOM_FIELD_DISABLED", "自定义字段已停用", HttpStatus.BAD_REQUEST),

    /** 必填自定义字段未提供取值。 */
    PROJECT_CUSTOM_FIELD_REQUIRED_MISSING(
            "PROJECT_CUSTOM_FIELD_REQUIRED_MISSING", "必填自定义字段未提供取值",
            HttpStatus.BAD_REQUEST),

    /** 自定义字段取值与类型不符。 */
    PROJECT_CUSTOM_FIELD_TYPE_MISMATCH(
            "PROJECT_CUSTOM_FIELD_TYPE_MISMATCH", "自定义字段取值与类型不符",
            HttpStatus.BAD_REQUEST),

    /** {@code user} / {@code department} / {@code project} 类型的引用无效。 */
    PROJECT_CUSTOM_FIELD_REFERENCE_INVALID(
            "PROJECT_CUSTOM_FIELD_REFERENCE_INVALID", "自定义字段引用的对象无效",
            HttpStatus.BAD_REQUEST),

    /** 字段类型依赖尚未交付的模块（如 {@code server} → M10）。 */
    PROJECT_CUSTOM_FIELD_UNSUPPORTED_TYPE(
            "PROJECT_CUSTOM_FIELD_UNSUPPORTED_TYPE", "该字段类型依赖尚未交付的模块",
            HttpStatus.BAD_REQUEST),

    /** 取值命中凭据形态，拒绝写入。 */
    PROJECT_CUSTOM_FIELD_SENSITIVE_VALUE(
            "PROJECT_CUSTOM_FIELD_SENSITIVE_VALUE", "自定义字段取值疑似凭据，拒绝写入",
            HttpStatus.BAD_REQUEST),

    /** 文档链接不存在。 */
    PROJECT_DOC_LINK_NOT_FOUND(
            "PROJECT_DOC_LINK_NOT_FOUND", "文档链接不存在", HttpStatus.NOT_FOUND),

    /** URL 非法（须 {@code http} / {@code https} 绝对地址）。 */
    PROJECT_DOC_LINK_URL_INVALID(
            "PROJECT_DOC_LINK_URL_INVALID", "文档链接地址非法", HttpStatus.BAD_REQUEST),

    /** 文档链接数已达上限（默认 50）。 */
    PROJECT_DOC_LINK_LIMIT_EXCEEDED(
            "PROJECT_DOC_LINK_LIMIT_EXCEEDED", "项目文档链接数已达上限", HttpStatus.BAD_REQUEST),

    /** 数据范围类型 {@code CUSTOM} 第一阶段不支持（当前不可达，见类注释）。 */
    PROJECT_DATA_SCOPE_UNSUPPORTED(
            "PROJECT_DATA_SCOPE_UNSUPPORTED", "当前数据范围类型不受支持", HttpStatus.FORBIDDEN),

    /** 依赖模块不可用（通用降级码）。 */
    PROJECT_DEPENDENCY_UNAVAILABLE(
            "PROJECT_DEPENDENCY_UNAVAILABLE", "依赖模块不可用，暂时无法完成该操作",
            HttpStatus.SERVICE_UNAVAILABLE);

    // 刻意不在这里定义 PROJECT_API_DEPENDENCY_MISSING：它的触发者是跨模块调用方
    // （M07/M08/M09），属于对外契约，定义在 com.nexora.project.api.ProjectApiErrorCode。
    // 两个枚举分开的理由见 ProjectApiErrorCode 的类注释。

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;

    ProjectErrorCode(String code, String message, HttpStatus httpStatus) {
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
