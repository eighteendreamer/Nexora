package com.nexora.project.api;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * 对外 Facade 的错误码。
 *
 * <p>与 {@code domain.ProjectErrorCode} 分开，与 M05 的 {@code AuditApiErrorCode}
 * 同一取舍：那个枚举是<strong>模块内部</strong>的错误码（HTTP 层也用），
 * 这个枚举是<strong>跨模块契约</strong>上的错误码。二者的使用者不同——
 * 内部错误码可以随实现调整，而契约上的错误码一旦发布就要保持稳定。
 *
 * <p>目前只有一条：{@code 04-api-contract.md} §1.3 把
 * {@code PROJECT_API_DEPENDENCY_MISSING} 描述为「<strong>api 包调用方</strong>
 * （M07/M08/M09）缺少必要参数」，它的触发者是其它模块而不是 HTTP 客户端，
 * 因此归到本枚举而不是内部枚举。
 */
public enum ProjectApiErrorCode implements NexoraError {

    /**
     * 跨模块调用缺少必要参数。
     *
     * <p>防御性错误码，正常不可达：M07/M08/M09 调用 Facade 时若漏传
     * {@code tenantId} 或传了空集合，正确的行为是<strong>立刻失败</strong>而不是
     * 「当作 0 / 当作空结果」。后者会让调用方拿到一个看起来正常的空数据，
     * 从而把「参数写错了」当成「这个项目没有成员」——这类问题不会有人报障。
     */
    API_DEPENDENCY_MISSING(
            "PROJECT_API_DEPENDENCY_MISSING", "跨模块调用缺少必要参数",
            HttpStatus.INTERNAL_SERVER_ERROR);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;

    ProjectApiErrorCode(String code, String message, HttpStatus httpStatus) {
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
