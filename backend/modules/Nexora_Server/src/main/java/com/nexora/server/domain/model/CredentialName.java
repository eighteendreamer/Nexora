package com.nexora.server.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.domain.ServerErrorCode;

/**
 * 凭据名称。
 *
 * <p>依据 {@code 02-domain-model.md} §3.1。库层同源：{@code uk_server_credential_name}。
 *
 * <p>⚠️ <strong>名称里不得出现密钥材料</strong>：界面上它会被广泛显示
 * （列表、服务器详情、审计），而 §57 禁止凭据进日志与审计。
 * 本值对象<strong>无法检测「用户把密码写进了名字里」</strong> ——
 * 那只能靠界面文案提示（{@code 07-ui-pages.md}）。
 *
 * @param value 名称
 */
public record CredentialName(String value) {

    /** 最长 64 字符（比服务器名短：它更常出现在下拉与列表里）。 */
    private static final int MAX_LENGTH = 64;

    /**
     * 构造并校验。
     *
     * @param value 名称
     * @throws NexoraException 为空 / 过长 / 含控制字符
     */
    public CredentialName {
        if (value == null || value.isBlank()) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID, "凭据名称不能为空");
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID,
                    "凭据名称不能超过 " + MAX_LENGTH + " 个字符，实际：" + trimmed.length());
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (ch < 0x20 || ch == 0x7F) {
                throw new NexoraException(
                        ServerErrorCode.SERVER_CREDENTIAL_INVALID, "凭据名称不得包含控制字符");
            }
        }
        value = trimmed;
    }

    @Override
    public String toString() {
        return value;
    }
}
