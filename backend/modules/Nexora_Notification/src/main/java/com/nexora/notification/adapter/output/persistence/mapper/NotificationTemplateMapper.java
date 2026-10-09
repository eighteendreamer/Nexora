package com.nexora.notification.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.notification.adapter.output.persistence.entity.NotificationTemplateEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 模板 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 *
 * <p>⚠️ 没有 jsonb 列，因此不需要 `JsonbStringTypeHandler`。
 *
 * <p>⚠️ <strong>本 Mapper 不得被其它模块 import</strong>（AGENTS.md 模块边界规则：
 * 禁止跨模块的 Mapper 调用）。其它模块只能用 {@code api} 包的
 * {@code NotificationFacade}。
 */
@Mapper
public interface NotificationTemplateMapper extends BaseMapper<NotificationTemplateEntity> {
}
