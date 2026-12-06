package com.nexora.monitor.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.monitor.adapter.output.persistence.entity.AlertEventEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 告警历史事件 Mapper（{@code observability.alert_event}）。
 */
@Mapper
public interface AlertEventMapper extends BaseMapper<AlertEventEntity> {
}
