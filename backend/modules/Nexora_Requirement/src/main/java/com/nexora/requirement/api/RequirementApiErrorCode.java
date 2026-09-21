package com.nexora.requirement.api;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * 对外 Facade 的错误码。
 *
 * <p>与 {@code domain.RequirementErrorCode} 分开，与 M05 的 {@code AuditApiErrorCode}、
 * M06 的 {@code ProjectApiErrorCode} 同一取舍：那个枚举是<strong>模块内部</strong>的错误码
 * （HTTP 层也用，message 是给用户看的），这个枚举是<strong>跨模块契约</strong>上的错误码
 * （message 是给调用方开发者看的）。二者的使用者不同——
 * 内部错误码可以随实现调整，而契约上的错误码一旦发布就要保持稳定。
 *
 * <p>{@code 04-api-contract.md} §2.3 把 {@code REQUIREMENT_API_DEPENDENCY_MISSING}
 * 描述为「<strong>api 包调用方</strong>（M08 / M09）缺少必要参数」，
 * 它的触发者是其它模块而不是 HTTP 客户端，因此归到本枚举。
 */
public enum RequirementApiErrorCode implements NexoraError {

    /**
     * 跨模块调用缺少必要参数。
     *
     * <p>防御性错误码，正常不可达：M08 / M09 调用 {@link RequirementQueryFacade} 时
     * 若漏传 {@code tenantId}、传了非正的标识、或传了空集合，
     * 正确的行为是<strong>立刻失败</strong>而不是「当作 0 / 当作空结果」。
     * 后者会让调用方拿到一个看起来正常的空数据，从而把「参数写错了」
     * 当成「这条需求没有子需求」——这类问题<strong>不会有人报障</strong>。
     *
     * <p><strong>500 而不是 400</strong>：调用方是本平台自己的模块，
     * 参数写错是<strong>编程错误</strong>（会在开发期的第一次调用就暴露），
     * 不是用户输入问题。若返回 400，HTTP 层会把它当成「用户传错了参数」
     * 并可能原样透传给前端——那会把一个开发期错误伪装成用户错误。
     */
    API_DEPENDENCY_MISSING(
            "REQUIREMENT_API_DEPENDENCY_MISSING",
            "调用参数非法（tenantId / requirementId 必须为正数，集合参数不可为空）",
            HttpStatus.INTERNAL_SERVER_ERROR);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;

    RequirementApiErrorCode(String code, String message, HttpStatus httpStatus) {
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
