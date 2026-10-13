package com.nexora.cicd.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * 仓库地址（{@code 02-domain-model.md} §2.1）。
 *
 * <p>⚠️ **只接受 {@code https://}**（{@code 02} §2.2 不变式 1 逐字：{@code ssh://} 的凭据管理
 * 是另一族问题——登记，不在 v1）；且**不含空白**（防「URL 里夹参数 / 夹换行」的同族注入面——
 * 照 M17 的 HostName 纪律）。
 *
 * <p>库层同源：{@code ck_ci_repository_url_shape}
 * （{@code ~ '^https://' AND !~ '\s' AND char_length <= 512}——与这里逐条对账过）。
 *
 * @param value 地址
 */
public record RepoUrl(String value) {

    /** 最长 512 字符（与库层 varchar(512) 同宽）。 */
    private static final int MAX_LENGTH = 512;

    public RepoUrl {
        if (value == null || value.isBlank()) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "仓库地址不能为空");
        }
        String trimmed = value.trim();
        if (!trimmed.startsWith("https://")) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "仓库地址必须以 https:// 开头（ssh:// 的凭据管理不在 v1）");
        }
        if (trimmed.length() <= "https://".length()) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "仓库地址不完整");
        }
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "仓库地址不能超过 " + MAX_LENGTH + " 个字符");
        }
        for (int index = 0; index < trimmed.length(); index++) {
            if (Character.isWhitespace(trimmed.charAt(index))) {
                throw new NexoraException(ErrorCode.BAD_REQUEST, "仓库地址不得包含空白字符");
            }
        }
        value = trimmed;
    }

    @Override
    public String toString() {
        return value;
    }
}
