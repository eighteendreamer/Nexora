package com.nexora.organization.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.model.EmployeeNo;
import com.nexora.organization.domain.repository.EmployeeRepository;
import java.util.Objects;

/**
 * 工号唯一性策略。
 *
 * <p>对应 {@code 02-domain-model.md} §12。工号唯一性是<strong>租户维度</strong>的
 * （{@code uk_employee_no} 为 {@code (tenant_id, employee_no)}），因此校验只需
 * {@code tenantId} 一个维度。
 *
 * <p>为什么是领域服务而不是聚合内方法：唯一性需要查询仓储，跨越了单个聚合的边界。
 * 数据库唯一约束是最终兜底，本策略的价值在于给出<strong>可读的领域错误</strong>
 * 而不是把约束冲突异常抛到接口层。
 */
public class EmployeeNoUniquenessPolicy {

    private final EmployeeRepository employeeRepository;

    public EmployeeNoUniquenessPolicy(EmployeeRepository employeeRepository) {
        this.employeeRepository =
                Objects.requireNonNull(employeeRepository, "员工仓储不能为空");
    }

    /**
     * 断言工号在租户内未被占用。
     *
     * <p>离职员工的工号<strong>不可复用</strong>（设计决策 D12）：复用会让
     * 「离职-复职-再离职」的历史互相覆盖，无法追溯。因此本策略不区分员工状态。
     *
     * @param tenantId   租户标识
     * @param employeeNo 工号
     * @throws NexoraException 工号已被占用
     */
    public void assertAvailable(long tenantId, EmployeeNo employeeNo) {
        if (employeeRepository.existsByEmployeeNo(tenantId, employeeNo)) {
            throw new NexoraException(
                    OrganizationErrorCode.EMPLOYEE_NO_DUPLICATED,
                    "工号 " + employeeNo.value() + " 在租户 " + tenantId + " 内已存在，"
                            + "离职员工的工号亦不可复用");
        }
    }
}
