package com.nexora.task.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.DegradationCollector;
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.organization.api.OrganizationQueryFacade;
import com.nexora.task.api.TaskApiErrorCode;
import com.nexora.task.domain.TaskErrorCode;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * M02 门面调用失败时的错误翻译（任务模块）。
 *
 * <p>守的是「门面<strong>抛异常</strong>」这一分支。此前本适配器只判断 Bean 是否存在，
 * 运行期失败会冒到全局处理器变成 <strong>500</strong>，而契约 §1.7 要求
 * <strong>写路径 503、读路径降级 + 降级记录</strong>。
 *
 * <p>M02 的 {@code OrganizationQueryFacadeImpl} 不做异常翻译
 * （{@code employeeRepository.findByTenantAndId(...).map(...)}），
 * 读库失败时把 Spring 的数据访问异常原样抛出——因此这条分支是<strong>可达</strong>的。
 *
 * <p><strong>边界：只有抛出才算调用失败。</strong>员工不存在时门面返回空
 * {@code Optional}，那是「这个人不能当负责人」（404），不能翻译成
 * 「组织模块挂了」（503）——两者对用户的指引完全相反。
 */
class OrganizationFacadeAdapterErrorTranslationTest {

    private static final long TENANT = 7L;

    private static final long EMPLOYEE = 9L;

    private static <T> ObjectProvider<T> provider(T value) {
        @SuppressWarnings("unchecked")
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }

    private static OrganizationFacadeAdapter adapter(OrganizationQueryFacade facade) {
        return new OrganizationFacadeAdapter(provider(facade));
    }

    private static EmployeeSnapshot activeEmployee() {
        EmployeeSnapshot employee = mock(EmployeeSnapshot.class);
        when(employee.active()).thenReturn(true);
        when(employee.status()).thenReturn("ACTIVE");
        return employee;
    }

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    private static void bindRequest() {
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest()));
    }

    // ── 写路径：拒绝 ───────────────────────────────────────────────────

    @Test
    @DisplayName("写路径查询员工失败：503 且保留根因")
    void 写路径查询员工失败按503拒绝并保留根因() {
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        DataAccessException failure = new DataAccessResourceFailureException("organization 库不可用");
        when(facade.findEmployee(anyLong(), anyLong())).thenThrow(failure);

        assertThatThrownBy(() -> adapter(facade).requireEmployee(TENANT, EMPLOYEE))
                .isInstanceOfSatisfying(NexoraException.class, error -> {
                    assertThat(error.getErrorCode())
                            .isEqualTo(TaskApiErrorCode.API_DEPENDENCY_MISSING);
                    assertThat(error.getCause())
                            .as("保留 cause 才能让运维看到是「连不上库」而不是「业务拒绝」")
                            .isSameAs(failure);
                });
    }

    @Test
    @DisplayName("写路径查不到员工：空 Optional 而不是 503")
    void 员工不存在时返回空而不抛() {
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findEmployee(anyLong(), anyLong())).thenReturn(Optional.empty());

        assertThat(adapter(facade).requireEmployee(TENANT, EMPLOYEE))
                .as("「确实没有这个人」是有效答案，由调用方翻成 404；"
                        + "若在这里变 503，用户会以为系统挂了而不敢改输入")
                .isEmpty();
    }

    @Test
    @DisplayName("写路径断言在职：员工不存在 → 404 而不是 503")
    void 员工不存在时是404而不是503() {
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findEmployee(anyLong(), anyLong())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> adapter(facade).requireActiveEmployee(TENANT, EMPLOYEE))
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(
                                error.getErrorCode())
                        .isEqualTo(TaskErrorCode.TASK_ASSIGNEE_NOT_FOUND));
    }

    @Test
    @DisplayName("写路径断言在职：员工已离职 → 404 而不是 503")
    void 员工已离职时是404而不是503() {
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        EmployeeSnapshot resigned = mock(EmployeeSnapshot.class);
        when(resigned.active()).thenReturn(false);
        when(resigned.status()).thenReturn("RESIGNED");
        when(facade.findEmployee(anyLong(), anyLong())).thenReturn(Optional.of(resigned));

        assertThatThrownBy(() -> adapter(facade).requireActiveEmployee(TENANT, EMPLOYEE))
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(
                                error.getErrorCode())
                        .isEqualTo(TaskErrorCode.TASK_ASSIGNEE_NOT_FOUND));
    }

    @Test
    @DisplayName("写路径断言在职：查询失败 → 503")
    void 写路径断言在职时查询失败按503拒绝() {
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findEmployee(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("boom"));

        assertThatThrownBy(() -> adapter(facade).requireActiveEmployee(TENANT, EMPLOYEE))
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(
                                error.getErrorCode())
                        .isEqualTo(TaskApiErrorCode.API_DEPENDENCY_MISSING));
    }

    @Test
    @DisplayName("写路径拒绝时不产生降级记录")
    void 写路径拒绝时不产生读降级记录() {
        // 写路径是「拒绝」而不是「降级」：请求整体失败，响应里没有 data，
        // 降级记录既没人读，也会让排查的人以为「部分成功」。
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findEmployee(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("boom"));

        assertThatThrownBy(() -> adapter(facade).requireEmployee(TENANT, EMPLOYEE))
                .isInstanceOf(NexoraException.class);

        assertThat(DegradationCollector.collected()).isEmpty();
    }

    // ── 读路径：降级 ───────────────────────────────────────────────────

    @Test
    @DisplayName("按账号查员工失败：降级为空并进入 degradations")
    void 按账号查询失败降级为空并记录降级() {
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findEmployeeByUserId(anyLong(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("boom"));

        OrganizationFacadeAdapter adapter = adapter(facade);
        assertThat(adapter.findEmployeeByUserIdQuietly(TENANT, "u-1")).isEmpty();

        assertThat(DegradationCollector.collected())
                .extracting(Degradation::impact)
                .containsExactly("EMPLOYEE_READ_FAILED");
        assertThat(adapter.degradations())
                .as("员工身份解析不出来时必须带降级记录，否则前端只能显示「无角色」"
                        + "而不知道是模块挂了")
                .extracting(Degradation::impact)
                .contains("EMPLOYEE_READ_FAILED");
    }

    @Test
    @DisplayName("按账号查不到员工：空且不产生降级记录（反向断言）")
    void 查不到员工时不算降级() {
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findEmployeeByUserId(anyLong(), anyString())).thenReturn(Optional.empty());

        OrganizationFacadeAdapter adapter = adapter(facade);
        assertThat(adapter.findEmployeeByUserIdQuietly(TENANT, "u-1")).isEmpty();
        assertThat(DegradationCollector.collected())
                .as("「这个账号没有员工档案」是正常业务状态（平台管理员就没有），"
                        + "记成降级会让每个管理员登录都报一次告警")
                .isEmpty();
        assertThat(adapter.degradations()).isEmpty();
    }

    @Test
    @DisplayName("按账号查员工：入参为空时短路，不调用门面")
    void 账号为空时短路() {
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        OrganizationFacadeAdapter adapter = adapter(facade);

        assertThat(adapter.findEmployeeByUserIdQuietly(TENANT, null)).isEmpty();
        assertThat(adapter.findEmployeeByUserIdQuietly(TENANT, "  ")).isEmpty();
        org.mockito.Mockito.verifyNoInteractions(facade);
    }

    // ── 装配期与合并 ───────────────────────────────────────────────────

    @Test
    @DisplayName("门面缺席：读降级、写 503")
    void 门面缺席时读降级写拒绝() {
        OrganizationFacadeAdapter adapter = new OrganizationFacadeAdapter(provider(null));

        assertThat(adapter.findEmployeeByUserIdQuietly(TENANT, "u-1")).isEmpty();
        assertThat(adapter.degradations())
                .extracting(Degradation::impact)
                .containsExactly("DEPENDENCY_UNAVAILABLE");

        assertThatThrownBy(() -> adapter.requireEmployee(TENANT, EMPLOYEE))
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(
                                error.getErrorCode())
                        .isEqualTo(TaskApiErrorCode.API_DEPENDENCY_MISSING));
    }

    @Test
    @DisplayName("装配期记录与运行期记录合并后两类都保留")
    void 装配期记录与运行期记录合并后两类都保留() {
        bindRequest();
        OrganizationFacadeAdapter adapter = new OrganizationFacadeAdapter(provider(null));
        assertThat(adapter.degradations())
                .extracting(Degradation::impact)
                .containsExactly("DEPENDENCY_UNAVAILABLE");

        DegradationCollector.record(Degradation.of(
                "organization", "EMPLOYEE_READ_FAILED", "运行期注入"));

        assertThat(adapter.degradations())
                .as("「整体缺席」与「这一次查询失败」是两类影响，共用 impact 会互相吞并")
                .extracting(Degradation::impact)
                .containsExactlyInAnyOrder("DEPENDENCY_UNAVAILABLE", "EMPLOYEE_READ_FAILED");
    }

    @Test
    @DisplayName("只返回 organization 依赖的记录：别的模块的降级不得被夹带")
    void 不夹带其他依赖的降级记录() {
        // 复刻 TaskAccessGuard#degradations() 的拼接方式：多个适配器各自 merge 后拼接。
        // 若本类不按 dependency 过滤，同一条记录会被每个适配器再报一遍
        // （2026-10-28 集成实测到 2 条重复的 VISIBLE_SCOPE_UNAVAILABLE）。
        bindRequest();
        OrganizationFacadeAdapter adapter = new OrganizationFacadeAdapter(provider(null));
        DegradationCollector.record(Degradation.of(
                "project", "VISIBLE_SCOPE_UNAVAILABLE", "项目模块的降级"));

        assertThat(adapter.degradations())
                .extracting(Degradation::dependency)
                .containsOnly("organization");
    }

    // ── 不翻译编程错误 ─────────────────────────────────────────────────

    @Test
    @DisplayName("编程错误不被伪装成依赖不可用")
    void 编程错误不被伪装成依赖不可用() {
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        NullPointerException programmingError = new NullPointerException("拼写错误");
        when(facade.findEmployee(anyLong(), anyLong())).thenThrow(programmingError);

        assertThatThrownBy(() -> adapter(facade).requireEmployee(TENANT, EMPLOYEE))
                .as("只捕 DataAccessException：把 NPE 也翻成 503 会让真正的缺陷永远看不见")
                .isSameAs(programmingError);
    }

    @Test
    @DisplayName("正常返回不被包装")
    void 正常返回不被包装() {
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        EmployeeSnapshot employee = activeEmployee();
        when(facade.findEmployee(TENANT, EMPLOYEE)).thenReturn(Optional.of(employee));

        assertThat(adapter(facade).requireEmployee(TENANT, EMPLOYEE)).containsSame(employee);
        assertThat(adapter(facade).requireActiveEmployee(TENANT, EMPLOYEE)).isSameAs(employee);
    }
}
