package com.nexora.system.domain.repository;

import com.nexora.system.domain.model.ModuleRegistration;
import java.util.List;
import java.util.Optional;

/** 模块注册仓储。模块是平台级运维数据，方法不带 {@code tenantId}。 */
public interface ModuleRegistrationRepository {

    /**
     * 保存（存在则更新）。
     *
     * @param registration 注册信息
     * @return 保存后的注册信息
     */
    ModuleRegistration save(ModuleRegistration registration);

    /**
     * 按模块短名查询。
     *
     * @param moduleName 模块短名
     * @return 注册信息，不存在时为空
     */
    Optional<ModuleRegistration> find(String moduleName);

    /**
     * 查全部模块。
     *
     * @return 注册信息列表
     */
    List<ModuleRegistration> findAll();
}
