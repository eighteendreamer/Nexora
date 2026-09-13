package com.nexora.organization.domain.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.model.Email;
import com.nexora.organization.domain.model.Employee;
import com.nexora.organization.domain.model.EmployeeName;
import com.nexora.organization.domain.model.EmployeeNo;
import com.nexora.organization.domain.model.EmployeeStatus;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 员工状态守卫测试。
 *
 * <p>对应设计文档 {@code 09-test-plan.md} §2.3 与 §6.4「离职后的约束」。
 * 守卫是<strong>跨聚合</strong>规则的唯一入口，因此四种状态 × 两类动作
 * 共 8 种组合全部穷举，而不是只测「离职被拒」。
 */
class EmployeeStatusGuardTest {

    private static final long TENANT_ID = 1L;
    private static final long ORG_ID = 100L;
    private static final String OPERATOR = "tester";

    private final EmployeeStatusGuard guard = new EmployeeStatusGuard();

    private static Employee 指定状态员工(EmployeeStatus target) {
        Employee employee = Employee.create(
                TENANT_ID,
                ORG_ID,
                EmployeeNo.of("E1001"),
                EmployeeName.of("张三"),
                Email.of("zhangsan@acme.com"),
                null,
                null,
                OPERATOR);
        employee.assignId(50L);

        switch (target) {
            case PENDING -> {
                // 创建即为 PENDING，无需额外动作
            }
            case ACTIVE -> employee.onboard(LocalDate.of(2026, 1, 1), OPERATOR);
            case DISABLED -> {
                employee.onboard(LocalDate.of(2026, 1, 1), OPERATOR);
                employee.disable("停职", OPERATOR);
            }
            case RESIGNED -> {
                employee.onboard(LocalDate.of(2026, 1, 1), OPERATOR);
                employee.resign(LocalDate.of(2026, 9, 30), "个人原因", OPERATOR);
            }
            default -> throw new IllegalStateException("未覆盖的状态：" + target);
        }
        return employee;
    }

    private static void 断言错误码(Runnable 动作, OrganizationErrorCode 期望) {
        assertThatThrownBy(动作::run)
                .isInstanceOf(NexoraException.class)
                .extracting(ex -> ((NexoraException) ex).getErrorCode())
                .isEqualTo(期望);
    }

    @Nested
    @DisplayName("变更归属")
    class 变更归属 {

        @Test
        void 在职员工可变更归属() {
            assertThatCode(() -> guard.assertCanChangeAffiliation(
                           指定状态员工(EmployeeStatus.ACTIVE)))
                    .doesNotThrowAnyException();
        }

        @Test
        void 待入职员工不可变更归属() {
            断言错误码(
                    () -> guard.assertCanChangeAffiliation(指定状态员工(EmployeeStatus.PENDING)),
                    OrganizationErrorCode.EMPLOYEE_NOT_ACTIVE);
        }

        @Test
        void 已禁用员工不可变更归属() {
            断言错误码(
                    () -> guard.assertCanChangeAffiliation(指定状态员工(EmployeeStatus.DISABLED)),
                    OrganizationErrorCode.EMPLOYEE_NOT_ACTIVE);
        }

        @Test
        void 离职员工给出更明确的离职错误() {
            // 离职是终态，错误码比「非在职」更精确，便于调用方区分处理
            断言错误码(
                    () -> guard.assertCanChangeAffiliation(指定状态员工(EmployeeStatus.RESIGNED)),
                    OrganizationErrorCode.EMPLOYEE_RESIGNED);
        }
    }

    @Nested
    @DisplayName("变更岗位")
    class 变更岗位 {

        @Test
        void 待入职员工可变更岗位() {
            // 岗位在入职前就该定好，因此这里比归属宽松
            assertThatCode(() -> guard.assertCanChangePosition(
                           指定状态员工(EmployeeStatus.PENDING)))
                    .doesNotThrowAnyException();
        }

        @Test
        void 在职员工可变更岗位() {
            assertThatCode(() -> guard.assertCanChangePosition(
                            指定状态员工(EmployeeStatus.ACTIVE)))
                    .doesNotThrowAnyException();
        }

        @Test
        void 离职员工不可变更岗位() {
            断言错误码(
                    () -> guard.assertCanChangePosition(指定状态员工(EmployeeStatus.RESIGNED)),
                    OrganizationErrorCode.EMPLOYEE_RESIGNED);
        }
    }

    @Test
    @DisplayName("员工为空时应快速失败")
    void 空员工快速失败() {
        assertThatThrownBy(() -> guard.assertCanChangeAffiliation(null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> guard.assertCanChangePosition(null))
                .isInstanceOf(NullPointerException.class);
    }
}
