package com.nexora.deployment.domain.model;

import com.nexora.deployment.domain.DeployErrorCode;

/**
 * 部署目标名（值对象，{@code 02-domain-model.md} §六）。
 *
 * <p>规则与环境名相同（共用 {@link DeployShapes}），但**唯一性范围不同**：
 * 环境名在**租户内**唯一，目标名在**同环境内**唯一（{@code 03} 的两条索引）。
 *
 * @param value 名称（已 trim）
 */
public record TargetName(String value) {

    /**
     * 构造（校验形状）。
     *
     * @param value 原始值
     */
    public TargetName {
        value = DeployShapes.requireDisplayName(value, "部署目标名称", DeployErrorCode.DEPLOY_NAME_INVALID);
    }

    /**
     * 从原始值构造。
     *
     * @param value 原始值
     * @return 值对象
     */
    public static TargetName of(String value) {
        return new TargetName(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
