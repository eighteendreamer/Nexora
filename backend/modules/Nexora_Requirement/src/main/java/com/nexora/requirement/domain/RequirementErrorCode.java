package com.nexora.requirement.domain;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * Nexora_Requirement 模块错误码。
 *
 * <p>对应 {@code 04-api-contract.md} §2.2 的全量清单。定义在本模块而非堆进
 * {@code Nexora_Core.ErrorCode}，避免平台通用错误码枚举被各业务模块持续污染
 * （AGENTS.md：不把 Common 变成业务垃圾桶）。
 *
 * <p><strong>四条值得单独说明的取值</strong>：
 *
 * <table border="1">
 *   <caption>需要解释的错误码</caption>
 *   <tr><th>错误码</th><th>为什么这样定</th></tr>
 *   <tr>
 *     <td>{@code REQUIREMENT_NOT_FOUND}</td>
 *     <td>它<strong>同时表示「不存在」与「不可见」</strong>（与 M06 的 D58 同构）。
 *         返回 403 等于确认「这个 id 存在」，攻击者可以用它枚举需求数量与 id 空间。
 *         因此详情不可见一律 404，错误文案不区分两种情况。</td>
 *   </tr>
 *   <tr>
 *     <td>{@code REQUIREMENT_STATUS_TRANSITION_INVALID}</td>
 *     <td>状态机是<strong>先校验后副作用</strong>的落点：任何不在
 *         {@code 02-domain-model.md} §3.2 流转表里的组合都返回 409。
 *         它是 409 而不是 400——调用者确实有权限，只是对象状态不允许。</td>
 *   </tr>
 *   <tr>
 *     <td>{@code REQUIREMENT_PATH_INVALID}</td>
 *     <td>500 而不是 400：物化路径<strong>由后端生成</strong>，用户无法触发。
 *         若它出现，说明代码写错了，不是用户输入问题。</td>
 *   </tr>
 *   <tr>
 *     <td>{@code REQUIREMENT_DATA_SCOPE_UNSUPPORTED}</td>
 *     <td>按 M03 的实现，{@code CUSTOM} 数据范围已被折叠为 {@code SELF}
 *         （fail-closed），因此本错误码<strong>当前不可达</strong>。
 *         保留它是<strong>防御</strong>：若 M03 将来实现 {@code CUSTOM} 的取值语义，
 *         M07 无需改动就能给出明确的拒绝，而不是静默按某种猜测处理。</td>
 *   </tr>
 * </table>
 *
 * <p><strong>本枚举不含 api 层的错误码</strong>：{@code API_DEPENDENCY_MISSING}
 * 的触发者是跨模块调用方（M08 / M09），属对外契约，定义在
 * {@code com.nexora.requirement.api.RequirementApiErrorCode}。两个枚举分开的理由：
 * domain 的错误码是<strong>给用户看的</strong>（可读 message + 4xx/5xx），
 * api 的错误码是<strong>给调用方开发者看的</strong>（参数写错是编程错误，500 合适）。
 */
public enum RequirementErrorCode implements NexoraError {

    /** 需求不存在，或不在当前用户的可见范围内（刻意不区分，见类注释）。 */
    REQUIREMENT_NOT_FOUND("REQUIREMENT_NOT_FOUND", "需求不存在或你没有访问权限",
            HttpStatus.NOT_FOUND),

    /** 项目不存在，或不在当前用户的可见范围内。 */
    REQUIREMENT_PROJECT_NOT_FOUND("REQUIREMENT_PROJECT_NOT_FOUND", "项目不存在或你没有访问权限",
            HttpStatus.NOT_FOUND),

    /** 提交前必须关联项目（没有项目的需求提交后除了创建者没人看得见，评审无法进行）。 */
    REQUIREMENT_PROJECT_REQUIRED("REQUIREMENT_PROJECT_REQUIRED", "提交前必须关联项目",
            HttpStatus.CONFLICT),

    /** 项目已归档，不能写需求（M06 的 {@code isProjectWritable} 返回 false）。 */
    REQUIREMENT_PROJECT_ARCHIVED("REQUIREMENT_PROJECT_ARCHIVED", "项目已归档，不能写需求",
            HttpStatus.CONFLICT),

    /** 项目角色不足（需要 ≥ {@code MEMBER} 但实际是 {@code VIEWER} 或非成员且不是治理者）。 */
    REQUIREMENT_PROJECT_ROLE_INSUFFICIENT(
            "REQUIREMENT_PROJECT_ROLE_INSUFFICIENT", "项目角色不足", HttpStatus.FORBIDDEN),

    /** 状态流转非法（不在 02-domain-model.md §3.2 的流转表里）。 */
    REQUIREMENT_STATUS_TRANSITION_INVALID(
            "REQUIREMENT_STATUS_TRANSITION_INVALID", "需求状态不允许该操作", HttpStatus.CONFLICT),

    /** 违反四眼原则：不能批准 / 驳回自己创建的需求。 */
    REQUIREMENT_SELF_REVIEW_FORBIDDEN(
            "REQUIREMENT_SELF_REVIEW_FORBIDDEN", "不能评审自己创建的需求", HttpStatus.FORBIDDEN),

    /** 完成父需求时还有子需求未完成或未取消。 */
    REQUIREMENT_CHILDREN_NOT_DONE(
            "REQUIREMENT_CHILDREN_NOT_DONE", "还有子需求未完成或未取消", HttpStatus.CONFLICT),

    /** 不能把需求移到自己下面。 */
    REQUIREMENT_HIERARCHY_SELF_PARENT(
            "REQUIREMENT_HIERARCHY_SELF_PARENT", "不能把需求移到自己下面", HttpStatus.CONFLICT),

    /** 新父需求在自己的子树内，移动会形成环。 */
    REQUIREMENT_HIERARCHY_CYCLE(
            "REQUIREMENT_HIERARCHY_CYCLE", "不能把需求移到自己的子需求下面", HttpStatus.CONFLICT),

    /** 子需求必须与父需求属于同一项目（跨项目移动禁止）。 */
    REQUIREMENT_HIERARCHY_CROSS_PROJECT(
            "REQUIREMENT_HIERARCHY_CROSS_PROJECT", "子需求必须与父需求属于同一项目",
            HttpStatus.CONFLICT),

    /** 树深超过上限（含「移动后子树最深层」超限）。 */
    REQUIREMENT_TREE_DEPTH_EXCEEDED(
            "REQUIREMENT_TREE_DEPTH_EXCEEDED", "需求树深超过上限", HttpStatus.CONFLICT),

    /** 父需求的子需求数已达上限（配置项 {@code requirement.children.max-count}）。 */
    REQUIREMENT_CHILDREN_LIMIT_EXCEEDED(
            "REQUIREMENT_CHILDREN_LIMIT_EXCEEDED", "子需求数已达上限", HttpStatus.CONFLICT),

    /** 需求编码格式非法（须匹配 {@code ^[A-Z][A-Z0-9]{1,9}$}）。 */
    REQUIREMENT_CODE_INVALID("REQUIREMENT_CODE_INVALID", "需求编码格式非法",
            HttpStatus.BAD_REQUEST),

    /** 需求标题空白或超长。 */
    REQUIREMENT_TITLE_INVALID("REQUIREMENT_TITLE_INVALID", "需求标题不合法",
            HttpStatus.BAD_REQUEST),

    /** 物化路径格式非法（内部错误，路径由后端生成，见类注释）。 */
    REQUIREMENT_PATH_INVALID("REQUIREMENT_PATH_INVALID", "需求层级路径非法",
            HttpStatus.INTERNAL_SERVER_ERROR),

    /** 优先级不在 M04 的 {@code PRIORITY} 字典中（只在写入路径校验）。 */
    REQUIREMENT_PRIORITY_INVALID("REQUIREMENT_PRIORITY_INVALID", "优先级不在字典中",
            HttpStatus.BAD_REQUEST),

    /** 驳回必须填写理由。 */
    REQUIREMENT_REJECT_REASON_REQUIRED(
            "REQUIREMENT_REJECT_REASON_REQUIRED", "驳回必须填写理由", HttpStatus.BAD_REQUEST),

    /** 取消必须填写理由。 */
    REQUIREMENT_CANCEL_REASON_REQUIRED(
            "REQUIREMENT_CANCEL_REASON_REQUIRED", "取消必须填写理由", HttpStatus.BAD_REQUEST),

    /** 乐观锁冲突（{@code version} 不匹配）。 */
    REQUIREMENT_CONCURRENT_MODIFICATION(
            "REQUIREMENT_CONCURRENT_MODIFICATION", "需求已被他人修改，请刷新后重试",
            HttpStatus.CONFLICT),

    /** 评论不存在（或不属于该需求）。 */
    REQUIREMENT_COMMENT_NOT_FOUND("REQUIREMENT_COMMENT_NOT_FOUND", "评论不存在",
            HttpStatus.NOT_FOUND),

    /** 评论已软删除。 */
    REQUIREMENT_COMMENT_DELETED("REQUIREMENT_COMMENT_DELETED", "评论已删除",
            HttpStatus.CONFLICT),

    /** 附件不存在。 */
    REQUIREMENT_ATTACHMENT_NOT_FOUND("REQUIREMENT_ATTACHMENT_NOT_FOUND", "附件不存在",
            HttpStatus.NOT_FOUND),

    /** 附件数已达上限（配置项 {@code requirement.attachment.max-count}）。 */
    REQUIREMENT_ATTACHMENT_LIMIT_EXCEEDED(
            "REQUIREMENT_ATTACHMENT_LIMIT_EXCEEDED", "附件数已达上限", HttpStatus.CONFLICT),

    /** 附件超过大小上限（配置项 {@code requirement.attachment.max-size-bytes}）。 */
    REQUIREMENT_ATTACHMENT_SIZE_EXCEEDED(
            "REQUIREMENT_ATTACHMENT_SIZE_EXCEEDED", "附件超过大小上限", HttpStatus.BAD_REQUEST),

    /** 附件上传状态流转非法（{@code PENDING → READY/FAILED}，{@code FAILED → PENDING}）。 */
    REQUIREMENT_ATTACHMENT_STATUS_INVALID(
            "REQUIREMENT_ATTACHMENT_STATUS_INVALID", "附件上传状态不允许该操作",
            HttpStatus.CONFLICT),

    /** 模板不存在或已停用。 */
    REQUIREMENT_TEMPLATE_NOT_FOUND("REQUIREMENT_TEMPLATE_NOT_FOUND", "模板不存在或已停用",
            HttpStatus.NOT_FOUND),

    /** 模板名已存在（部分唯一索引冲突，03-database-design.md §5.1）。 */
    REQUIREMENT_TEMPLATE_NAME_CONFLICT(
            "REQUIREMENT_TEMPLATE_NAME_CONFLICT", "模板名已存在", HttpStatus.CONFLICT),

    /** 模板的默认值已失效（从模板创建时，某个自定义字段的默认值不合法）。 */
    REQUIREMENT_TEMPLATE_DEFAULT_INVALID(
            "REQUIREMENT_TEMPLATE_DEFAULT_INVALID", "模板的默认值已失效", HttpStatus.CONFLICT),

    /** 自定义字段 id 不存在（M04 的定义里没有这个字段）。 */
    REQUIREMENT_CUSTOM_FIELD_UNKNOWN(
            "REQUIREMENT_CUSTOM_FIELD_UNKNOWN", "自定义字段不存在", HttpStatus.BAD_REQUEST),

    /** 必填的自定义字段未提供取值。 */
    REQUIREMENT_CUSTOM_FIELD_REQUIRED(
            "REQUIREMENT_CUSTOM_FIELD_REQUIRED", "必填的自定义字段未提供取值",
            HttpStatus.BAD_REQUEST),

    /** 自定义字段取值与类型不符。 */
    REQUIREMENT_CUSTOM_FIELD_TYPE_INVALID(
            "REQUIREMENT_CUSTOM_FIELD_TYPE_INVALID", "自定义字段取值与类型不符",
            HttpStatus.BAD_REQUEST),

    /** 自定义字段的 {@code user} / {@code department} 引用无效。 */
    REQUIREMENT_CUSTOM_FIELD_REFERENCE_INVALID(
            "REQUIREMENT_CUSTOM_FIELD_REFERENCE_INVALID", "自定义字段引用的对象无效",
            HttpStatus.BAD_REQUEST),

    /** 自定义字段取值疑似凭据，拒绝写入（§57）。 */
    REQUIREMENT_CUSTOM_FIELD_SENSITIVE(
            "REQUIREMENT_CUSTOM_FIELD_SENSITIVE", "自定义字段取值疑似凭据，拒绝写入",
            HttpStatus.BAD_REQUEST),

    /** 数据范围类型 {@code CUSTOM} 第一阶段不支持（当前不可达，见类注释）。 */
    REQUIREMENT_DATA_SCOPE_UNSUPPORTED(
            "REQUIREMENT_DATA_SCOPE_UNSUPPORTED", "当前数据范围类型不受支持", HttpStatus.FORBIDDEN),

    /** M06 不可用：拿不到项目归属 / 可见性，写操作拒绝。 */
    REQUIREMENT_PROJECT_UNAVAILABLE(
            "REQUIREMENT_PROJECT_UNAVAILABLE", "项目模块不可用，暂时无法完成该操作",
            HttpStatus.SERVICE_UNAVAILABLE),

    /** M02 不可用：拿不到员工在职状态。 */
    REQUIREMENT_ORGANIZATION_UNAVAILABLE(
            "REQUIREMENT_ORGANIZATION_UNAVAILABLE", "组织模块不可用，暂时无法完成该操作",
            HttpStatus.SERVICE_UNAVAILABLE),

    /** M04 不可用：拿不到字典。 */
    REQUIREMENT_DICTIONARY_UNAVAILABLE(
            "REQUIREMENT_DICTIONARY_UNAVAILABLE", "字典服务不可用，暂时无法完成该操作",
            HttpStatus.SERVICE_UNAVAILABLE),

    /** M04 不可用：拿不到自定义字段定义。 */
    REQUIREMENT_CUSTOM_FIELD_UNAVAILABLE(
            "REQUIREMENT_CUSTOM_FIELD_UNAVAILABLE", "自定义字段服务不可用，暂时无法完成该操作",
            HttpStatus.SERVICE_UNAVAILABLE);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;

    RequirementErrorCode(String code, String message, HttpStatus httpStatus) {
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
