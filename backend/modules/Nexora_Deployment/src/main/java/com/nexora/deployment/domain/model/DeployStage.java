package com.nexora.deployment.domain.model;

/**
 * 部署的五个阶段（{@code 02-domain-model.md} §五 —— `deployment_step.stage` 的值域）。
 *
 * <h2>⚠️ 顺序是<strong>固定</strong>的，且与 {@link #values()} 同序</h2>
 * <p>执行链按本枚举的声明顺序串行跑（{@code DeployOrchestrationService}）。
 * 把顺序写进枚举（而不是服务里的一个数组）是为了让「五段」只有一处定义 ——
 * 库层 CHECK 的五个值也是这五个（`03` 的 {@code ck_deploy_step_stage}）。
 *
 * <h2>⚠️ `HEALTH_CHECK` 会有<strong>多条</strong>记录</h2>
 * <p>重试每跑一次就是一条（`(release_id, stage)` **不唯一** —— `03` 刻意没建唯一索引）。
 * 客户端按 `id` 排序读，不要按 stage 分组。
 */
public enum DeployStage {

    /** 前置检查（可空 —— 空则记一条 `SKIPPED`）。 */
    PRE_CHECK,

    /** 备份（可空；⚠️ `PROTECTED` 环境的发布**必填**，发起时校验）。 */
    BACKUP,

    /** 部署（**必填**）。 */
    DEPLOY,

    /** 健康检查（可空 —— 空则跳过整段，不记 `SKIPPED` 行）。 */
    HEALTH_CHECK,

    /** 回滚（可空；仅在失败且配了 `rollbackCommand` 时执行）。 */
    ROLLBACK;

    /**
     * 是否属于「部署前」阶段（失败时**不**触发回滚 —— 还没动过目标机）。
     *
     * <p>⚠️ 判据是「这一步有没有可能已经改变了目标机的状态」：
     * `PRE_CHECK` / `BACKUP` 只读（备份会写备份文件，但不动部署目录），
     * 因此它们失败时回滚毫无意义，反而会跑一段用户没预期的命令。
     *
     * @return {@code true} 表示失败时不需要回滚
     */
    public boolean isBeforeDeploy() {
        return this == PRE_CHECK || this == BACKUP;
    }
}
