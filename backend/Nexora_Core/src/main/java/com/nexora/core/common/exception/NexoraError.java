package com.nexora.core.common.exception;

import org.springframework.http.HttpStatus;

/**
 * 平台错误码契约。
 *
 * <p>存在的理由：如果各业务模块的错误码都往 {@link ErrorCode} 这一个枚举里堆，
 * 24 个模块 × 每模块若干错误码会让 Core 变成一个巨大的枚举垃圾桶
 * （AGENTS.md：不把 Common / Utils 变成业务垃圾桶）。
 *
 * <p>因此 Core 只定义**平台级通用错误码**（{@link ErrorCode}），
 * 各模块自行定义实现本接口的枚举，例如 {@code TenantErrorCode}。
 * {@link NexoraException} 接受本接口，模块异常与平台异常走同一条处理链路。
 */
public interface NexoraError {

    /**
     * 响应体中的业务码。
     *
     * @return 业务码，全大写下划线风格
     */
    String code();

    /**
     * 默认提示文案。
     *
     * @return 默认文案
     */
    String message();

    /**
     * 对应的 HTTP 状态码。
     *
     * @return HTTP 状态
     */
    HttpStatus httpStatus();
}
