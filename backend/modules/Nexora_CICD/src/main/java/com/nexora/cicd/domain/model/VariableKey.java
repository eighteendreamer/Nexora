package com.nexora.cicd.domain.model;

import com.nexora.cicd.domain.CiErrorCode;

/**
 * 变量键名（{@code 02-domain-model.md} §五）。
 *
 * <p>形状 {@code ^[A-Z][A-Z0-9_]{0,63}$}（与库层 {@code ck_ci_variable_key_shape} 同源）。
 * 错误码走 {@link CiErrorCode#CI_VARIABLE_INVALID}（与 {@code SecretKey} **刻意不同**——
 * 形状相同 ≠ 概念相同，调用方拿到哪个码决定它往哪个方向查）。
 *
 * @param value 键名
 */
public record VariableKey(String value) {

    public VariableKey {
        value = CiShapes.requireKey(value, "变量键名", CiErrorCode.CI_VARIABLE_INVALID);
    }

    @Override
    public String toString() {
        return value;
    }
}
