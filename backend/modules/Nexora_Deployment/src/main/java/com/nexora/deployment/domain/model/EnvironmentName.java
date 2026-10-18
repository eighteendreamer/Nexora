package com.nexora.deployment.domain.model;

import com.nexora.deployment.domain.DeployErrorCode;

/**
 * 环境名（值对象，{@code 02-domain-model.md} §六）。
 *
 * <p>规则：1–64 字符、trim 后非空、无控制字符 —— 与库层
 * {@code ck_deploy_env_name_shape}（含 `btrim(name) = name`）同源。
 *
 * @param value 名称（已 trim）
 */
public record EnvironmentName(String value) {

    /**
     * 构造（校验形状）。
     *
     * @param value 原始值
     */
    public EnvironmentName {
        value = DeployShapes.requireDisplayName(value, "环境名称", DeployErrorCode.DEPLOY_NAME_INVALID);
    }

    /**
     * 从原始值构造。
     *
     * @param value 原始值
     * @return 值对象
     */
    public static EnvironmentName of(String value) {
        return new EnvironmentName(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
