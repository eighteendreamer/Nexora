package com.nexora.notification.infrastructure;

import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.tenant.api.TenantQueryFacade;
import com.nexora.tenant.domain.event.TenantCreatedEvent;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/**
 * {@link NotificationTenantCreatedListener} 的单元测试（O-59）。
 *
 * <h2>⚠️ 本类只测<u>接线</u>，不测补齐逻辑</h2>
 * <p>「补哪些模板、收件人怎么填」由 {@link NotificationBootstrapInitializerTest} 钉住。
 * 这里要回答的只有两件事：
 * <ol>
 *   <li>事件来了<strong>真的会补</strong>（而不是订阅了却调错方法、或漏传所有者）；</li>
 *   <li>M01 不可用时<strong>跳过而不抛</strong> —— 在订阅方抛异常会
 *       <strong>回滚发布方（M01）的事务</strong>，那等于「新建租户失败」，
 *       代价远大于「这个租户暂时没有告警配置」。</li>
 * </ol>
 */
@DisplayName("M20 NotificationTenantCreatedListener（O-59 新租户增量补齐）")
class NotificationTenantCreatedListenerTest {

    private static final long TENANT = 7L;
    private static final long OWNER = 101L;

    private final NotificationBootstrapInitializer initializer =
            mock(NotificationBootstrapInitializer.class);
    private final TenantQueryFacade tenantFacade = mock(TenantQueryFacade.class);

    @SuppressWarnings("unchecked")
    private final ObjectProvider<TenantQueryFacade> tenantFacadeProvider =
            mock(ObjectProvider.class);

    private final NotificationTenantCreatedListener listener =
            new NotificationTenantCreatedListener(initializer, tenantFacadeProvider);

    @Test
    @DisplayName("① 新建租户 → 按该租户的生效所有者补齐")
    void 新租户补齐() {
        when(tenantFacadeProvider.getIfAvailable()).thenReturn(tenantFacade);
        when(tenantFacade.listActiveOwnerUserIds(TENANT)).thenReturn(List.of(OWNER));

        listener.onTenantCreated(TenantCreatedEvent.of(TENANT, "acme", "Acme", "101"));

        verify(initializer).ensureForTenant(TENANT, List.of(OWNER));
    }

    @Test
    @DisplayName("② M01 不可用时跳过，不抛（订阅方抛异常会回滚 M01 的事务）")
    void M01不可用时跳过() {
        when(tenantFacadeProvider.getIfAvailable()).thenReturn(null);

        listener.onTenantCreated(TenantCreatedEvent.of(TENANT, "acme", "Acme", "101"));

        verify(initializer, never()).ensureForTenant(anyLong(), anyList());
    }
}
