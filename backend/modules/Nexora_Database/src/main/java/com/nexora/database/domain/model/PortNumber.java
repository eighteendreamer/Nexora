package com.nexora.database.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.database.domain.DatabaseErrorCode;

/**
 * 端口号（{@code 02} §3.2 不变式 3）。
 *
 * <p>1–65535。默认值来自 {@link DatabaseKind#defaultPort()}（表单预填，用户可改）。
 *
 * @param value 端口
 */
public record PortNumber(int value) {

    /**
     * 构造并校验。
     *
     * @param value 端口
     * @throws NexoraException 越界（400）
     */
    public PortNumber {
        if (value < 1 || value > 65535) {
            throw new NexoraException(
                    DatabaseErrorCode.DATABASE_CONNECTION_TARGET_INVALID,
                    "端口必须在 1 到 65535 之间，实际：" + value);
        }
    }

    @Override
    public String toString() {
        return Integer.toString(value);
    }
}
