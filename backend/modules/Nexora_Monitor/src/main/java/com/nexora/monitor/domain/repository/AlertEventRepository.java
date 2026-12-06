package com.nexora.monitor.domain.repository;

import com.nexora.monitor.domain.model.AlertEvent;
import java.util.List;

/**
 * 告警历史事件仓储（append-only）。
 */
public interface AlertEventRepository {

    /**
     * 追加一条告警历史事件。
     *
     * @param event 事件
     * @return 落库后的事件
     */
    AlertEvent insert(AlertEvent event);

    /**
     * 按告警查询最近的历史事件（按发生时刻倒序）。
     *
     * @param tenantId 租户标识
     * @param alertId  告警标识
     * @param limit    最大条数
     * @return 事件列表
     */
    List<AlertEvent> findRecentByAlert(long tenantId, long alertId, int limit);
}
