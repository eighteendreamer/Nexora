package com.nexora.requirement.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.DegradationCollector;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.api.DepartmentSnapshot;
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.organization.api.OrganizationQueryFacade;
import com.nexora.requirement.domain.RequirementErrorCode;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * M02 门面调用失败时的错误翻译（需求模块）。
 *
 * <p>守的是「门面抛异常」这一分支：此前只判断 Bean 是否存在，
 * 运行期失败会冒到全局处理器变成 500，而契约（01 §4.5.4 / 04 §1.7.2）要求
 * <strong>写路径 503、读路径降级</strong>。
 *
 * <p>边界：<strong>只有抛出才算调用失败</strong>。员工不存在时门面返回空
 * {@code Optional}，那是「这个人不能当负责人」（400），
 * 不能翻译成「组织模块挂了」（503）——两者对用户的指引完全相反。
 */
class OrganizationFacadeAdapterErrorTranslationTest {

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
    void 写路径查询员工失败按503拒绝并保留根因() {
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        DataAccessException failure = new DataAccessResourceFailureException("organization 库不可用");
        when(facade.findEmployee(anyLong(), anyLong())).thenThrow(failure);

        assertThatThrownBy(() -> adapter(facade).requireActiveEmployee(7L, 9L))
                .isInstanceOfSatisfying(NexoraException.class, error -> {
                    assertThat(error.getErrorCode())
                            .isEqualTo(RequirementErrorCode.REQUIREMENT_ORGANIZATION_UNAVAILABLE);
                    assertThat(error.getCause()).isSameAs(failure);
                });
    }

    @Test
    void 员工不存在时是400而不是503() {
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findEmployee(anyLong(), anyLong())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> adapter(facade).requireActiveEmployee(7L, 9L))
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(
                                error.getErrorCode().code())
                        .as("不存在是「不能指派给他」，必须是 400 BAD_REQUEST，"
                                + "而不是「组织模块挂了」的 503")
                        .isEqualTo("BAD_REQUEST"));
    }

    @Test
    void 写路径查询部门失败按503拒绝() {
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        DataAccessException failure = new DataAccessResourceFailureException("boom");
        when(facade.findDepartment(anyLong(), anyLong())).thenThrow(failure);

        assertThatThrownBy(() -> adapter(facade).requireDepartment(7L, 3L))
                .isInstanceOfSatisfying(NexoraException.class, error -> {
                    assertThat(error.getErrorCode())
                            .isEqualTo(RequirementErrorCode.REQUIREMENT_ORGANIZATION_UNAVAILABLE);
                    assertThat(error.getCause()).isSameAs(failure);
                });
    }

    @Test
    void 写路径拒绝时不产生读降级记录() {
        // 写路径是「拒绝」而不是「降级」：若它顺手记了一条 degradations，
        // 本次请求会以错误结束，降级记录既没人读，也会误导排查。
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findDepartment(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("boom"));

        assertThatThrownBy(() -> adapter(facade).requireDepartment(7L, 3L))
                .isInstanceOf(NexoraException.class);

        assertThat(DegradationCollector.collected()).isEmpty();
    }

    @Test
    void 读路径员工查询失败降级为空并进入degradations() {
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findEmployee(anyLong(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("boom"));

        OrganizationFacadeAdapter adapter = adapter(facade);
        assertThat(adapter.findEmployeeQuietly(7L, 9L)).isEmpty();

        assertThat(DegradationCollector.collected())
                .extracting(Degradation::impact)
                .containsExactly("EMPLOYEE_READ_FAILED");
        assertThat(adapter.degradations())
                .as("姓名降级为 #<id> 时必须带降级记录，否则用户以为员工本来没名字")
                .extracting(Degradation::impact)
                .contains("EMPLOYEE_READ_FAILED");
    }

    @Test
    void 按账号查询失败同样降级为空() {
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findEmployeeByUserId(anyLong(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("boom"));

        OrganizationFacadeAdapter adapter = adapter(facade);
        assertThat(adapter.findEmployeeByUserIdQuietly(7L, "u-1")).isEmpty();

        assertThat(adapter.degradations())
                .extracting(Degradation::impact)
                .contains("EMPLOYEE_READ_FAILED");
    }

    @Test
    void 装配期记录与运行期记录合并后两类都保留() {
        // 覆盖 merge 的 declared + 运行期合并分支（此前只测了单侧，是假绿）：
        // 先让门面缺席拿到装配期记录，再手工注入一条运行期记录，两者必须并存。
        bindRequest();
        OrganizationFacadeAdapter adapter = new OrganizationFacadeAdapter(provider(null));
        assertThat(adapter.degradations())
                .extracting(Degradation::impact)
                .containsExactly("DEPENDENCY_UNAVAILABLE");

        DegradationCollector.record(Degradation.of(
                "organization", "EMPLOYEE_READ_FAILED", "运行期注入"));

        assertThat(adapter.degradations())
                .as("装配期「整体不可用」与运行期「员工读失败」是两类影响，必须并存")
                .extracting(Degradation::impact)
                .containsExactlyInAnyOrder("DEPENDENCY_UNAVAILABLE", "EMPLOYEE_READ_FAILED");
    }

    @Test
    void 写路径按账号查员工失败按503拒绝() {
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findEmployeeByUserId(anyLong(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("boom"));

        // 这条守的是审查发现的缺陷：自定义字段的 user 引用校验曾误用读路径方法，
        // 于是「组织模块挂了」被报成 400「引用用户不存在」。
        assertThatThrownBy(() -> adapter(facade).requireEmployeeByUserId(7L, "9"))
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(
                                error.getErrorCode())
                        .isEqualTo(RequirementErrorCode.REQUIREMENT_ORGANIZATION_UNAVAILABLE));
    }

    @Test
    void 编程错误不被伪装成依赖不可用() {
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        NullPointerException programmingError = new NullPointerException("拼写错误");
        when(facade.findEmployee(anyLong(), anyLong())).thenThrow(programmingError);

        assertThatThrownBy(() -> adapter(facade).requireEmployee(7L, 9L))
                .isSameAs(programmingError);
    }

    @Test
    void 门面缺席时读降级写拒绝() {
        OrganizationFacadeAdapter adapter = new OrganizationFacadeAdapter(provider(null));

        assertThat(adapter.findEmployeeQuietly(7L, 9L)).isEmpty();
        assertThat(adapter.degradations()).hasSize(1);

        assertThatThrownBy(() -> adapter.requireActiveEmployee(7L, 9L))
                .isInstanceOfSatisfying(NexoraException.class, error -> assertThat(error.getErrorCode())
                        .isEqualTo(RequirementErrorCode.REQUIREMENT_ORGANIZATION_UNAVAILABLE));
    }

    @Test
    void 正常返回不被包装() {
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        EmployeeSnapshot employee = mock(EmployeeSnapshot.class);
        when(facade.findEmployee(7L, 9L)).thenReturn(Optional.of(employee));

        assertThat(adapter(facade).findEmployeeQuietly(7L, 9L)).containsSame(employee);
    }
}