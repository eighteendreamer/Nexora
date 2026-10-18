package com.nexora.deployment.domain.model;

/**
 * 发布的类型（{@code 02-domain-model.md} §4.1）。
 *
 * <h2>⚠️ `ROLLBACK` 是<strong>一次新发布</strong>，不是「把原单改回去」</h2>
 * <p>它有自己的五段与历史，`rollbackOfReleaseId` 指向被回滚的那条。
 * 因此「回滚」在库层就是一条新行 —— 原单保持 `SUCCEEDED`（历史事实）。
 *
 * <h2>⚠️ 与 `ROLLED_BACK` 状态的区别（最容易混的一处）</h2>
 * <ul>
 *   <li>{@code kind=ROLLBACK}：<strong>人</strong>发起的一次新变更（端点 #17）；</li>
 *   <li>{@code status=ROLLED_BACK}：<strong>同一单内</strong>的自动回滚
 *       （健康检查失败后 `rollbackCommand` 成功）—— 它是**结果**，不是新单。</li>
 * </ul>
 * 两条路径的语义不同，不能用一个概念覆盖。
 */
public enum ReleaseKind {

    /** 正常部署。 */
    DEPLOY,

    /** 回滚类发布（`rollbackOfReleaseId` 必填 —— 库层双向 CHECK）。 */
    ROLLBACK;

    /**
     * 是否回滚类。
     *
     * @return {@code true} 表示回滚
     */
    public boolean isRollback() {
        return this == ROLLBACK;
    }

    /**
     * 本次发布的主阶段（真正「改变目标机」的那一段）。
     *
     * <p>五段里 `PRE_CHECK` / `BACKUP` / `HEALTH_CHECK` 对两种类型都一样，
     * 只有中间那段不同：普通发布跑 `DEPLOY`，回滚类跑 `ROLLBACK`。
     * 把它写在这里（而不是执行器里的 if）是为了让「回滚类发布跑哪段命令」只有一处定义。
     *
     * @return 主阶段
     */
    public DeployStage mainStage() {
        return this == ROLLBACK ? DeployStage.ROLLBACK : DeployStage.DEPLOY;
    }
}
