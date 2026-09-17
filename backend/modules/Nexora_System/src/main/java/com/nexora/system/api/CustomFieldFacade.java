package com.nexora.system.api;

import java.util.List;
import java.util.Map;

/**
 * 自定义字段读取门面。
 *
 * <p>供业务模块渲染与校验自己挂载的扩展字段。字段定义是<strong>租户级</strong>数据，
 * 因此每个方法都要求显式给出 {@code tenantId}——业务模块的调用上下文里
 * 通常已经有租户标识，而漏掉它会读到另一个租户的字段定义。
 *
 * <p><strong>本模块只提供机制，不校验业务语义</strong>：{@code user} /
 * {@code department} 类型的取值是否是本租户的有效对象，由使用方业务模块负责
 * （{@code 02-domain-model.md} §8.2）。放在本模块会让它依赖 M01–M03，
 * 模块边界彻底破裂。
 */
public interface CustomFieldFacade {

    /**
     * 查某业务对象类型的字段定义列表（按排序）。
     *
     * @param tenantId   租户标识
     * @param entityType 业务对象类型（如 {@code project}）
     * @return 字段定义快照列表，无定义时为空列表
     */
    List<CustomFieldDefinitionSnapshot> definitions(long tenantId, String entityType);

    /**
     * 查某业务对象的全部扩展字段取值。
     *
     * <p>返回「字段标识 → 取值」而不是「字段编码 → 取值」：编码是定义侧的稳定标识，
     * 而取值表按字段标识关联，用编码做键会让本方法必须先把定义全查一遍。
     *
     * @param tenantId   租户标识
     * @param entityType 业务对象类型
     * @param entityId   业务对象标识
     * @return 字段标识 → 取值，无取值时为空映射
     */
    Map<Long, String> values(long tenantId, String entityType, long entityId);
}
