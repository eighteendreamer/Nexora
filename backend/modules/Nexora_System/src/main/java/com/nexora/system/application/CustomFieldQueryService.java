package com.nexora.system.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.domain.SystemErrorCode;
import com.nexora.system.domain.model.CustomFieldDefinition;
import com.nexora.system.domain.repository.CustomFieldRepository;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 自定义字段读用例。
 *
 * <p>对应 {@code 04-api-contract.md} §7。全部是租户级数据，方法一律带 {@code tenantId}。
 *
 * <p><strong>只读不解释语义</strong>：取值返回的是字符串映射，本模块不知道
 * {@code user} 类型的值指向谁——那需要跨模块查询，会让 M04 依赖 M01–M03
 * （决策 D14）。解释取值是使用方业务模块的事。
 */
@Service
@Transactional(readOnly = true)
public class CustomFieldQueryService {

    private final CustomFieldRepository customFieldRepository;

    /**
     * 构造服务。
     *
     * @param customFieldRepository 自定义字段仓储
     */
    public CustomFieldQueryService(CustomFieldRepository customFieldRepository) {
        this.customFieldRepository = customFieldRepository;
    }

    /**
     * 查某业务对象类型的字段定义列表。
     *
     * @param tenantId   租户标识
     * @param entityType 业务对象类型
     * @return 字段定义列表
     * @throws NexoraException 业务对象类型为空
     */
    public List<CustomFieldDefinition> listDefinitions(long tenantId, String entityType) {
        return customFieldRepository.findDefinitions(tenantId, requireEntityType(entityType));
    }

    /**
     * 查某业务对象的全部字段取值。
     *
     * @param tenantId   租户标识
     * @param entityType 业务对象类型
     * @param entityId   业务对象标识
     * @return 字段标识 → 取值
     * @throws NexoraException 业务对象类型为空
     */
    public Map<Long, String> findValues(long tenantId, String entityType, long entityId) {
        return customFieldRepository.findValues(tenantId, requireEntityType(entityType), entityId);
    }

    /**
     * 统计某字段定义已有多少条取值（删除影响行数）。
     *
     * <p>对应 {@code GET /custom-fields/{fieldId}/impact}（决策 D26）。界面据此提示
     * 「将删除 N 条取值」并要求二次确认——没有这个接口，管理员就是在不知情的情况下丢数据。
     *
     * <p>先确认定义存在：对不存在的字段返回 0，会让界面显示「删除不会影响任何数据」，
     * 这比报错危险得多。
     *
     * @param tenantId 租户标识
     * @param fieldId  字段标识
     * @return 取值条数
     * @throws NexoraException 字段定义不存在
     */
    public long countValues(long tenantId, long fieldId) {
        customFieldRepository
                .findDefinition(tenantId, fieldId)
                .orElseThrow(() -> new NexoraException(
                        SystemErrorCode.CUSTOM_FIELD_NOT_FOUND, "字段定义不存在，id=" + fieldId));
        return customFieldRepository.countValues(tenantId, fieldId);
    }

    private static String requireEntityType(String entityType) {
        if (entityType == null || entityType.isBlank()) {
            throw new NexoraException(SystemErrorCode.CONFIG_VALUE_INVALID, "业务对象类型不能为空");
        }
        return entityType.trim();
    }
}
