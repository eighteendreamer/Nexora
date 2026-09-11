package com.nexora.core.common.exception;

/**
 * 平台业务异常。
 *
 * <p>AGENTS.md 明确禁止「吞错、静默降级和无上下文报错」，
 * 因此本异常要求携带 {@link NexoraError}，错误信息需说明操作与上下文。
 *
 * <p>接受 {@link NexoraError} 接口而非具体枚举，使业务模块可以使用自己定义的
 * 错误码枚举（如 {@code TenantErrorCode}），同时共用同一套全局异常处理链路。
 */
public class NexoraException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final NexoraError errorCode;

    public NexoraException(NexoraError errorCode) {
        this(errorCode, errorCode.message(), null);
    }

    public NexoraException(NexoraError errorCode, String message) {
        this(errorCode, message, null);
    }

    public NexoraException(NexoraError errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
    }

    /** @return 该异常对应的错误码。 */
    public NexoraError getErrorCode() {
        return errorCode;
    }

    /** 便捷构造：资源不存在。 */
    public static NexoraException notFound(String message) {
        return new NexoraException(ErrorCode.NOT_FOUND, message);
    }

    /** 便捷构造：参数不合法。 */
    public static NexoraException badRequest(String message) {
        return new NexoraException(ErrorCode.BAD_REQUEST, message);
    }

    /** 便捷构造：无权限。 */
    public static NexoraException forbidden(String message) {
        return new NexoraException(ErrorCode.FORBIDDEN, message);
    }
}
