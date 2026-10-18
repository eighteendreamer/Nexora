package com.nexora.deployment.application;

import com.nexora.deployment.domain.model.DeployEnvironment;
import java.time.Instant;

/**
 * 环境的对外视图（{@code 04} §2.1 端点 1 的返回元素）。
 *
 * <p>⚠️ 比聚合多一个 {@code targetCount}：环境页要显示「这个环境下有几个目标」——
 * 那是**查询期的派生值**，不是聚合的状态（聚合不该为了列表页多存一个计数）。
 *
 * @param id              标识
 * @param name            名称
 * @param protectionLevel 保护级别（`NORMAL` / `PROTECTED`）
 * @param description     描述（可空）
 * @param targetCount     该环境下的目标数（未软删）
 * @param version         版本（乐观锁 —— 前端 PATCH 要回传）
 * @param createdAt       创建时间
 * @param updatedAt       更新时间
 */
public record EnvironmentView(
        long id,
        String name,
        String protectionLevel,
        String description,
        long targetCount,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    /**
     * 由聚合 + 目标数构造。
     *
     * @param environment 聚合
     * @param targetCount 目标数
     * @return 视图
     */
    public static EnvironmentView of(DeployEnvironment environment, long targetCount) {
        return new EnvironmentView(
                environment.id(),
                environment.name().value(),
                environment.protectionLevel().name(),
                environment.description(),
                targetCount,
                environment.version(),
                environment.createdAt(),
                environment.updatedAt());
    }
}
