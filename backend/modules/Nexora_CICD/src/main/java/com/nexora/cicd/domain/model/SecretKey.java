package com.nexora.cicd.domain.model;

import com.nexora.cicd.domain.CiErrorCode;

/**
 * 秘密键名（{@code 02-domain-model.md} §五）。
 *
 * <p>形状与 {@link VariableKey} 相同（{@code ^[A-Z][A-Z0-9_]{0,63}$}，
 * 库层 {@code ck_ci_secret_key_shape}）——但类型**刻意分开**：它们进的是两张表、
 * 报错方向不同（{@link CiErrorCode#CI_SECRET_INVALID} vs
 * {@link CiErrorCode#CI_VARIABLE_INVALID}），且「同键两形态并存」要被拒
 * （{@code CI_SECRET_KEY_CONFLICT}）——共享形状，不共享名字（{@code MEMORY.md} 1.8②）。
 *
 * @param value 键名
 */
public record SecretKey(String value) {

    public SecretKey {
        value = CiShapes.requireKey(value, "秘密键名", CiErrorCode.CI_SECRET_INVALID);
    }

    @Override
    public String toString() {
        return value;
    }
}
