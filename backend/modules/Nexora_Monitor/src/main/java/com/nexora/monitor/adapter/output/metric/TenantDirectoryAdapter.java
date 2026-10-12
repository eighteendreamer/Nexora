package com.nexora.monitor.adapter.output.metric;

import com.nexora.monitor.domain.port.TenantDirectoryPort;
import com.nexora.tenant.api.TenantQueryFacade;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 租户目录适配器：把 {@link TenantDirectoryPort} 接到 M01 的 {@code api} 上。
 *
 * <h2>⚠️ 只依赖 M01 的 {@code api} 包</h2>
 * <p>{@code AGENTS.md}：跨模块只能经 {@code Public API / Facade}、领域事件、基础设施适配器。
 * 因此本类<strong>不</strong>碰 M01 的 {@code domain} / {@code adapter}。
 *
 * <h2>⚠️ 与 M01 之间是「松耦合」还是「硬依赖」</h2>
 * <p>M12 的 {@code pom} 依赖 {@code Nexora_Tenant} —— 与 M20 依赖 M03 同一形状
 * （核心模块不反向依赖业务模块，无循环）。
 */
@Component("monitorTenantDirectoryAdapter")
public class TenantDirectoryAdapter implements TenantDirectoryPort {

    private final TenantQueryFacade tenantQueryFacade;

    /**
     * 构造。
     *
     * @param tenantQueryFacade M01 的租户查询门面
     */
    public TenantDirectoryAdapter(TenantQueryFacade tenantQueryFacade) {
        this.tenantQueryFacade = tenantQueryFacade;
    }

    @Override
    public List<Long> listActiveTenantIds(int pageNumber, int pageSize) {
        return tenantQueryFacade.listActiveTenantIds(pageNumber, pageSize);
    }
}
