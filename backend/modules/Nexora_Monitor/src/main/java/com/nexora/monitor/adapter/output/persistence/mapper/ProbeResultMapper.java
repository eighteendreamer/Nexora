package com.nexora.monitor.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.monitor.adapter.output.persistence.entity.ProbeResultEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * ProbeResult Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 *
 * <p>⚠️ <strong>本 Mapper 不得被其它模块 import</strong>（{@code AGENTS.md} 模块边界规则：
 * 禁止跨模块的 Mapper 调用）。其它模块只能用 {@code api} 包的门面。
 */
@Mapper
public interface ProbeResultMapper extends BaseMapper<ProbeResultEntity> {
}
