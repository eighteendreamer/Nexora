package com.nexora.core.security.secret;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * 凭据加解密失败。
 *
 * <p>继承 {@link NexoraException} 以便走平台统一的异常处理链路
 * （{@code GlobalExceptionHandler}），但<strong>刻意用一个具体的类型</strong>：
 * 调用方（如 M10 的仓储）需要能<strong>区分</strong>
 * 「密文坏了」与「别的业务错误」—— 前者是<strong>数据损坏</strong>，
 * 应当让整个操作失败并告警，而不是当成一次普通的业务拒绝。
 *
 * <p>⚠️ <strong>本异常的 message 绝不包含明文或密文内容。</strong>
 * 它会被写进日志与响应 —— 而 §57 明列「Secrets 不允许写普通日志」。
 * 因此 message 只描述<strong>失败的类别</strong>（格式非法 / 版本未知 / 认证失败）。
 */
public class SecretCipherException extends NexoraException {

    /**
     * 构造。
     *
     * @param message 失败类别（<strong>不得含明文或密文</strong>）
     */
    public SecretCipherException(String message) {
        super(ErrorCode.INTERNAL_ERROR, message);
    }

    /**
     * 构造（带原因）。
     *
     * <p>⚠️ {@code cause} 只用于<strong>本地排障</strong>：
     * 加密库抛出的异常可能含输入片段，因此调用方在记录日志时
     * <strong>不应把 {@code cause} 的 message 直接输出</strong>。
     *
     * @param message 失败类别
     * @param cause   原因
     */
    public SecretCipherException(String message, Throwable cause) {
        super(ErrorCode.INTERNAL_ERROR, message, cause);
    }
}
