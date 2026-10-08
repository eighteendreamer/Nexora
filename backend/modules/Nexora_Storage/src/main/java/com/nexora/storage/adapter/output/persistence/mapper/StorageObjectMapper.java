package com.nexora.storage.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.storage.adapter.output.persistence.entity.StorageObjectEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 对象 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 *
 * <p>⚠️ 本表<strong>没有 jsonb 列</strong>，因此不需要 {@code JsonbStringTypeHandler}。
 *
 * <p>⚠️ <strong>本 Mapper 不得被其它模块 import</strong>（AGENTS.md 模块边界规则：
 * 禁止跨模块的 Mapper 调用）。其它模块只能用 {@code api} 包的 {@code StorageFacade}。
 */
@Mapper
public interface StorageObjectMapper extends BaseMapper<StorageObjectEntity> {
}
