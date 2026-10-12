package com.nexora.log.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.log.domain.model.LogFailureKind;

/**
 * M10 异常 → {@link LogFailureKind} 的映射（采集编排与「立即采集」共用）。
 *
 * <h2>⚠️ 为什么用<u>字符串码</u>比较而不是枚举</h2>
 * <p>M10 的 {@code ServerErrorCode} 在它的 {@code domain} 包里 ——
 * <strong>跨模块不可 import</strong>（只能依赖 {@code api}）。门面抛出的
 * {@code NexoraException} 带着 {@code NexoraError}，因此这里按
 * {@link NexoraError#code()} 的<strong>字符串</strong>比较。
 * <p>⚠️ <strong>脆弱性如实登记</strong>（{@code ROADMAP} TD-6 的同族）：
 * M10 改名错误码会让这里的映射<strong>静默落到 default</strong>（= {@code UNREACHABLE}）——
 * 症状是「失败分类退化成笼统的不可达」，不会报错。当前的护栏是做实验：
 * {@code 09} 的集成用例直接断言五种码各自的映射。
 */
public final class LogFailureMapping {

    private LogFailureMapping() {
    }

    /**
     * 映射。
     *
     * @param ex 门面抛出的异常
     * @return 失败分类（未知码 → {@code UNREACHABLE}，而不是抛——分类只影响展示与退避）
     */
    public static LogFailureKind of(NexoraException ex) {
        String code = ex.getErrorCode() == null ? "" : ex.getErrorCode().code();
        return switch (code) {
            case "SERVER_NOT_FOUND" -> LogFailureKind.SERVER_GONE;
            case "SERVER_UNREACHABLE" -> LogFailureKind.UNREACHABLE;
            case "SERVER_COMMAND_TIMEOUT" -> LogFailureKind.TIMEOUT;
            case "SERVER_CREDENTIAL_NOT_FOUND" -> LogFailureKind.NO_CREDENTIAL;
            case "SERVER_COMMAND_DENIED" -> LogFailureKind.BLOCKED;
            default -> LogFailureKind.UNREACHABLE;
        };
    }
}
