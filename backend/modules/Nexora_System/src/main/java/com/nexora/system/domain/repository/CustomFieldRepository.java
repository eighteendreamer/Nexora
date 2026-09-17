package com.nexora.system.domain.repository;

import com.nexora.system.domain.model.CustomFieldCode;
import com.nexora.system.domain.model.CustomFieldDefinition;
import com.nexora.system.domain.model.CustomFieldValue;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 自定义字段仓储。全部是**租户级**数据，方法一律带 {@code tenantId}。
 */
public interface CustomFieldRepository {

    /**
     * 保存字段定义。
     *
     * @param definition 定义
     * @return 保存后的定义
     */
    CustomFieldDefinition saveDefinition(CustomFieldDefinition definition);

    /**
     * 按标识查字段定义。
     *
     * @param tenantId 租户标识
     * @param fieldId  字段标识
     * @return 定义，不存在时为空
     */
    Optional<CustomFieldDefinition> findDefinition(long tenantId, long fieldId);

    /**
     * 按编码查字段定义。
     *
     * @param tenantId   租户标识
     * @param entityType 业务对象类型
     * @param code       字段编码
     * @return 定义，不存在时为空
     */
    Optional<CustomFieldDefinition> findDefinition(long tenantId, String entityType, CustomFieldCode code);

    /**
     * 查某业务对象类型的全部字段定义（按排序）。
     *
     * @param tenantId   租户标识
     * @param entityType 业务对象类型
     * @return 定义列表
     */
    List<CustomFieldDefinition> findDefinitions(long tenantId, String entityType);

    /**
     * 删除字段定义（其取值随外键级联删除）。
     *
     * @param tenantId 租户标识
     * @param fieldId  字段标识
     */
    void deleteDefinition(long tenantId, long fieldId);

    /**
     * 统计某字段已有多少条取值。
     *
     * <p>删除字段定义前必须调它并展示给操作者：删定义会**连带删除所有取值**，
     * 不告知就是在让人不知情地丢数据。
     *
     * @param tenantId 租户标识
     * @param fieldId  字段标识
     * @return 取值条数
     */
    long countValues(long tenantId, long fieldId);

    /**
     * 整体替换某业务对象的自定义字段取值。
     *
     * @param tenantId   租户标识
     * @param entityType 业务对象类型
     * @param entityId   业务对象标识
     * @param values     字段标识 → 取值
     */
    void replaceValues(long tenantId, String entityType, long entityId, Map<Long, String> values);

    /**
     * 查某业务对象的全部自定义字段取值。
     *
     * @param tenantId   租户标识
     * @param entityType 业务对象类型
     * @param entityId   业务对象标识
     * @return 字段标识 → 取值
     */
    Map<Long, String> findValues(long tenantId, String entityType, long entityId);

    /**
     * 保存单条取值。
     *
     * @param value 取值
     * @return 保存后的取值
     */
    CustomFieldValue saveValue(CustomFieldValue value);
}
