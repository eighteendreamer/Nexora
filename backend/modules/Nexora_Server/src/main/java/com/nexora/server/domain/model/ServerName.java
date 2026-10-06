package com.nexora.server.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.domain.ServerErrorCode;

/**
 * 服务器名称。
 *
 * <p>依据 {@code 02-domain-model.md} §2.1。库层同源：
 * {@code ck_server_name_not_blank} / {@code ck_server_name_length} / {@code uk_server_name}。
 *
 * <p><strong>⚠️ 唯一性由库层保证，不由本值对象保证。</strong>
 * 「租户内唯一」需要查库，而值对象是<strong>纯函数</strong> ——
 * 把查库塞进构造器会让「new 一个 ServerName」变成一次 IO
 * （与 {@link HostAddress} 不做 DNS 解析同一判据）。
 *
 * <p>重名时抛 {@code SERVER_NAME_DUPLICATED}，由仓储在插入/更新时映射。
 *
 * @param value 名称
 */
public record ServerName(String value) {

    /** 最长 128 字符。 */
    private static final int MAX_LENGTH = 128;

    /**
     * 构造并校验。
     *
     * @param value 名称
     * @throws NexoraException 为空 / 过长 / 含控制字符
     */
    public ServerName {
        if (value == null || value.isBlank()) {
            throw new NexoraException(ServerErrorCode.SERVER_NAME_REQUIRED, "服务器名称不能为空");
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_NAME_TOO_LONG,
                    "服务器名称不能超过 " + MAX_LENGTH + " 个字符，实际：" + trimmed.length());
        }
        // 名称会进日志与审计：控制字符会截断日志行
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (ch < 0x20 || ch == 0x7F) {
                throw new NexoraException(
                        ServerErrorCode.SERVER_NAME_REQUIRED, "服务器名称不得包含控制字符");
            }
        }
        value = trimmed;
    }

    @Override
    public String toString() {
        return value;
    }
}
