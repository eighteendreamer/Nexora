package com.nexora.iam.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.core.audit.AuditEvent;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.iam.application.UserCommandService;
import com.nexora.iam.domain.model.PasswordHash;
import com.nexora.iam.domain.model.User;
import com.nexora.iam.domain.model.UserStatus;
import com.nexora.iam.domain.model.Username;
import com.nexora.iam.domain.repository.UserRepository;
import com.nexora.iam.domain.service.PasswordPolicy;
import com.nexora.organization.api.DepartmentSnapshot;
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.organization.api.OrganizationQueryFacade;
import com.nexora.organization.api.OrganizationSnapshot;
import com.nexora.organization.domain.event.EmployeeResignedEvent;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 员工离职订阅者测试。
 *
 * <p>对应 {@code 09-test-plan.md} §3.6 的「订阅 EmployeeResignedEvent 停用账号且幂等」。
 *
 * <p>用桩替代 M02 的门面与仓储，聚焦验证**本类自己的分支逻辑**：
 * 未绑定账号 / 标识非数值 / 账号不存在 都只记日志不报错（这些是正常情况，
 * 员工可以没有账号），只有真正存在且未禁用的账号才被停用。
 */
class EmployeeResignedListenerTest {

    private static final long TENANT = 1L;
    private static final long EMPLOYEE_ID = 500L;
    private static final long ACCOUNT_ID = 900L;
    private static final String BCRYPT = "$2a$10$" + "a".repeat(53);

    private InMemoryUserRepository userRepository;
    private StubFacade facade;
    private EmployeeResignedListener listener;

    @BeforeEach
    void setUp() {
        userRepository = new InMemoryUserRepository();
        facade = new StubFacade();
        UserCommandService userCommandService =
                new UserCommandService(
                        userRepository,
                        PasswordPolicy.withDefaults(),
                        // PasswordEncoder 有 encode/matches 两个方法，不是函数接口，直接用真实实现
                        new BcryptPasswordEncoder(),
                        event -> {
                        },
                        event -> {
                        });
        listener = new EmployeeResignedListener(facade, userRepository, userCommandService);
    }

    private User givenAccount(UserStatus status) {
        User user =
                User.create(
                        TENANT,
                        Username.of("zhangsan"),
                        com.nexora.iam.domain.model.DisplayName.of("张三"),
                        PasswordHash.of(BCRYPT),
                        null,
                        null,
                        "tester");
        user.assignId(ACCOUNT_ID);
        if (status == UserStatus.DISABLED) {
            user.disable("历史操作", "tester");
        }
        userRepository.stored.put(ACCOUNT_ID, user);
        return user;
    }

    private static EmployeeResignedEvent event() {
        return EmployeeResignedEvent.of(
                TENANT, 7L, EMPLOYEE_ID, LocalDate.of(2026, 9, 30), "个人原因");
    }

    @Test
    @DisplayName("员工绑定了账号时，离职应停用该账号")
    void 离职停用账号() {
        User user = givenAccount(UserStatus.ACTIVE);
        facade.employeeUserId = String.valueOf(ACCOUNT_ID);

        listener.onEmployeeResigned(event());

        assertThat(user.getStatus()).isEqualTo(UserStatus.DISABLED);
        assertThat(user.canLogin()).isFalse();
    }

    @Test
    @DisplayName("员工未绑定账号时不做任何事（正常情况，不是错误）")
    void 未绑定账号不处理() {
        User user = givenAccount(UserStatus.ACTIVE);
        facade.employeeUserId = null;

        listener.onEmployeeResigned(event());

        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    @DisplayName("账号标识非数值时只记日志，不抛异常")
    void 标识非数值不抛异常() {
        User user = givenAccount(UserStatus.ACTIVE);
        facade.employeeUserId = "u-abc";

        listener.onEmployeeResigned(event());

        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    @DisplayName("账号在本模块不存在时只记日志")
    void 账号不存在不抛异常() {
        facade.employeeUserId = "123456";

        listener.onEmployeeResigned(event());

        assertThat(userRepository.stored).isEmpty();
    }

    @Test
    @DisplayName("账号已禁用时保持幂等，不重复处理")
    void 已禁用时幂等() {
        User user = givenAccount(UserStatus.DISABLED);

        listener.onEmployeeResigned(event());

        assertThat(user.getStatus()).isEqualTo(UserStatus.DISABLED);
    }

    @Test
    @DisplayName("员工档案不存在时不做任何事")
    void 员工不存在不处理() {
        User user = givenAccount(UserStatus.ACTIVE);
        facade.employeeExists = false;

        listener.onEmployeeResigned(event());

        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    // ------------------------------------------------------------ 桩

    private static final class StubFacade implements OrganizationQueryFacade {

        private String employeeUserId = String.valueOf(ACCOUNT_ID);
        private boolean employeeExists = true;

        @Override
        public Optional<EmployeeSnapshot> findEmployee(long tenantId, long employeeId) {
            if (!employeeExists) {
                return Optional.empty();
            }
            return Optional.of(
                    new EmployeeSnapshot(
                            employeeId,
                            tenantId,
                            7L,
                            employeeUserId,
                            "E1001",
                            "张三",
                            null,
                            null,
                            null,
                            "RESIGNED",
                            false,
                            null,
                            LocalDate.of(2026, 9, 30),
                            null,
                            null));
        }

        @Override
        public Optional<OrganizationSnapshot> findOrganization(long tenantId, long organizationId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<EmployeeSnapshot> findEmployeeByUserId(long tenantId, String userId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<DepartmentSnapshot> findDepartment(long tenantId, long departmentId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<DepartmentSnapshot> listDepartments(long tenantId, long organizationId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<DepartmentSnapshot> listSubtree(
                long tenantId, long organizationId, long departmentId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Long> listEmployeeIdsByDepartment(long tenantId, long departmentId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean isActiveEmployee(long tenantId, long employeeId) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class InMemoryUserRepository implements UserRepository {

        private final Map<Long, User> stored = new HashMap<>();

        @Override
        public Optional<User> findById(long tenantId, long userId) {
            return Optional.ofNullable(stored.get(userId));
        }

        @Override
        public User save(User user) {
            stored.put(user.getId(), user);
            return user;
        }

        @Override
        public Optional<User> findByUsername(long tenantId, Username username) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean existsByUsername(long tenantId, Username username) {
            throw new UnsupportedOperationException();
        }

        @Override
        public long countAll() {
            // 离职事件订阅用不到跨租户计数，与其它未使用的方法一致地不支持
            throw new UnsupportedOperationException();
        }

        @Override
        public PageSlice<User> page(
                long tenantId, UserStatus status, String keyword, int pageNumber, int pageSize) {
            throw new UnsupportedOperationException();
        }
    }
}
