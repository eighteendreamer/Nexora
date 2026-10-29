package com.nexora.testcase.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.DegradationCollector;
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.organization.api.OrganizationQueryFacade;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * M02 门面调用失败时的错误翻译（用例模块）。
 *
 * <p>本适配器<strong>只有读路径</strong>（M09 的用例没有负责人，
 * 见 {@code 02-domain-model.md} §2 属性表），因此全部按「降级为空 + 降级记录」处理，
 * 没有 503 分支。
 *
 * <p>可达性：M02 的 {@code OrganizationQueryFacadeImpl} 只是
 * {@code employeeRepository.findByTenantAndId(...).map(...)}，<strong>不做异常翻译</strong>，
 * 读库失败时把 Spring 的数据访问异常原样抛出——此前会冒到全局处理器变成 <strong>500</strong>，
 * 而契约要求读接口降级。
 *
 * <p><strong>失败方向是「空」，这是已登记的待拍板项</strong>：角色解析拿不到员工会退化成
 * 「无角色」，写路径最终报 403。本轮只把<strong>运行期失败</strong>从 500 改成
 * 与装配期一致的「降级 + 403 + 降级记录」，<strong>不改方向</strong>。
 */
class OrganizationFacadeAdapterErrorTranslationTest {

    private static final long TENANT = 7L;

    private static <T> ObjectProvider<T> provider(T value) {
        @SuppressWarnings("unchecked")
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }

    private static OrganizationFacadeAdapter adapter(OrganizationQueryFacade facade) {
        return new OrganizationFacadeAdapter(provider(facade));
    }

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    private static void bindRequest() {
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest()));
    }

    @Test
    @DisplayName("按账号查员工失败：降级为空并进入 degradations")
    void 按账号查询失败降级为空并记录降级() {
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findEmployeeByUserId(anyLong(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("organization 库不可用"));

        OrganizationFacadeAdapter adapter = adapter(facade);
        assertThat(adapter.findEmployeeByUserIdQuietly(TENANT, "u-1")).isEmpty();

        assertThat(DegradationCollector.collected())
                .extracting(Degradation::impact)
                .containsExactly("EMPLOYEE_READ_FAILED");
        assertThat(adapter.degradations())
                .as("创建者姓名解析不出来时必须带降级记录，否则用户以为这个人本来没名字")
                .extracting(Degradation::impact)
                .contains("EMPLOYEE_READ_FAILED");
    }

    @Test
    @DisplayName("查不到员工：空且不产生降级记录（反向断言）")
    void 查不到员工时不算降级() {
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findEmployeeByUserId(anyLong(), anyString())).thenReturn(Optional.empty());

        OrganizationFacadeAdapter adapter = adapter(facade);
        assertThat(adapter.findEmployeeByUserIdQuietly(TENANT, "u-1")).isEmpty();
        assertThat(DegradationCollector.collected())
                .as("「这个账号没有员工档案」是正常业务状态（平台管理员就没有）")
                .isEmpty();
        assertThat(adapter.degradations()).isEmpty();
    }

    @Test
    @DisplayName("姓名解析复用同一条降级记录，不会因多次调用重复")
    void 多次解析失败只记一条降级() {
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findEmployeeByUserId(anyLong(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("boom"));

        OrganizationFacadeAdapter adapter = adapter(facade);
        // 一个列表页会为多个操作人各解析一次
        adapter.employeeNameOfOperator(TENANT, "u-1");
        adapter.employeeNameOfOperator(TENANT, "u-2");

        assertThat(DegradationCollector.collected())
                .as("降级收集按 dependency + impact 去重，同一类失败只应留一条")
                .hasSize(1);
    }

    @Test
    @DisplayName("账号为空时短路，不调用门面")
    void 账号为空时短路() {
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        OrganizationFacadeAdapter adapter = adapter(facade);

        assertThat(adapter.findEmployeeByUserIdQuietly(TENANT, null)).isEmpty();
        assertThat(adapter.findEmployeeByUserIdQuietly(TENANT, "  ")).isEmpty();
        assertThat(adapter.employeeNameOfOperator(TENANT, null)).isNull();
        verifyNoInteractions(facade);
    }

    @Test
    @DisplayName("门面缺席：降级为空 + DEPENDENCY_UNAVAILABLE")
    void 门面缺席时降级() {
        OrganizationFacadeAdapter adapter = new OrganizationFacadeAdapter(provider(null));

        assertThat(adapter.findEmployeeByUserIdQuietly(TENANT, "u-1")).isEmpty();
        assertThat(adapter.employeeNameOfOperator(TENANT, "u-1")).isNull();
        assertThat(adapter.degradations())
                .extracting(Degradation::impact)
                .containsExactly("DEPENDENCY_UNAVAILABLE");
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
        bindRequest();
        OrganizationFacadeAdapter adapter = new OrganizationFacadeAdapter(provider(null));
        DegradationCollector.record(Degradation.of(
                "project", "VISIBLE_SCOPE_UNAVAILABLE", "项目模块的降级"));

        assertThat(adapter.degradations())
                .extracting(Degradation::dependency)
                .containsOnly("organization");
    }

    @Test
    @DisplayName("正常返回不被包装")
    void 正常返回不被包装() {
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        EmployeeSnapshot employee = mock(EmployeeSnapshot.class);
        when(employee.name()).thenReturn("张三");
        when(facade.findEmployeeByUserId(TENANT, "u-1")).thenReturn(Optional.of(employee));

        OrganizationFacadeAdapter adapter = adapter(facade);
        assertThat(adapter.findEmployeeByUserIdQuietly(TENANT, "u-1")).containsSame(employee);
        assertThat(adapter.employeeNameOfOperator(TENANT, "u-1")).isEqualTo("张三");
        assertThat(adapter.degradations()).isEmpty();
    }
}
