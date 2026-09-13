package com.nexora.organization.domain.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.model.EmployeeNo;
import com.nexora.organization.domain.repository.EmployeeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 工号唯一性策略测试。
 *
 * <p>对应设计文档 {@code 09-test-plan.md} §3.1。工号唯一性是<strong>租户维度</strong>的，
 * 因此这里同时固化「校验只按租户」这一事实——策略若被改成按企业校验，
 * 会出现「同租户两个企业用同一工号」的数据事故。
 */
class EmployeeNoUniquenessPolicyTest {

    private static final long TENANT_ID = 1L;

    private EmployeeRepository employeeRepository;
    private EmployeeNoUniquenessPolicy policy;

    @BeforeEach
    void 初始化() {
        employeeRepository = mock(EmployeeRepository.class);
        policy = new EmployeeNoUniquenessPolicy(employeeRepository);
    }

    @Test
    @DisplayName("工号未被占用时应放行")
    void 未占用放行() {
        when(employeeRepository.existsByEmployeeNo(eq(TENANT_ID), any(EmployeeNo.class)))
                .thenReturn(false);

        assertThatCode(() -> policy.assertAvailable(TENANT_ID, EmployeeNo.of("E1001")))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("工号已被占用时应抛出可读的领域错误")
    void 已占用拒绝() {
        when(employeeRepository.existsByEmployeeNo(eq(TENANT_ID), any(EmployeeNo.class)))
                .thenReturn(true);

        assertThatThrownBy(() -> policy.assertAvailable(TENANT_ID, EmployeeNo.of("E1001")))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("E1001")
                .extracting(ex -> ((NexoraException) ex).getErrorCode())
                .isEqualTo(OrganizationErrorCode.EMPLOYEE_NO_DUPLICATED);
    }

    @Test
    @DisplayName("错误信息应说明离职员工工号亦不可复用")
    void 错误信息说明不可复用() {
        when(employeeRepository.existsByEmployeeNo(eq(TENANT_ID), any(EmployeeNo.class)))
                .thenReturn(true);

        assertThatThrownBy(() -> policy.assertAvailable(TENANT_ID, EmployeeNo.of("E1001")))
                .hasMessageContaining("不可复用");
    }
}
