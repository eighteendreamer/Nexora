package com.nexora.system.domain.repository;

import com.nexora.system.domain.model.DictionaryCode;
import com.nexora.system.domain.model.DictionaryItem;
import com.nexora.system.domain.model.DictionaryType;
import java.util.List;
import java.util.Optional;

/**
 * 字典仓储。
 *
 * <p>两级配置，**所有方法都显式带 {@code tenantId}**，且不提供「不带租户查全部」的重载——
 * 否则调用方很容易写出跨租户读到别人字典的查询，而这类错误不会报错。
 */
public interface DictionaryRepository {

    /**
     * 保存字典类型。
     *
     * @param type 字典类型
     * @return 保存后的类型
     */
    DictionaryType saveType(DictionaryType type);

    /**
     * 按租户与编码查字典类型。
     *
     * @param tenantId 租户标识
     * @param code     编码
     * @return 字典类型，不存在时为空
     */
    Optional<DictionaryType> findType(long tenantId, DictionaryCode code);

    /**
     * 按标识查字典类型。
     *
     * @param tenantId 租户标识
     * @param typeId   类型标识
     * @return 字典类型，不存在时为空
     */
    Optional<DictionaryType> findTypeById(long tenantId, long typeId);

    /**
     * 查某租户的全部字典类型。
     *
     * @param tenantId 租户标识
     * @return 类型列表
     */
    List<DictionaryType> findAllTypes(long tenantId);

    /**
     * 删除字典类型（其字典项随外键级联删除）。
     *
     * @param tenantId 租户标识
     * @param typeId   类型标识
     */
    void deleteType(long tenantId, long typeId);

    /**
     * 保存字典项。
     *
     * @param item 字典项
     * @return 保存后的项
     */
    DictionaryItem saveItem(DictionaryItem item);

    /**
     * 查某字典类型下的全部项（按排序）。
     *
     * @param tenantId 租户标识
     * @param typeId   类型标识
     * @return 字典项列表
     */
    List<DictionaryItem> findItems(long tenantId, long typeId);

    /**
     * 删除字典项。
     *
     * @param tenantId 租户标识
     * @param itemId   项标识
     */
    void deleteItem(long tenantId, long itemId);
}
