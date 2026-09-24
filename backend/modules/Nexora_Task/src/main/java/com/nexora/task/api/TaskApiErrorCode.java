package com.nexora.task.api;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * 对外 Facade 的错误码。
 *
 * <p>与 {@code domain.TaskErrorCode} 分开，与 M05 的 {@code AuditApiErrorCode}、
 * M06 的 {@code ProjectApiErrorCode}、M07 的 {@code RequirementApiErrorCode} 同一取舍：
 * 那个枚举是<strong>模块内部</strong>的错误码（HTTP 层也用，message 是给用户看的），
 * 这个枚举是<strong>跨模块契约</strong>上的错误码（message 是给调用方开发者看的）。
 * 二者的使用者不同——内部错误码可以随实现调整，而契约上的错误码一旦发布就要保持稳定。
 *
 * <p>{@code 04-api-contract.md} §2.2 把 {@code TASK_API_DEPENDENCY_MISSING}
 * 描述为「门面参数非法（{@code tenantId} / {@code taskId} / {@code projectId} 非正数、
 * 集合为空、{@code limit} 非正数）<strong>或依赖模块不可用</strong>」，
 * 它的触发者是其它模块而不是 HTTP 客户端，因此归到本枚举。
 *
 * <p><strong>HTTP 状态取 503 而不是 M06/M07 的 500</strong>（如实报告的一处差异）：
 * 契约 §13.4 逐字写明 {@code TASK_API_DEPENDENCY_MISSING} 的 HTTP 状态是
 * {@code HttpStatus.SERVICE_UNAVAILABLE}（503），并解释理由是
 * 「参数非法与依赖不可用共用它——对调用方而言两者都是『你现在拿不到结果』」。
 * 核对 M06 的 {@code ProjectApiErrorCode.API_DEPENDENCY_MISSING} 与
 * M07 的 {@code RequirementApiErrorCode.API_DEPENDENCY_MISSING} 后确认：
 * 两者的实际取值是 {@code HttpStatus.INTERNAL_SERVER_ERROR}（500），
 * 契约 §13.4 声称的「与 M06/M07 同源」在 HTTP 状态这一点上不成立。
 *
 * <p>本实现<strong>按 M08 自己的契约取 503</strong>，理由有二：
 * ① 契约 §1.7 的降级清单把本码用作「写接口在依赖不可用时的拒绝」，
 * 而 503 是「依赖不可用」的标准语义（500 会被读成「本模块自己崩了」）；
 * ② M08 的 {@code domain.TaskErrorCode}（43 项）里<strong>没有</strong>「依赖不可用」
 * 的独立错误码，因此本码同时承担「参数非法」与「依赖不可用」两种触发，
 * 取 503 让后者可被前端正确识别。若后续要统一为 500，应同时改 M06 / M07 / M08
 * 三处并更新各自的契约——不应只改一处。
 *
 * <p><strong>为什么不是 400</strong>：调用方是本平台自己的模块，
 * 参数写错是<strong>编程错误</strong>（会在开发期的第一次调用就暴露），
 * 不是用户输入问题。若返回 400，HTTP 层会把它当成「用户传错了参数」
 * 并可能原样透传给前端——那会把一个开发期错误伪装成用户错误。
 */
public enum TaskApiErrorCode implements NexoraError {

    /**
     * 跨模块调用缺少必要参数，或依赖模块不可用。
     *
     * <p>防御性错误码，正常不可达：M09 / M13 调用 {@link TaskQueryFacade} 时
     * 若漏传 {@code tenantId}、传了非正的标识、或传了空集合，
     * 正确的行为是<strong>立刻失败</strong>而不是「当作 0 / 当作空结果」。
     * 后者会让调用方拿到一个看起来正常的空数据，从而把「参数写错了」
     * 当成「这条任务没有子任务」——这类问题<strong>不会有人报障</strong>。
     */
    API_DEPENDENCY_MISSING(
            "TASK_API_DEPENDENCY_MISSING",
            "调用参数非法（tenantId / taskId / projectId / requirementId 必须为正数，"
                    + "limit 必须为正数，集合参数不可为空），或依赖模块不可用",
            HttpStatus.SERVICE_UNAVAILABLE);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;

    TaskApiErrorCode(String code, String message, HttpStatus httpStatus) {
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
