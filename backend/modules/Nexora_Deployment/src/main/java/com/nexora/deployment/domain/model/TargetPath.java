package com.nexora.deployment.domain.model;

/**
 * 部署目录（值对象，{@code 02-domain-model.md} §六）。
 *
 * <p>规则：以 `/` 开头、不含 `..`、不含换行、≤ 512 —— 与库层
 * {@code ck_deploy_target_path_shape} 逐字同源。
 *
 * @param value 绝对路径
 */
public record TargetPath(String value) {

    /**
     * 构造（校验形状）。
     *
     * @param value 原始值
     */
    public TargetPath {
        value = DeployShapes.requirePath(value);
    }

    /**
     * 从原始值构造。
     *
     * @param value 原始值
     * @return 值对象
     */
    public static TargetPath of(String value) {
        return new TargetPath(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
