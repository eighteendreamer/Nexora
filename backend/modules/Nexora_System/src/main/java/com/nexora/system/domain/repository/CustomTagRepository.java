package com.nexora.system.domain.repository;

import com.nexora.system.domain.model.CustomTag;
import java.util.List;
import java.util.Optional;

/** 自定义标签仓储。租户级数据，方法一律带 {@code tenantId}。 */
public interface CustomTagRepository {

    /**
     * 保存。
     *
     * @param tag 标签定义
     * @return 保存后的定义
     */
    CustomTag save(CustomTag tag);

    /**
     * 按租户、对象类型与编码查询。
     *
     * @param tenantId   租户标识
     * @param entityType 业务对象类型
     * @param code       标签编码
     * @return 标签定义，不存在时为空
     */
    Optional<CustomTag> find(long tenantId, String entityType, String code);

    /**
     * 查某业务对象类型的全部标签。
     *
     * @param tenantId   租户标识
     * @param entityType 业务对象类型
     * @return 标签列表
     */
    List<CustomTag> findAll(long tenantId, String entityType);

    /**
     * 删除。
     *
     * @param tenantId 租户标识
     * @param tagId    标签标识
     */
    void delete(long tenantId, long tagId);
}
