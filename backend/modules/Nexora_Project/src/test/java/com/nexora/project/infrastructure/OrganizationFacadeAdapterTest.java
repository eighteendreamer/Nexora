package com.nexora.project.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.core.common.response.Degradation;
import com.nexora.organization.api.OrganizationQueryFacade;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/**
 * 组织门面适配器的降级记录测试。
 *
 * <p>它覆盖「读降级」策略的另一半：{@code find*Quietly} 让「拿不到就不显示」，
 * {@link OrganizationFacadeAdapter#degradations()} 让调用方能把
 * <strong>「模块挂了」与「本来就没有这个名字」</strong>区分开。
 * 缺了后者，前端只能看到一堆 {@code null}，并把它读成「企业没填名字」。
 */
class OrganizationFacadeAdapterTest {

    @SuppressWarnings("unchecked")
    private static ObjectProvider<OrganizationQueryFacade> providerOf(
            OrganizationQueryFacade facade) {
        ObjectProvider<OrganizationQueryFacade> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(facade);
        return provider;
    }

    @Test
    @DisplayName("组织模块可用时不产生降级记录")
    void 可用时不产生降级记录() {
        OrganizationFacadeAdapter adapter =
                new OrganizationFacadeAdapter(providerOf(mock(OrganizationQueryFacade.class)));

        assertThat(adapter.available()).isTrue();
        assertThat(adapter.degradations()).isEmpty();
    }

    @Test
    @DisplayName("组织模块不可用时产生一条机器可读的降级记录")
    void 不可用时产生降级记录() {
        OrganizationFacadeAdapter adapter = new OrganizationFacadeAdapter(providerOf(null));

        List<Degradation> degradations = adapter.degradations();

        assertThat(adapter.available()).isFalse();
        assertThat(degradations).hasSize(1);
        // dependency / impact 是前端按模块聚合提示与「提示还是隐藏」的判定依据，
        // 取值必须是稳定常量，不能是随润色变化的自由文案
        assertThat(degradations.get(0).dependency()).isEqualTo("organization");
        assertThat(degradations.get(0).impact()).isEqualTo("ORGANIZATION_NAME_UNAVAILABLE");
        assertThat(degradations.get(0).hint()).isNotBlank();
    }
}
