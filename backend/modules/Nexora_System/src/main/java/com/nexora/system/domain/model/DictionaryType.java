package com.nexora.system.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.domain.SystemErrorCode;
import java.util.Objects;

/**
 * 字典类型。
 *
 * <p>两级配置：{@code tenantId = 0} 为平台内置，租户可自定义自己的字典。
 *
 * @param id          标识
 * @param tenantId    租户标识
 * @param code        编码
 * @param name        名称
 * @param description 说明
 * @param builtIn     是否内置
 */
public record DictionaryType(
        Long id,
        long tenantId,
        DictionaryCode code,
        String name,
        String description,
        boolean builtIn) {

    public DictionaryType {
        Objects.requireNonNull(code, "字典编码不能为空");
        if (name == null || name.isBlank()) {
            throw new NexoraException(SystemErrorCode.CONFIG_VALUE_INVALID, "字典名称不能为空");
        }
    }

    /**
     * 构造字典类型。
     *
     * @param id          标识
     * @param tenantId    租户标识
     * @param code        编码
     * @param name        名称
     * @param description 说明
     * @param builtIn     是否内置
     * @return 字典类型
     */
    public static DictionaryType of(
            Long id,
            long tenantId,
            DictionaryCode code,
            String name,
            String description,
            boolean builtIn) {
        return new DictionaryType(id, tenantId, code, name, description, builtIn);
    }

    /**
     * 断言可删除。
     *
     * <p>内置字典类型不可删除：平台代码可能依赖它，删掉会让别人的下拉框变空。
     *
     * @throws NexoraException 不可删除时
     */
    public void assertDeletable() {
        if (builtIn) {
            throw new NexoraException(
                    SystemErrorCode.DICTIONARY_BUILT_IN_IMMUTABLE,
                    "内置字典类型不可删除：" + code.value());
        }
    }
}
