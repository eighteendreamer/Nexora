package com.nexora.project.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 项目视图变更事件（增 / 删 / 改）。
 *
 * <p><strong>第一阶段没有订阅方</strong>（决策 D95 的可裁剪候选）：视图是
 * <strong>个人的配置</strong>，M08 的视图渲染不需要知道别的项目改了视图。
 *
 * <p>本稿仍然发布它，理由是<strong>删除事件比新增事件更容易</strong>：
 * 删除只需确认无订阅方，而新增需要改动命令服务、重跑回归，且订阅方要重新对齐契约。
 * 代价是维护一个当前无人消费的事件类——这个代价可以忽略（构造一个 record
 * 加一次进程内 {@code publishEvent}，没有 IO、没有序列化）。
 *
 * @param tenantId   租户标识
 * @param projectId  项目标识
 * @param viewId     视图标识
 * @param action     变更动作（{@code CREATED} / {@code UPDATED} / {@code DELETED}）
 * @param occurredAt 事件发生时间
 */
public record ProjectViewChangedEvent(
        long tenantId,
        long projectId,
        long viewId,
        String action,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 动作或发生时间为空
     */
    public ProjectViewChangedEvent {
        Objects.requireNonNull(action, "变更动作不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}
