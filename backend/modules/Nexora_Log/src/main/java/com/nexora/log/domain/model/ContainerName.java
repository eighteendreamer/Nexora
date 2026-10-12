package com.nexora.log.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.log.domain.LogErrorCode;
import java.util.regex.Pattern;

/**
 * Docker 容器名（{@code 02-domain-model.md} §3.3；{@code 01} D103 的落点）。
 *
 * <h2>⚠️ 注入面的第一道：字符集白名单</h2>
 * <p>与 {@link UnitName} 同一条判据：这里保证「什么样的字符能成为容器名」，
 * 转义（单引号 + {@code '\''}）是 {@code LogCommandBuilder} 的职责。
 *
 * <p>规则照 Docker 的容器名约束：首字符**不是** {@code -}（否则会被当成命令行选项——
 * `docker logs` 后的 `--privileged` 之类会被解析成参数），其余为字母数字与 {@code _ . -}。
 *
 * @param value 容器名（{@code ^[A-Za-z0-9][A-Za-z0-9_.\-]{0,127}$}）
 */
public record ContainerName(String value) {

    /** 白名单（与库层 {@code ck_log_source_container_charset} 逐条一致）。 */
    private static final Pattern PATTERN = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9_.\\-]{0,127}$");

    /**
     * 构造（校验字符集与长度）。
     *
     * @param value 容器名
     * @throws NexoraException 形状非法（400 {@code LOG_SOURCE_TARGET_INVALID}）
     */
    public ContainerName {
        if (value == null || !PATTERN.matcher(value).matches()) {
            throw new NexoraException(
                    LogErrorCode.LOG_SOURCE_TARGET_INVALID,
                    "容器名非法（首字符须为字母数字，其余为字母数字与 . _ -，最长 128）：" + value);
        }
    }
}
