package com.nexora.organization.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.event.EmployeeCreatedEvent;
import com.nexora.organization.domain.event.EmployeeDisabledEvent;
import com.nexora.organization.domain.event.EmployeeOnboardedEvent;
import com.nexora.organization.domain.event.EmployeePositionChangedEvent;
import com.nexora.organization.domain.event.EmployeeProfileUpdatedEvent;
import com.nexora.organization.domain.event.EmployeeResignedEvent;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 员工聚合测试。
 *
 * <p>对应设计文档 {@code 09-test-plan.md} §2.3。离职是<strong>终态</strong>，
 * 因此「离职后一切变更都被拒绝」这一族断言是本节的重点——
 * 漏掉任何一条都可能让历史数据在离职后被改写。
 */
class EmployeeTest {

    private static final long TENANT_ID = 1L;
    private static final long ORG_ID = 100L;
    private static final String OPERATOR = "tester";

    private static Employee 新建员工() {
        return Employee.create(
                TENANT_ID,
                ORG_ID,
                EmployeeNo.of("E1001"),
                EmployeeName.of("张三"),
                Email.of("zhangsan@acme.com"),
                Phone.of("13800000000"),
                null,
                OPERATOR);
    }

    private static Employee 已落库员工() {
        Employee employee = 新建员工();
        employee.assignId(50L);
        employee.pullDomainEvents();
        return employee;
    }

    private static Employee 已入职员工() {
        Employee employee = 已落库员工();
        employee.onboard(LocalDate.of(2026, 1, 1), OPERATOR);
        employee.pullDomainEvents();
        return employee;
    }

    private static Employee 已离职员工() {
        Employee employee = 已入职员工();
        employee.resign(LocalDate.of(2026, 9, 30), "个人原因", OPERATOR);
        employee.pullDomainEvents();
        return employee;
    }

    private static void 断言错误码(Runnable 动作, OrganizationErrorCode 期望) {
        assertThatThrownBy(动作::run)
                .isInstanceOf(NexoraException.class)
                .extracting(ex -> ((NexoraException) ex).getErrorCode())
                .isEqualTo(期望);
    }

    @Nested
    @DisplayName("创建")
    class 创建 {

        @Test
        void 创建后状态应为PENDING() {
            Employee employee = 新建员工();
            assertThat(employee.getStatus()).isEqualTo(EmployeeStatus.PENDING);
            assertThat(employee.isActive()).isFalse();
            assertThat(employee.getHiredAt()).isNull();
        }

        @Test
        void 创建事件应携带工号() {
            assertThat(新建员工().peekDomainEvents())
                    .first()
                    .isInstanceOf(EmployeeCreatedEvent.class)
                    .extracting(event -> ((EmployeeCreatedEvent) event).employeeNo())
                    .isEqualTo("E1001");
        }

        @Test
        void 邮箱与手机号可缺省() {
            Employee employee = Employee.create(
                    TENANT_ID,
                    ORG_ID,
                    EmployeeNo.of("E2"),
                    EmployeeName.of("李四"),
                    null,
                    null,
                    null,
                    OPERATOR);
            assertThat(employee.getEmail()).isNull();
            assertThat(employee.getPhone()).isNull();
        }
    }

    @Nested
    @DisplayName("入职")
    class 入职 {

        @Test
        void PENDING可入职且记录入职日期() {
            Employee employee = 已落库员工();

            employee.onboard(LocalDate.of(2026, 3, 1), OPERATOR);

            assertThat(employee.getStatus()).isEqualTo(EmployeeStatus.ACTIVE);
            assertThat(employee.getHiredAt()).isEqualTo(LocalDate.of(2026, 3, 1));
            assertThat(employee.isActive()).isTrue();
            assertThat(employee.peekDomainEvents())
                    .first()
                    .isInstanceOf(EmployeeOnboardedEvent.class);
        }

        @Test
        void 入职日期为空时取当天() {
            Employee employee = 已落库员工();
            employee.onboard(null, OPERATOR);

            assertThat(employee.getHiredAt()).isEqualTo(LocalDate.now());
        }

        @Test
        void 重复入职应被拒绝() {
            Employee employee = 已入职员工();

            断言错误码(
                    () -> employee.onboard(LocalDate.of(2026, 5, 1), OPERATOR),
                    OrganizationErrorCode.ILLEGAL_STATUS_TRANSITION);
        }

        @Test
        void 未持久化时入职应失败() {
            assertThatThrownBy(() -> 新建员工().onboard(LocalDate.now(), OPERATOR))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("尚未持久化");
        }
    }

    @Nested
    @DisplayName("离职")
    class 离职 {

        @Test
        void ACTIVE可离职且记录日期与原因() {
            Employee employee = 已入职员工();

            employee.resign(LocalDate.of(2026, 9, 30), " 个人原因 ", OPERATOR);

            assertThat(employee.getStatus()).isEqualTo(EmployeeStatus.RESIGNED);
            assertThat(employee.getResignedAt()).isEqualTo(LocalDate.of(2026, 9, 30));
            assertThat(employee.peekDomainEvents())
                    .first()
                    .isInstanceOf(EmployeeResignedEvent.class)
                    .extracting(event -> ((EmployeeResignedEvent) event).reason())
                    .isEqualTo("个人原因");
        }

        @Test
        void DISABLED可离职() {
            Employee employee = 已入职员工();
            employee.disable("停职", OPERATOR);
            employee.pullDomainEvents();

            employee.resign(LocalDate.of(2026, 9, 30), "离职", OPERATOR);

            assertThat(employee.getStatus()).isEqualTo(EmployeeStatus.RESIGNED);
        }

        @Test
        void PENDING不可离职() {
            断言错误码(
                    () -> 已落库员工().resign(LocalDate.of(2026, 9, 30), "x", OPERATOR),
                    OrganizationErrorCode.ILLEGAL_STATUS_TRANSITION);
        }

        @Test
        void 重复离职应被拒绝() {
            断言错误码(
                    () -> 已离职员工().resign(LocalDate.of(2026, 10, 1), "x", OPERATOR),
                    OrganizationErrorCode.EMPLOYEE_RESIGNED);
        }

        @Test
        void 离职日期早于入职日期应被拒绝() {
            断言错误码(
                    () -> 已入职员工().resign(LocalDate.of(2025, 12, 31), "x", OPERATOR),
                    OrganizationErrorCode.EMPLOYEE_RESIGN_DATE_INVALID);
        }

        @Test
        void 离职日期为空应失败() {
            assertThatThrownBy(() -> 已入职员工().resign(null, "x", OPERATOR))
                    .isInstanceOf(NullPointerException.class);
        }
    }

    @Nested
    @DisplayName("离职终态")
    class 离职终态 {

        @Test
        void 离职后不可禁用() {
            断言错误码(
                    () -> 已离职员工().disable("x", OPERATOR),
                    OrganizationErrorCode.EMPLOYEE_RESIGNED);
        }

        @Test
        void 离职后不可启用() {
            断言错误码(
                    () -> 已离职员工().enable(OPERATOR),
                    OrganizationErrorCode.EMPLOYEE_RESIGNED);
        }

        @Test
        void 离职后不可变更岗位() {
            断言错误码(
                    () -> 已离职员工().changePosition(9L, OPERATOR),
                    OrganizationErrorCode.EMPLOYEE_RESIGNED);
        }

        @Test
        void 离职后不可绑定账号() {
            断言错误码(
                    () -> 已离职员工().bindUser("u-1", OPERATOR),
                    OrganizationErrorCode.EMPLOYEE_RESIGNED);
        }

        @Test
        void 离职后档案本身仍可修改() {
            Employee employee = 已离职员工();

            employee.updateProfile(
                    EmployeeName.of("张三（曾用名）"),
                    Email.of("new@acme.com"),
                    Phone.of("13900000000"),
                    OPERATOR);

            assertThat(employee.getName().value()).isEqualTo("张三（曾用名）");
            assertThat(employee.peekDomainEvents())
                    .first()
                    .isInstanceOf(EmployeeProfileUpdatedEvent.class);
        }
    }

    @Nested
    @DisplayName("禁用与启用")
    class 禁用与启用 {

        @Test
        void ACTIVE可禁用并产生事件() {
            Employee employee = 已入职员工();

            employee.disable("停职调查", OPERATOR);

            assertThat(employee.getStatus()).isEqualTo(EmployeeStatus.DISABLED);
            assertThat(employee.peekDomainEvents())
                    .first()
                    .isInstanceOf(EmployeeDisabledEvent.class);
        }

        @Test
        void DISABLED可启用且不产生事件() {
            Employee employee = 已入职员工();
            employee.disable("停职", OPERATOR);
            employee.pullDomainEvents();

            employee.enable(OPERATOR);

            assertThat(employee.getStatus()).isEqualTo(EmployeeStatus.ACTIVE);
            assertThat(employee.peekDomainEvents()).isEmpty();
        }

        @Test
        void PENDING不可禁用() {
            断言错误码(
                    () -> 已落库员工().disable("x", OPERATOR),
                    OrganizationErrorCode.ILLEGAL_STATUS_TRANSITION);
        }

        @Test
        void ACTIVE不可重复启用() {
            断言错误码(
                    () -> 已入职员工().enable(OPERATOR),
                    OrganizationErrorCode.ILLEGAL_STATUS_TRANSITION);
        }
    }

    @Nested
    @DisplayName("档案与岗位")
    class 档案与岗位 {

        @Test
        void 修改档案应产生事件() {
            Employee employee = 已落库员工();

            employee.updateProfile(
                    EmployeeName.of("张三丰"), Email.of("zsf@acme.com"), null, OPERATOR);

            assertThat(employee.getName().value()).isEqualTo("张三丰");
            assertThat(employee.getEmail().value()).isEqualTo("zsf@acme.com");
            assertThat(employee.getPhone()).isNull();
            assertThat(employee.peekDomainEvents())
                    .first()
                    .isInstanceOf(EmployeeProfileUpdatedEvent.class);
        }

        @Test
        void 档案未变化时不产生事件() {
            Employee employee = 已落库员工();
            employee.updateProfile(
                    EmployeeName.of("张三"),
                    Email.of("zhangsan@acme.com"),
                    Phone.of("13800000000"),
                    OPERATOR);

            assertThat(employee.peekDomainEvents()).isEmpty();
        }

        @Test
        void 变更岗位应产生带新旧标识的事件() {
            Employee employee = 已入职员工();

            employee.changePosition(9L, OPERATOR);

            assertThat(employee.getPositionId()).isEqualTo(9L);
            assertThat(employee.peekDomainEvents())
                    .first()
                    .isInstanceOf(EmployeePositionChangedEvent.class)
                    .satisfies(event -> {
                        EmployeePositionChangedEvent changed = (EmployeePositionChangedEvent) event;
                        assertThat(changed.oldPositionId()).isNull();
                        assertThat(changed.newPositionId()).isEqualTo(9L);
                    });
        }

        @Test
        void 岗位未变化时不产生事件() {
            Employee employee = 已入职员工();
            employee.changePosition(null, OPERATOR);

            assertThat(employee.peekDomainEvents()).isEmpty();
        }
    }

    @Nested
    @DisplayName("绑定账号")
    class 绑定账号 {

        @Test
        void 首次绑定应成功并裁剪空白() {
            Employee employee = 已入职员工();

            employee.bindUser("  u-100  ", OPERATOR);

            assertThat(employee.getUserId()).isEqualTo("u-100");
        }

        @Test
        void 重复绑定应被拒绝() {
            Employee employee = 已入职员工();
            employee.bindUser("u-100", OPERATOR);

            断言错误码(
                    () -> employee.bindUser("u-200", OPERATOR),
                    OrganizationErrorCode.EMPLOYEE_ALREADY_BOUND);
        }

        @Test
        void 账号标识为空应被拒绝() {
            Employee employee = 已入职员工();
            assertThatThrownBy(() -> employee.bindUser("  ", OPERATOR))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    @DisplayName("assertNotResigned 对非离职状态放行")
    void 非离职状态放行() {
        已入职员工().assertNotResigned("任意动作");
    }
}
