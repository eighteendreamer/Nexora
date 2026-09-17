package com.nexora.system.application;

import com.nexora.system.domain.model.ModuleRegistration;
import com.nexora.system.domain.repository.ModuleRegistrationRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 模块读用例。
 *
 * <p>对应 {@code 04-api-contract.md} §3。模块是平台级运维数据，方法不带 {@code tenantId}。
 */
@Service
@Transactional(readOnly = true)
public class ModuleQueryService {

    private final ModuleRegistrationRepository moduleRegistrationRepository;

    /**
     * 构造服务。
     *
     * @param moduleRegistrationRepository 模块注册仓储
     */
    public ModuleQueryService(ModuleRegistrationRepository moduleRegistrationRepository) {
        this.moduleRegistrationRepository = moduleRegistrationRepository;
    }

    /**
     * 查模块列表（按展示顺序）。
     *
     * <p>返回的是<strong>库里记录的启停状态</strong>，不是运行期的模块注册表：
     * 后者归 M00 的 {@code ModuleRegistry}，它可能还没消费 {@code ModuleToggledEvent}。
     * 管理界面需要的是「我上次设置的是什么」，两者不一致时恰恰说明有问题要查。
     *
     * @return 模块注册信息列表
     */
    public List<ModuleRegistration> listModules() {
        return moduleRegistrationRepository.findAll();
    }
}
