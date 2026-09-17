package com.nexora.system.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.domain.SystemErrorCode;
import java.util.Objects;

/**
 * 字典项。
 *
 * @param id        标识
 * @param tenantId  租户标识
 * @param typeId    所属字典类型
 * @param code      项编码
 * @param label     展示文案
 * @param value     实际值
 * @param sortOrder 排序
 * @param enabled   是否启用
 */
public record DictionaryItem(
        Long id,
        long tenantId,
        long typeId,
        String code,
        String label,
        String value,
        int sortOrder,
        boolean enabled) {

    public DictionaryItem {
        Objects.requireNonNull(code, "字典项编码不能为空");
        if (label == null || label.isBlank()) {
            throw new NexoraException(SystemErrorCode.CONFIG_VALUE_INVALID, "字典项文案不能为空");
        }
    }

    /**
     * 构造字典项。
     *
     * @param id        标识
     * @param tenantId  租户标识
     * @param typeId    字典类型
     * @param code      项编码
     * @param label     文案
     * @param value     值
     * @param sortOrder 排序
     * @param enabled   是否启用
     * @return 字典项
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static DictionaryItem of(
            Long id,
            long tenantId,
            long typeId,
            String code,
            String label,
            String value,
            int sortOrder,
            boolean enabled) {
        return new DictionaryItem(id, tenantId, typeId, code, label, value, sortOrder, enabled);
    }
}
