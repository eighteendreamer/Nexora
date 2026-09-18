package com.nexora.audit.domain.model;

import com.nexora.audit.domain.AuditErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.regex.Pattern;

/**
 * 归档文件校验和（SHA-256 十六进制）。
 *
 * <p>校验和是「导出文件能不能用」的唯一机器判据。
 * 值对象化是为了让「校验和未就绪」这件事在类型层面表达不出来——
 * 状态机要求 {@code VERIFIED} 及之后必须有校验和，而一个
 * {@code ArchiveChecksum} 实例存在即意味着它形态合法。
 *
 * @param value 64 位十六进制 SHA-256
 */
public record ArchiveChecksum(String value) {

    private static final Pattern FORMAT = Pattern.compile("^[0-9a-f]{64}$");

    /**
     * 构造校验和。
     *
     * @param value 64 位十六进制（小写）
     * @throws NexoraException 形态非法
     */
    public ArchiveChecksum {
        if (value == null || !FORMAT.matcher(value).matches()) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_ARCHIVE_EXPORT_FAILED,
                    "校验和必须是 64 位小写十六进制 SHA-256，实际：" + value);
        }
    }
}
