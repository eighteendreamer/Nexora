package com.nexora.deployment.domain.model;

/**
 * 单阶段的结果（{@code 02-domain-model.md} §五 —— `deployment_step.status` 的值域）。
 *
 * <h2>⚠️ `SKIPPED` 与「跑了但没输出」必须能区分</h2>
 * <p>`SKIPPED` 的 `exitCode` 与 `output` 都是 <strong>null</strong>（不是 0 / 空串）——
 * 库层 CHECK 双向约束（`ck_deploy_step_skip_shape`）。
 * 若把「没跑」记成「退出码 0、输出空」，用户在部署历史里会看到一条
 * 「备份成功」，而实际上<strong>备份根本没执行</strong>（{@code MEMORY.md} 5.7 的同族判据）。
 */
public enum DeployStepStatus {

    /** 成功（退出码 0）。 */
    SUCCEEDED,

    /** 失败（退出码非 0，或通道异常 —— 后者 `exitCode` 记 -1）。 */
    FAILED,

    /** 没跑（该段未配置 / 前置阶段已失败 / 无需回滚）。 */
    SKIPPED;

    /**
     * 是否成功。
     *
     * @return {@code true} 表示成功
     */
    public boolean succeeded() {
        return this == SUCCEEDED;
    }
}
