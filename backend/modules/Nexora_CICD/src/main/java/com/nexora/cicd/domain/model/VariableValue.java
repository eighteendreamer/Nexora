package com.nexora.cicd.domain.model;

import com.nexora.cicd.domain.CiErrorCode;

/**
 * 变量值（明文 —— {@code 02-domain-model.md} §五）。
 *
 * <p>形状：非空、拒换行与 NUL（E1a 定型）、≤ 4 KB（与库层
 * {@code ck_ci_variable_value_shape} 同尺）。⚠️ **不 trim**（尾随空格可能是值的一部分）。
 *
 * @param value 值
 */
public record VariableValue(String value) {

    public VariableValue {
        value = CiShapes.requireConfigValue(value, "变量值", CiErrorCode.CI_VARIABLE_INVALID);
    }

    /**
     * ⚠️ 变量是**明文**（可回显——{@code 04} 端点 18）：{@code toString} 返回原值
     * （与平台值对象风格一致）；**秘密**的对应物（{@link SecretValue}）则 redact。
     */
    @Override
    public String toString() {
        return value;
    }
}
