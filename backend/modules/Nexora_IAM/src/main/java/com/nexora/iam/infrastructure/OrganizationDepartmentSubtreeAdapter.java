package com.nexora.iam.infrastructure;

import com.nexora.iam.domain.service.DepartmentSubtreePort;
import com.nexora.organization.api.DepartmentSnapshot;
import com.nexora.organization.api.OrganizationQueryFacade;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 部门子树查询端口到 M02 的适配器。
 *
 * <p>领域层只认 {@link DepartmentSubtreePort}，跨模块调用被收敛在这一个类里：
 * <ul>
 *   <li>领域层不依赖 {@code com.nexora.organization.api}，模块边界更清晰；</li>
 *   <li>M02 的契约若变更，改动面只有这里一处。</li>
 * </ul>
 *
 * <p>依赖的是 M02 通过 {@code @NamedInterface("api")} 导出的命名接口，
 * 属实施文档 §4.2 允许的 Public API 通信。
 */
@Component
public class OrganizationDepartmentSubtreeAdapter implements DepartmentSubtreePort {

    private final OrganizationQueryFacade organizationQueryFacade;

    public OrganizationDepartmentSubtreeAdapter(OrganizationQueryFacade organizationQueryFacade) {
        this.organizationQueryFacade = organizationQueryFacade;
    }

    @Override
    public List<Long> listSubtreeDepartmentIds(
            long tenantId, long organizationId, long departmentId) {
        return organizationQueryFacade.listSubtree(tenantId, organizationId, departmentId).stream()
                .map(DepartmentSnapshot::id)
                .toList();
    }
}
