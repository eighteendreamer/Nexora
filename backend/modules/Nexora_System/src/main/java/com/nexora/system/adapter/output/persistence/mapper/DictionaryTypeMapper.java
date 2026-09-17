package com.nexora.system.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.system.adapter.output.persistence.entity.DictionaryTypeEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 字典类型 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 * 复杂查询通过 {@code QueryWrapper} 在仓储实现中组合。
 */
@Mapper
public interface DictionaryTypeMapper extends BaseMapper<DictionaryTypeEntity> {
}
