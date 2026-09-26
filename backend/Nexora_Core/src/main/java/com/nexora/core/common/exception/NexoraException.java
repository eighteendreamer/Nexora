package com.nexora.core.common.exception;

/**
 * 平台业务异常。
 *
 * <p>AGENTS.md 明确禁止「吞错、静默降级和无上下文报错」，
 * 因此本异常要求携带 {@link NexoraError}，错误信息需说明操作与上下文。
 *
 * <p>接受 {@link NexoraError} 接口而非具体枚举，使业务模块可以使用自己定义的
 * 错误码枚举（如 {@code TenantErrorCode}），同时共用同一套全局异常处理链路。
 *
 * <h2>为什么异常要能携带 {@code data}</h2>
 *
 * <p>业务异常是错误响应的<strong>唯一来源</strong>（见 {@code GlobalExceptionHandler}）。
 * 因此「失败响应要带回当前状态」这件事<strong>只能在这里落地</strong>：
 * 只在 {@code Result} 上加带 {@code data} 的重载是无效的——异常链路拿不到它。
 *
 * <p>典型场景是乐观锁冲突：调用方手上的版本号已过期，必须拿到服务端的最新版本
 * 才能就地重试。信息塞进 {@code message} 字符串虽然人能读懂，
 * 但前端<strong>无法结构化处理</strong>（解析中文文案取版本号，改文案即失效，且不会报错）。
 *
 * <p><strong>{@code data} 默认为 {@code null}</strong>，构造时不传即无数据；
 * 消费方（{@code GlobalExceptionHandler}）必须在为 {@code null} 时退回不带 data 的重载，
 * 避免在报文里制造一个「{@code "data": null}」与「字段缺席」的假区分。
 */
public class NexoraException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final NexoraError errorCode;

    /** 供调用方恢复或展示当前状态的数据；默认 {@code null} 表示不携带。 */
    private final transient Object data;

    public NexoraException(NexoraError errorCode) {
        this(errorCode, errorCode.message(), null, null);
    }

    public NexoraException(NexoraError errorCode, String message) {
        this(errorCode, message, null, null);
    }

    public NexoraException(NexoraError errorCode, String message, Throwable cause) {
        this(errorCode, message, cause, null);
    }

    /**
     * 构造携带业务数据的业务异常。
     *
     * <p>{@code data} 会经 {@code GlobalExceptionHandler} 原样写进失败响应的 {@code data} 字段。
     * 建议传一个<strong>小的、专用于该场景的快照</strong>（如冲突时的版本号与状态），
     * 而不要传整个聚合——失败响应不该顺带泄露调用方本来无权读取的字段。
     *
     * @param errorCode 错误码
     * @param message   错误信息，需说明操作与上下文
     * @param data      供调用方恢复/展示当前状态的数据，可为 {@code null}
     */
    public NexoraException(NexoraError errorCode, String message, Object data) {
        this(errorCode, message, null, data);
    }

    /**
     * 全参数构造。
     *
     * <p>刻意写 {@code Object} 而不是泛型 {@code T}：异常类型带类型参数会污染
     * 所有 {@code throws} 声明与 {@code catch} 分支，而调用点每次都只想带一个具体快照。
     *
     * @param errorCode 错误码
     * @param message   错误信息
     * @param cause     根因，可为 {@code null}
     * @param data      业务数据，可为 {@code null}
     */
    public NexoraException(NexoraError errorCode, String message, Throwable cause, Object data) {
        super(message, cause);
        this.errorCode = errorCode;
        this.data = data;
    }

    /** @return 该异常对应的错误码。 */
    public NexoraError getErrorCode() {
        return errorCode;
    }

    /**
     * 该异常携带的业务数据。
     *
     * <p>{@code null} 表示「不携带数据」，消费方应据此退回不带 data 的响应形状。
     *
     * @return 业务数据，可能为 {@code null}
     */
    public Object getData() {
        return data;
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
