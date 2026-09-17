package com.nexora.system.domain.repository;

import com.nexora.system.domain.model.CustomStatus;
import java.util.List;
import java.util.Optional;

/** 自定义状态仓储。租户级数据，方法一律带 {@code tenantId}。 */
public interface CustomStatusRepository {

    /**
     * 保存。
     *
     * @param status 状态定义
     * @return 保存后的定义
     */
    CustomStatus save(CustomStatus status);

    /**
     * 按租户、对象类型与编码查询。
     *
     * @param tenantId   租户标识
     * @param entityType 业务对象类型
     * @param code       状态编码
     * @return 状态定义，不存在时为空
     */
    Optional<CustomStatus> find(long tenantId, String entityType, String code);

    /**
     * 查某业务对象类型的全部状态（按排序）。
     *
     * @param tenantId   租户标识
     * @param entityType 业务对象类型
     * @return 状态列表
     */
    List<CustomStatus> findAll(long tenantId, String entityType);

    /**
     * 删除。
     *
     * @param tenantId 租户标识
     * @param statusId 状态标识
     */
    void delete(long tenantId, long statusId);
}
