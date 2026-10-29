package com.nexora.project.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.DegradationCollector;
import com.nexora.organization.api.DepartmentSnapshot;
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.organization.api.OrganizationQueryFacade;
import com.nexora.organization.api.OrganizationSnapshot;
import com.nexora.project.domain.ProjectErrorCode;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * M02 门面调用失败时的错误翻译（项目模块）。
 *
 * <p>本适配器是<strong>唯一同时有读路径与写路径</strong>的 M02 适配器：
 * <ul>
 *   <li>{@code require*}：写校验（企业存在 / 员工在职）。失败必须 <strong>503</strong>；</li>
 *   <li>{@code find*Quietly}：姓名、部门名、部门路径解析。失败<strong>降级</strong>为
 *       空并记一条降级记录。</li>
 * </ul>
 *
 * <p>可达性：M02 的 {@code OrganizationQueryFacadeImpl} 只是
 * {@code repository.findByTenantAndId(...).map(...)}，<strong>不做异常翻译</strong>，
 * 读库失败时把 Spring 的数据访问异常原样抛出。此前本适配器<strong>零捕获</strong>，
 * 于是「门面在、调用失败」会一路冒到全局处理器变成 <strong>500</strong>。
 *
 * <p><strong>为什么写路径不能降级</strong>：见 {@link #写路径查询企业失败报503而非404()} 等
 * 三条用例的注释——降级后都会变成「看起来合理的 4xx」，比 500 更难排查。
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

    private static DataAccessResourceFailureException boom() {
        return new DataAccessResourceFailureException("模拟 M02 读库失败");
    }

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    /** 绑定一个请求上下文——{@code DegradationCollector} 是请求级的，无上下文时静默丢弃。 */
    private static void bindRequest() {
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest()));
    }

    // ---------------------------------------------------------------- 写路径：503

    @Test
    @DisplayName("写路径查询企业失败：503 而非 404「归属企业不存在」")
    void 写路径查询企业失败报503而非404() {
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findOrganization(anyLong(), anyLong())).thenThrow(boom());
        OrganizationFacadeAdapter adapter = adapter(facade);

        assertThatThrownBy(() -> adapter.requireOrganization(TENANT, 11L))
                .isInstanceOfSatisfying(NexoraException.class, exception -> {
                    // ⚠️ 必须是 503：降级为空会被 ProjectCommandService 翻成
                    //    PROJECT_ORGANIZATION_NOT_FOUND（404），用户会去核对一个
                    //    本来就正确的企业 id，而真相是组织模块挂了。
                    assertThat(exception.getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_ORGANIZATION_UNAVAILABLE);
                    assertThat(exception.getErrorCode().httpStatus())
                            .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    // 保留 cause：否则日志里看不出是读库失败还是别的
                    assertThat(exception.getCause()).isInstanceOf(DataAccessResourceFailureException.class);
                });
    }

    @Test
    @DisplayName("写路径查询员工失败：503 而非 404「员工不存在」")
    void 写路径查询员工失败报503而非404() {
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findEmployee(anyLong(), anyLong())).thenThrow(boom());
        OrganizationFacadeAdapter adapter = adapter(facade);

        assertThatThrownBy(() -> adapter.requireEmployee(TENANT, 21L))
                .isInstanceOfSatisfying(NexoraException.class, exception -> {
                    assertThat(exception.getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_ORGANIZATION_UNAVAILABLE);
                    assertThat(exception.getCause()).isInstanceOf(DataAccessResourceFailureException.class);
                });
    }

    @Test
    @DisplayName("写路径查询在职状态失败：503 而非 409「已离职或已禁用」")
    void 写路径查询在职状态失败报503而非409() {
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.isActiveEmployee(anyLong(), anyLong())).thenThrow(boom());
        OrganizationFacadeAdapter adapter = adapter(facade);

        assertThatThrownBy(() -> adapter.requireActiveEmployee(TENANT, 21L))
                .isInstanceOfSatisfying(NexoraException.class, exception -> {
                    // ⚠️ 降级为 false 会被报成 PROJECT_MEMBER_EMPLOYEE_INACTIVE（409），
                    //    文案是「已离职或已禁用」——调用方会去查一个状态正常的员工。
                    assertThat(exception.getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_ORGANIZATION_UNAVAILABLE);
                });
    }

    @Test
    @DisplayName("写路径调用失败不产生读降级记录（写请求整体失败，响应无 data）")
    void 写路径失败不记录降级() {
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findEmployee(anyLong(), anyLong())).thenThrow(boom());
        OrganizationFacadeAdapter adapter = adapter(facade);

        assertThatThrownBy(() -> adapter.requireEmployee(TENANT, 21L))
                .isInstanceOf(NexoraException.class);

        // 反向断言：降级语义是「响应里缺了哪部分数据」，写请求没有 data 可缺。
        // 若这里开始记降级，说明有人把读路径的模板套到了写路径上。
        assertThat(adapter.degradations()).isEmpty();
    }

    @Test
    @DisplayName("确实不存在的企业仍然返回空（不能被当成故障）")
    void 企业不存在不报503() {
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findOrganization(anyLong(), anyLong())).thenReturn(Optional.empty());
        OrganizationFacadeAdapter adapter = adapter(facade);

        assertThat(adapter.requireOrganization(TENANT, 11L)).isEmpty();
        // 有效业务答案不记降级：否则列表里会出现一条根本不存在的「降级提示」
        assertThat(adapter.degradations()).isEmpty();
    }

    @Test
    @DisplayName("确实已离职的员工仍然返回 false（不能被当成故障）")
    void 员工不在职不报503() {
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.isActiveEmployee(anyLong(), anyLong())).thenReturn(false);
        OrganizationFacadeAdapter adapter = adapter(facade);

        assertThat(adapter.requireActiveEmployee(TENANT, 21L)).isFalse();
        assertThat(adapter.degradations()).isEmpty();
    }

    // ---------------------------------------------------------------- 读路径：降级

    @Test
    @DisplayName("读路径按账号查员工失败：降级为空并进入 degradations")
    void 按账号查询失败降级并记录() {
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findEmployeeByUserId(anyLong(), anyString())).thenThrow(boom());
        OrganizationFacadeAdapter adapter = adapter(facade);

        assertThat(adapter.findEmployeeByUserIdQuietly(TENANT, "u-1")).isEmpty();

        List<Degradation> degradations = adapter.degradations();
        assertThat(degradations).hasSize(1);
        assertThat(degradations.get(0).dependency()).isEqualTo("organization");
        assertThat(degradations.get(0).impact()).isEqualTo("ORGANIZATION_READ_FAILED");
        assertThat(degradations.get(0).hint()).isNotBlank();
    }

    @Test
    @DisplayName("读路径查企业失败：降级为空并记录")
    void 查企业失败降级并记录() {
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findOrganization(anyLong(), anyLong())).thenThrow(boom());
        OrganizationFacadeAdapter adapter = adapter(facade);

        assertThat(adapter.findOrganizationQuietly(TENANT, 11L)).isEmpty();
        assertThat(adapter.degradations())
                .singleElement()
                .satisfies(degradation -> assertThat(degradation.impact())
                        .isEqualTo("ORGANIZATION_READ_FAILED"));
    }

    @Test
    @DisplayName("读路径查员工失败：降级为空并记录")
    void 查员工失败降级并记录() {
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findEmployee(anyLong(), anyLong())).thenThrow(boom());
        OrganizationFacadeAdapter adapter = adapter(facade);

        assertThat(adapter.findEmployeeQuietly(TENANT, 21L)).isEmpty();
        assertThat(adapter.degradations()).hasSize(1);
    }

    @Test
    @DisplayName("读路径查部门列表失败：降级为空列表并记录")
    void 查部门列表失败降级并记录() {
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.listDepartments(anyLong(), anyLong())).thenThrow(boom());
        OrganizationFacadeAdapter adapter = adapter(facade);

        assertThat(adapter.listDepartmentsQuietly(TENANT, 11L)).isEmpty();
        assertThat(adapter.degradations()).hasSize(1);
    }

    @Test
    @DisplayName("读路径查单个部门失败：降级为空并记录")
    void 查部门失败降级并记录() {
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findDepartment(anyLong(), anyLong())).thenThrow(boom());
        OrganizationFacadeAdapter adapter = adapter(facade);

        assertThat(adapter.findDepartmentQuietly(TENANT, 31L)).isEmpty();
        assertThat(adapter.degradations()).hasSize(1);
    }

    @Test
    @DisplayName("同名读失败多次只记一条（按 dependency+impact 去重）")
    void 同一失败重复发生只记一条() {
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findEmployee(anyLong(), anyLong())).thenThrow(boom());
        OrganizationFacadeAdapter adapter = adapter(facade);

        adapter.findEmployeeQuietly(TENANT, 21L);
        adapter.findEmployeeQuietly(TENANT, 22L);
        adapter.findEmployeeQuietly(TENANT, 23L);

        // 列表页逐行解析姓名，一次请求会调 N 次——不能报 N 条
        assertThat(adapter.degradations()).hasSize(1);
    }

    @Test
    @DisplayName("读路径查询确实为空：不算降级")
    void 读路径查不到不算降级() {
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findEmployee(anyLong(), anyLong())).thenReturn(Optional.empty());
        when(facade.findDepartment(anyLong(), anyLong())).thenReturn(Optional.empty());
        when(facade.listDepartments(anyLong(), anyLong())).thenReturn(List.of());
        OrganizationFacadeAdapter adapter = adapter(facade);

        adapter.findEmployeeQuietly(TENANT, 21L);
        adapter.findDepartmentQuietly(TENANT, 31L);
        adapter.listDepartmentsQuietly(TENANT, 11L);

        // 「读不到」与「确实没有」必须区分，否则每次正常的空结果都会带一条假提示
        assertThat(adapter.degradations()).isEmpty();
    }

    @Test
    @DisplayName("正常返回不包装、不记降级")
    void 正常返回不记降级() {
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findEmployee(anyLong(), anyLong()))
                .thenReturn(Optional.of(mock(EmployeeSnapshot.class)));
        when(facade.findOrganization(anyLong(), anyLong()))
                .thenReturn(Optional.of(mock(OrganizationSnapshot.class)));
        when(facade.findDepartment(anyLong(), anyLong()))
                .thenReturn(Optional.of(mock(DepartmentSnapshot.class)));
        OrganizationFacadeAdapter adapter = adapter(facade);

        assertThat(adapter.findEmployeeQuietly(TENANT, 21L)).isPresent();
        assertThat(adapter.findOrganizationQuietly(TENANT, 11L)).isPresent();
        assertThat(adapter.findDepartmentQuietly(TENANT, 31L)).isPresent();
        assertThat(adapter.degradations()).isEmpty();
    }

    // ---------------------------------------------------------------- 装配期 vs 运行期

    @Test
    @DisplayName("门面缺席：读返回空且不调用门面，写抛 503")
    void 门面缺席读写分向() {
        bindRequest();
        OrganizationFacadeAdapter adapter = adapter(null);

        assertThat(adapter.findEmployeeQuietly(TENANT, 21L)).isEmpty();
        assertThat(adapter.listDepartmentsQuietly(TENANT, 11L)).isEmpty();
        assertThatThrownBy(() -> adapter.requireEmployee(TENANT, 21L))
                .isInstanceOfSatisfying(NexoraException.class, exception ->
                        assertThat(exception.getErrorCode())
                                .isEqualTo(ProjectErrorCode.PROJECT_ORGANIZATION_UNAVAILABLE));
    }

    @Test
    @DisplayName("装配期降级与运行期降级并存：两条都出现，互不吞并")
    void 装配期与运行期并存() {
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findEmployee(anyLong(), anyLong())).thenThrow(boom());
        OrganizationFacadeAdapter adapter = adapter(facade);

        // 手工模拟「另一处已记下装配期降级」——装配期那条来自 Bean 缺失，
        // 而运行期这条来自查库失败；impact 不同，去重不能把它们合并掉。
        DegradationCollector.record(Degradation.of(
                "organization", "ORGANIZATION_NAME_UNAVAILABLE", "组织模块当前不可用"));
        adapter.findEmployeeQuietly(TENANT, 21L);

        assertThat(adapter.degradations())
                .extracting(Degradation::impact)
                .containsExactlyInAnyOrder("ORGANIZATION_NAME_UNAVAILABLE", "ORGANIZATION_READ_FAILED");
    }

    @Test
    @DisplayName("degradations 只返回本依赖的记录，不夹带别的模块")
    void 不夹带别的依赖() {
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findEmployee(anyLong(), anyLong())).thenThrow(boom());
        OrganizationFacadeAdapter adapter = adapter(facade);

        DegradationCollector.record(Degradation.of("project", "LABEL_NAME_UNAVAILABLE", "别的依赖"));
        adapter.findEmployeeQuietly(TENANT, 21L);

        // AccessGuard 是逐个适配器拼接 degradations()，不过滤会让一条降级报 N 次
        assertThat(adapter.degradations())
                .extracting(Degradation::dependency)
                .containsOnly("organization");
    }

    // ---------------------------------------------------------------- 边界

    @Test
    @DisplayName("空账号直接返回空且不调用门面")
    void 空账号短路() {
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        OrganizationFacadeAdapter adapter = adapter(facade);

        assertThat(adapter.findEmployeeByUserIdQuietly(TENANT, null)).isEmpty();
        assertThat(adapter.findEmployeeByUserIdQuietly(TENANT, "  ")).isEmpty();

        // 空入参是调用方的编程问题，不是「模块不可用」——不该白跑一次远程调用
        verifyNoInteractions(facade);
        assertThat(adapter.degradations()).isEmpty();
    }

    @Test
    @DisplayName("编程错误不被翻译成 503")
    void 编程错误不翻译() {
        bindRequest();
        OrganizationQueryFacade facade = mock(OrganizationQueryFacade.class);
        when(facade.findEmployee(anyLong(), anyLong()))
                .thenThrow(new IllegalStateException("这不是数据访问异常"));
        OrganizationFacadeAdapter adapter = adapter(facade);

        // 只捕具体的数据访问异常：宽泛捕获 RuntimeException 会把缺陷伪装成「依赖不可用」
        assertThatThrownBy(() -> adapter.requireEmployee(TENANT, 21L))
                .isInstanceOf(IllegalStateException.class);
    }
}