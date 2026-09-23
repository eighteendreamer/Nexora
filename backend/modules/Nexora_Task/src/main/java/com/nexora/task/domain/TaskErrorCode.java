package com.nexora.task.domain;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * Nexora_Task 模块错误码。
 *
 * <p>对应 {@code 04-api-contract.md} §2.1 的全量清单（43 项）。定义在本模块而非堆进
 * {@code Nexora_Core.ErrorCode}，避免平台通用错误码枚举被各业务模块持续污染
 * （AGENTS.md：不把 Common 变成业务垃圾桶）。与 M07 的 {@code RequirementErrorCode}
 * 同一取舍。
 *
 * <p><strong>五条值得单独说明的取值</strong>：
 *
 * <table border="1">
 *   <caption>需要解释的错误码</caption>
 *   <tr><th>错误码</th><th>为什么这样定</th></tr>
 *   <tr>
 *     <td>{@code TASK_NOT_FOUND}</td>
 *     <td>它<strong>同时表示「不存在」与「不可见」</strong>（{@code 04-api-contract.md} §2.3，
 *         与 M06 的 D58、M07 同一取舍）。返回 403 等于确认「这个 id 存在」，
 *         攻击者可以用它枚举任务数量与 id 空间。</td>
 *   </tr>
 *   <tr>
 *     <td>{@code TASK_STATUS_TRANSITION_INVALID}</td>
 *     <td>状态机是<strong>先校验后副作用</strong>的落点（{@code 02-domain-model.md} §3.4）：
 *         任何不在 §3.2 流转表里的组合都返回 409。它是 409 而不是 400——
 *         调用者确实有权限，只是对象状态不允许。</td>
 *   </tr>
 *   <tr>
 *     <td>{@code TASK_VERIFY_ONLY_FOR_BUG} / {@code TASK_REOPEN_ONLY_FOR_BUG}</td>
 *     <td><strong>刻意不合并进 {@code TASK_STATUS_TRANSITION_INVALID}</strong>
 *         （{@code 02-domain-model.md} §3.6）：前者是「这个任务类型没有验证环节」
 *         （用户该去建 Bug 或改类型），后者是「当前状态不允许这么做」（用户该去看状态）。
 *         合并会让用户拿着错误提示去找错地方。</td>
 *   </tr>
 *   <tr>
 *     <td>{@code TASK_PARENT_SELF} / {@code TASK_PARENT_CROSS_PROJECT} /
 *         {@code TASK_DEPTH_EXCEEDED} 等层级错误码是 400</td>
 *     <td>它们是<strong>请求参数问题</strong>（用户选错了父任务），不是对象状态问题。
 *         唯一的例外是 {@code TASK_PARENT_CYCLE}（409）——「把任务移到自己的子树下」
 *         需要先读到树的结构才能判定，属于对象状态冲突。</td>
 *   </tr>
 *   <tr>
 *     <td>{@code TASK_PERMISSION_DENIED}</td>
 *     <td><strong>仅用于内控层</strong>（四眼原则等）；权限点不足由 M03 的拦截器
 *         直接 403。M07 的 {@code REQUIREMENT_SELF_REVIEW_FORBIDDEN} 与之同构。</td>
 *   </tr>
 * </table>
 *
 * <p><strong>本枚举不含 api 层的错误码</strong>：{@code TASK_API_DEPENDENCY_MISSING}
 * 的触发者是跨模块调用方（M09 / M13），属对外契约，定义在
 * {@code com.nexora.task.api.TaskApiErrorCode}。两个枚举分开的理由：
 * domain 的错误码是<strong>给用户看的</strong>（可读 message + 4xx/5xx），
 * api 的错误码是<strong>给调用方开发者看的</strong>（参数写错是编程错误，500 合适）。
 */
public enum TaskErrorCode implements NexoraError {

    /** 任务不存在，或不在当前用户的可见范围内（刻意不区分，见类注释）。 */
    TASK_NOT_FOUND("TASK_NOT_FOUND", "任务不存在或你没有访问权限", HttpStatus.NOT_FOUND),

    /** 编码格式非法（防御性，正常路径由生成器保证）。 */
    TASK_CODE_INVALID("TASK_CODE_INVALID", "任务编码格式非法", HttpStatus.BAD_REQUEST),

    /** 编码重复（防御性；库层 {@code uk_task_code} 兜底）。 */
    TASK_CODE_DUPLICATE("TASK_CODE_DUPLICATE", "任务编码已存在", HttpStatus.CONFLICT),

    /**
     * 物化路径非法（<strong>内部错误</strong>，路径由后端生成，用户无法触发）。
     *
     * <p><strong>本条是 {@code 02-domain-model.md} §13「值对象约束汇总」明确要求的错误码</strong>
     * （{@code TaskPath} → {@code TASK_PATH_INVALID}），但 {@code 04-api-contract.md}
     * §2.1 的全量清单里<strong>没有列出它</strong>——两份文档不一致。
     * 本实现按 §13 补上（与 M07 的 {@code REQUIREMENT_PATH_INVALID} 同构：
     * 500 而不是 400，因为用户输入无法产生它，出现即代码缺陷）。
     */
    TASK_PATH_INVALID("TASK_PATH_INVALID", "任务层级路径非法", HttpStatus.INTERNAL_SERVER_ERROR),

    /** {@code taskType} 不是 5 个取值之一。 */
    TASK_TYPE_INVALID("TASK_TYPE_INVALID", "任务类型不合法", HttpStatus.BAD_REQUEST),

    /** 非 {@code TODO} 状态下改 {@code taskType}。 */
    TASK_TYPE_CHANGE_NOT_ALLOWED(
            "TASK_TYPE_CHANGE_NOT_ALLOWED", "只有待办状态的任务可以修改类型", HttpStatus.CONFLICT),

    /** {@code status} 不是 7 个取值之一。 */
    TASK_STATUS_INVALID("TASK_STATUS_INVALID", "任务状态不合法", HttpStatus.BAD_REQUEST),

    /** 标题去空白后为空。 */
    TASK_TITLE_BLANK("TASK_TITLE_BLANK", "任务标题不能为空", HttpStatus.BAD_REQUEST),

    /** 标题超过 256 字符。 */
    TASK_TITLE_TOO_LONG("TASK_TITLE_TOO_LONG", "任务标题长度超过上限", HttpStatus.BAD_REQUEST),

    /** 描述超过 20000 字符。 */
    TASK_DESCRIPTION_TOO_LONG(
            "TASK_DESCRIPTION_TOO_LONG", "任务描述长度超过上限", HttpStatus.BAD_REQUEST),

    /** 状态流转非法（不在 {@code 02-domain-model.md} §3.2 的流转表里）。 */
    TASK_STATUS_TRANSITION_INVALID(
            "TASK_STATUS_TRANSITION_INVALID", "任务状态不允许该操作", HttpStatus.CONFLICT),

    /** {@code to = VERIFIED} 但 {@code taskType ≠ BUG}。 */
    TASK_VERIFY_ONLY_FOR_BUG(
            "TASK_VERIFY_ONLY_FOR_BUG", "只有缺陷任务可以确认修复", HttpStatus.CONFLICT),

    /** {@code to = REOPENED} 但 {@code taskType ≠ BUG}。 */
    TASK_REOPEN_ONLY_FOR_BUG(
            "TASK_REOPEN_ONLY_FOR_BUG", "只有缺陷任务可以重新打开", HttpStatus.CONFLICT),

    /** 四眼原则不满足（{@code verifiedBy == assignee}）。 */
    TASK_VERIFY_SAME_AS_ASSIGNEE(
            "TASK_VERIFY_SAME_AS_ASSIGNEE", "不能确认修复自己负责的缺陷", HttpStatus.CONFLICT),

    /** {@code cancel} / {@code reopen} / {@code request-changes} 缺理由。 */
    TASK_REASON_REQUIRED("TASK_REASON_REQUIRED", "该操作必须填写理由", HttpStatus.BAD_REQUEST),

    /** 乐观锁冲突（{@code version} 不匹配）。 */
    TASK_VERSION_CONFLICT(
            "TASK_VERSION_CONFLICT", "任务已被他人修改，请刷新后重试", HttpStatus.CONFLICT),

    /** 写请求未带 {@code version}。 */
    TASK_VERSION_MISSING("TASK_VERSION_MISSING", "写请求必须携带版本号", HttpStatus.BAD_REQUEST),

    /** 所属项目已归档（只读）。 */
    TASK_PROJECT_ARCHIVED("TASK_PROJECT_ARCHIVED", "项目已归档，不能写任务", HttpStatus.CONFLICT),

    /** 项目不存在或不可见。 */
    TASK_PROJECT_NOT_FOUND(
            "TASK_PROJECT_NOT_FOUND", "项目不存在或你没有访问权限", HttpStatus.NOT_FOUND),

    /** 父任务不存在或不可见。 */
    TASK_PARENT_NOT_FOUND(
            "TASK_PARENT_NOT_FOUND", "父任务不存在或你没有访问权限", HttpStatus.NOT_FOUND),

    /** 父任务与子任务不同项目。 */
    TASK_PARENT_CROSS_PROJECT(
            "TASK_PARENT_CROSS_PROJECT", "父任务必须与子任务属于同一项目", HttpStatus.BAD_REQUEST),

    /** 父任务是自身。 */
    TASK_PARENT_SELF("TASK_PARENT_SELF", "不能把任务挂到自己下面", HttpStatus.BAD_REQUEST),

    /** 会形成环。 */
    TASK_PARENT_CYCLE(
            "TASK_PARENT_CYCLE", "不能把任务移到自己的子任务下面", HttpStatus.CONFLICT),

    /** 移动后深度超过 {@code max-depth}。 */
    TASK_DEPTH_EXCEEDED("TASK_DEPTH_EXCEEDED", "任务层级超过上限", HttpStatus.BAD_REQUEST),

    /** 负责人不是项目 ACTIVE 成员。 */
    TASK_ASSIGNEE_NOT_PROJECT_MEMBER(
            "TASK_ASSIGNEE_NOT_PROJECT_MEMBER", "负责人必须是项目成员", HttpStatus.BAD_REQUEST),

    /** 负责人不是本租户在职员工。 */
    TASK_ASSIGNEE_NOT_FOUND(
            "TASK_ASSIGNEE_NOT_FOUND", "负责人不是本租户在职员工", HttpStatus.NOT_FOUND),

    /** 迭代不属于该项目。 */
    TASK_CYCLE_NOT_IN_PROJECT(
            "TASK_CYCLE_NOT_IN_PROJECT", "迭代不属于该项目", HttpStatus.BAD_REQUEST),

    /** 关联的需求不存在或不可见。 */
    TASK_REQUIREMENT_NOT_FOUND(
            "TASK_REQUIREMENT_NOT_FOUND", "需求不存在或你没有访问权限", HttpStatus.NOT_FOUND),

    /** 需求与任务不同项目，或需求无项目（草稿）。 */
    TASK_REQUIREMENT_PROJECT_MISMATCH(
            "TASK_REQUIREMENT_PROJECT_MISMATCH", "需求必须与任务属于同一项目",
            HttpStatus.BAD_REQUEST),

    /** 需求处于只读态（{@code DONE}/{@code CANCELLED} 或所属项目已归档）。 */
    TASK_REQUIREMENT_READ_ONLY(
            "TASK_REQUIREMENT_READ_ONLY", "需求已结束，不能新增关联", HttpStatus.CONFLICT),

    /** 关联需求数超上限。 */
    TASK_REQUIREMENT_LIMIT_EXCEEDED(
            "TASK_REQUIREMENT_LIMIT_EXCEEDED", "关联需求数已达上限", HttpStatus.BAD_REQUEST),

    /** 标签不属于该项目。 */
    TASK_LABEL_NOT_IN_PROJECT(
            "TASK_LABEL_NOT_IN_PROJECT", "标签不属于该项目", HttpStatus.BAD_REQUEST),

    /** 标签数超上限。 */
    TASK_LABEL_LIMIT_EXCEEDED(
            "TASK_LABEL_LIMIT_EXCEEDED", "标签数已达上限", HttpStatus.BAD_REQUEST),

    /** 评论不存在或不属于该任务。 */
    TASK_COMMENT_NOT_FOUND(
            "TASK_COMMENT_NOT_FOUND", "评论不存在", HttpStatus.NOT_FOUND),

    /** 回复指向了一个回复（只支持一级）。 */
    TASK_COMMENT_REPLY_DEPTH(
            "TASK_COMMENT_REPLY_DEPTH", "只支持对顶层评论的一级回复", HttpStatus.BAD_REQUEST),

    /** 附件不存在或不属于该任务。 */
    TASK_ATTACHMENT_NOT_FOUND(
            "TASK_ATTACHMENT_NOT_FOUND", "附件不存在", HttpStatus.NOT_FOUND),

    /** 附件超上限。 */
    TASK_ATTACHMENT_TOO_LARGE(
            "TASK_ATTACHMENT_TOO_LARGE", "附件超过大小上限", HttpStatus.BAD_REQUEST),

    /**
     * 附件上传状态流转非法（{@code PENDING → READY/FAILED}，{@code FAILED → PENDING}）。
     *
     * <p><strong>本条是 {@code 04-api-contract.md} §8.4「附件字段校验」表明确引用的错误码</strong>
     * （{@code uploadStatus} 行），但 §2.1 的全量清单（33–36 项）里<strong>没有列出它</strong>
     * ——两份文档不一致（与 {@code TASK_PATH_INVALID} 同一类问题）。
     * 本实现按 §8.4 补上（与 M07 的 {@code REQUIREMENT_ATTACHMENT_STATUS_INVALID}
     * 同构：409 而不是 400，因为「对象当前状态不允许」不是参数问题）。
     */
    TASK_ATTACHMENT_STATUS_INVALID(
            "TASK_ATTACHMENT_STATUS_INVALID", "附件上传状态不允许该操作", HttpStatus.CONFLICT),

    /** 工时记录不存在或不属于该任务。 */
    TASK_WORK_LOG_NOT_FOUND(
            "TASK_WORK_LOG_NOT_FOUND", "工时记录不存在", HttpStatus.NOT_FOUND),

    /** 工时不满足 {@code (0, 24]}。 */
    TASK_WORK_LOG_HOURS_INVALID(
            "TASK_WORK_LOG_HOURS_INVALID", "单条工时必须在 0 到 24 小时之间",
            HttpStatus.BAD_REQUEST),

    /** 工时日期晚于今天。 */
    TASK_WORK_LOG_DATE_IN_FUTURE(
            "TASK_WORK_LOG_DATE_IN_FUTURE", "工时日期不能晚于今天", HttpStatus.BAD_REQUEST),

    /** 预估工时不满足 {@code [0, 10000]}。 */
    TASK_ESTIMATED_HOURS_INVALID(
            "TASK_ESTIMATED_HOURS_INVALID", "预估工时必须在 0 到 10000 小时之间",
            HttpStatus.BAD_REQUEST),

    /** {@code pageSize <= 0} 或 {@code > max-page-size}。 */
    TASK_PAGE_SIZE_INVALID("TASK_PAGE_SIZE_INVALID", "每页条数不合法", HttpStatus.BAD_REQUEST),

    /** 自定义字段取值不合法（透传 M04 的校验结果）。 */
    TASK_CUSTOM_FIELD_INVALID(
            "TASK_CUSTOM_FIELD_INVALID", "自定义字段取值不合法", HttpStatus.BAD_REQUEST),

    /** 仅用于内控层（四眼原则等）；权限点不足由 M03 的拦截器直接 403。 */
    TASK_PERMISSION_DENIED("TASK_PERMISSION_DENIED", "没有执行该操作的权限", HttpStatus.FORBIDDEN);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;

    TaskErrorCode(String code, String message, HttpStatus httpStatus) {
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
