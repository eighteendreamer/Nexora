package com.nexora.organization.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.organization.domain.model.EmployeeDepartment;
import com.nexora.organization.domain.repository.EmployeeDepartmentRepository;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 主部门唯一性策略测试。
 *
 * <p>对应设计文档 {@code 09-test-plan.md} §3.1 与设计决策 D20。
 * 本策略只负责「清除其它主部门标记」，唯一性的<strong>正确性</strong>由
 * 数据库部分唯一索引 {@code uk_emp_dept_primary} 兜底——两者分工不同，
 * 这里固化的是前者：它必须清除、且必须保留目标部门。
 */
class PrimaryDepartmentPolicyTest {

    private static final long TENANT_ID = 1L;
    private static final long ORG_ID = 100L;
    private static final long EMPLOYEE_ID = 50L;
    private static final String OPERATOR = "tester";

    private EmployeeDepartmentRepository repository;
    private PrimaryDepartmentPolicy policy;

    @BeforeEach
    void 初始化() {
        repository = mock(EmployeeDepartmentRepository.class);
        policy = new PrimaryDepartmentPolicy(repository);
    }

    private static EmployeeDepartment 关系(long departmentId, boolean primary) {
        EmployeeDepartment relation = EmployeeDepartment.create(
                TENANT_ID, ORG_ID, EMPLOYEE_ID, departmentId, primary,
                LocalDate.of(2026, 1, 1), OPERATOR);
        relation.assignId(departmentId);
        return relation;
    }

    @Test
    @DisplayName("应清除其它部门的主部门标记并持久化")
    void 清除其它主部门() {
        EmployeeDepartment other = 关系(20L, true);
        EmployeeDepartment target = 关系(21L, false);
        when(repository.findByEmployee(TENANT_ID, ORG_ID, EMPLOYEE_ID))
                .thenReturn(List.of(other, target));

        policy.clearOtherPrimary(TENANT_ID, ORG_ID, EMPLOYEE_ID, 21L, OPERATOR);

        assertThat(other.isPrimary()).isFalse();
        assertThat(target.isPrimary()).isFalse();
        verify(repository).save(other);
    }

    @Test
    @DisplayName("目标部门的主部门标记不应被清除")
    void 保留目标部门() {
        EmployeeDepartment target = 关系(21L, true);
        when(repository.findByEmployee(TENANT_ID, ORG_ID, EMPLOYEE_ID))
                .thenReturn(List.of(target));

        policy.clearOtherPrimary(TENANT_ID, ORG_ID, EMPLOYEE_ID, 21L, OPERATOR);

        assertThat(target.isPrimary()).isTrue();
    }

    @Test
    @DisplayName("非主部门关系不应被写回")
    void 非主部门不写回() {
        EmployeeDepartment other = 关系(20L, false);
        when(repository.findByEmployee(TENANT_ID, ORG_ID, EMPLOYEE_ID))
                .thenReturn(List.of(other));

        policy.clearOtherPrimary(TENANT_ID, ORG_ID, EMPLOYEE_ID, 21L, OPERATOR);

        verify(repository, org.mockito.Mockito.never()).save(other);
    }

    @Test
    @DisplayName("没有其它主部门时不应产生写操作")
    void 无其它主部门时不写() {
        when(repository.findByEmployee(TENANT_ID, ORG_ID, EMPLOYEE_ID))
                .thenReturn(List.of(关系(21L, true)));

        policy.clearOtherPrimary(TENANT_ID, ORG_ID, EMPLOYEE_ID, 21L, OPERATOR);

        verify(repository, org.mockito.Mockito.never())
                .save(org.mockito.ArgumentMatchers.any(EmployeeDepartment.class));
    }
}
