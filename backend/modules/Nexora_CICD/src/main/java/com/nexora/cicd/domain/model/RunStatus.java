package com.nexora.cicd.domain.model;

/**
 * 运行状态（{@code 02-domain-model.md} §4.2 —— 五态）。
 *
 * <pre>
 * PENDING → RUNNING → { SUCCEEDED | FAILED | CANCELLED }
 * PENDING → CANCELLED（未启动前可取消——干净）
 * 终态 → 任何（全部拒绝；重试 = 新 run，D7）
 * </pre>
 *
 * <p>⚠️ 库层同源：{@code ck_ci_run_status} + {@code ck_ci_run_status_shape}（五态**各一条**
 * 双向形状约束：{@code started_at} / {@code finished_at} / {@code failed_step_name} 的
 * 必有 / 必空矩阵）。
 */
public enum RunStatus {

    /** 已入队，等待执行线程接单（`started_at` 必空）。 */
    PENDING,

    /** 执行中（`started_at` 必有，`finished_at` 必空）。 */
    RUNNING,

    /** 全部步骤 0 退出码（两个时间必有，失败步名必空）。 */
    SUCCEEDED,

    /** 任一步非零 / 闸门拒 / 通道异常（两个时间必有，**失败步名必有**）。 */
    FAILED,

    /** 已取消（`finished_at` 必有；`started_at` **可空**——未启动前可取消；失败步名必空）。 */
    CANCELLED;

    /**
     * 是否终态。
     *
     * @return {@code true} = SUCCEEDED / FAILED / CANCELLED
     */
    public boolean isTerminal() {
        return this == SUCCEEDED || this == FAILED || this == CANCELLED;
    }

    /**
     * 是否活跃（并发闸门把它视作「占位」——{@code uk_ci_run_active} 的谓词）。
     *
     * @return {@code true} = PENDING / RUNNING
     */
    public boolean isActive() {
        return this == PENDING || this == RUNNING;
    }
}
