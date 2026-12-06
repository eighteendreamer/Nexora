package com.nexora.billing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.billing.domain.model.Invoice;
import com.nexora.billing.domain.model.InvoiceLine;
import com.nexora.billing.domain.model.InvoiceStatus;
import com.nexora.billing.domain.repository.CatalogStore;
import com.nexora.billing.domain.repository.CouponStore;
import com.nexora.billing.domain.repository.InvoiceStore;
import com.nexora.billing.domain.repository.PaymentStore;
import com.nexora.billing.domain.repository.RefundStore;
import com.nexora.billing.domain.repository.SubscriptionStore;
import com.nexora.billing.domain.repository.UsageRecordStore;
import com.nexora.billing.infrastructure.BillingSettings;
import com.nexora.core.common.response.PageResult;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 账单分页查询支持按状态过滤的回归测试。 */
class BillingQueryServiceTest {

    private static final long TENANT = 7L;

    private final InvoiceStore invoiceStore = mock(InvoiceStore.class);
    private final BillingSettings settings = mock(BillingSettings.class);

    private final BillingQueryService service = new BillingQueryService(
            mock(SubscriptionStore.class),
            invoiceStore,
            mock(PaymentStore.class),
            mock(RefundStore.class),
            mock(CatalogStore.class),
            mock(CouponStore.class),
            mock(UsageRecordStore.class),
            settings);

    @Test
    @DisplayName("账单查询传入 status 时透传给仓储分页与计数")
    void invoicesForwardsStatusFilterToStore() {
        Instant now = Instant.parse("2026-12-01T00:00:00Z");
        Invoice paid = Invoice.restore(
                10L, TENANT, 1L, now, now.plusSeconds(86400), "CNY",
                9900L, 0L, 9900L, List.of(new InvoiceLine("Pro", 1, 9900L, 9900L)),
                null, InvoiceStatus.PAID, now.plusSeconds(86400), now, null, 1L, now, now);
        when(settings.pageMaxSize(TENANT)).thenReturn(100);
        when(invoiceStore.findPage(TENANT, InvoiceStatus.PAID, 0, 20)).thenReturn(List.of(paid));
        when(invoiceStore.count(TENANT, InvoiceStatus.PAID)).thenReturn(1L);

        PageResult<BillingViews.InvoiceView> result =
                service.invoices(TENANT, InvoiceStatus.PAID, 1, 20);

        assertThat(result.total()).isEqualTo(1L);
        assertThat(result.records()).hasSize(1);
        assertThat(result.records().getFirst().status()).isEqualTo("PAID");
        verify(invoiceStore).findPage(TENANT, InvoiceStatus.PAID, 0, 20);
        verify(invoiceStore).count(TENANT, InvoiceStatus.PAID);
    }
}
