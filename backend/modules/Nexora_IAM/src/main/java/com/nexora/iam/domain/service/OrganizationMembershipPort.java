package com.nexora.iam.domain.service;

/** 验证企业作用域归属，不能仅凭调用方提交的企业编号授权。 */
public interface OrganizationMembershipPort {
    void requireOwned(long tenantId, long organizationId);
}
