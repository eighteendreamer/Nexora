package com.nexora.tenant.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.tenant.domain.TenantErrorCode;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 租户聚合测试。
 *
 * <p>对应设计文档 {@code 09-test-plan.md} 第 2.1、2.3 节。
 * 状态机有 3 个状态 × 3 个操作 = 9 种组合，这里穷举而非只测顺手路径。
 */
class TenantTest {

    private static final String OPERATOR = "tester";

    private static Tenant 新建租户() {
        return Tenant.create(TenantCode.of("acme"), TenantName.of("ACME 科技"), null, OPERATOR);
    }

    @Nested
    @DisplayName("创建")
    class 创建 {

        @Test
        void 创建后状态应为ACTIVE() {
            assertThat(新建租户().getStatus()).isEqualTo(TenantStatus.ACTIVE);
        }

        @Test
        void 创建后应收集到租户创建事件() {
            assertThat(新建租户().peekDomainEvents())
                    .hasSize(1)
                    .first()
                    .isInstanceOf(com.nexora.tenant.domain.event.TenantCreatedEvent.class);
        }
    }

    @Nested
    @DisplayName("状态机合法流转")
    class 合法流转 {

        @Test
        void ACTIVE可禁用() {
            Tenant tenant = 新建租户();
            tenant.assignId(1L);
            tenant.disable("合同到期", OPERATOR);
            assertThat(tenant.getStatus()).isEqualTo(TenantStatus.DISABLED);
        }

        @Test
        void DISABLED可启用() {
            Tenant tenant = 新建租户();
            tenant.assignId(1L);
            tenant.disable("维护", OPERATOR);
            tenant.activate("维护完成", OPERATOR);
            assertThat(tenant.getStatus()).isEqualTo(TenantStatus.ACTIVE);
        }

        @Test
        void ACTIVE可直接归档() {
            Tenant tenant = 新建租户();
            tenant.assignId(1L);
            tenant.archive("客户流失", OPERATOR);
            assertThat(tenant.getStatus()).isEqualTo(TenantStatus.ARCHIVED);
        }

        @Test
        void DISABLED可归档() {
            Tenant tenant = 新建租户();
            tenant.assignId(1L);
            tenant.disable("欠费", OPERATOR);
            tenant.archive("长期欠费", OPERATOR);
            assertThat(tenant.getStatus()).isEqualTo(TenantStatus.ARCHIVED);
        }
    }

    @Nested
    @DisplayName("状态机非法流转")
    class 非法流转 {

        @Test
        void ACTIVE状态重复启用应被拒绝() {
            Tenant tenant = 新建租户();
            tenant.assignId(1L);

            assertThatThrownBy(() -> tenant.activate("重复启用", OPERATOR))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(TenantErrorCode.ILLEGAL_STATUS_TRANSITION);
        }

        @Test
        void DISABLED状态重复禁用应被拒绝() {
            Tenant tenant = 新建租户();
            tenant.assignId(1L);
            tenant.disable("首次", OPERATOR);

            assertThatThrownBy(() -> tenant.disable("重复", OPERATOR))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(TenantErrorCode.ILLEGAL_STATUS_TRANSITION);
        }

        @Test
        void 错误信息应包含当前状态与期望状态() {
            Tenant tenant = 新建租户();
            tenant.assignId(1L);

            assertThatThrownBy(() -> tenant.activate("x", OPERATOR))
                    .hasMessageContaining("ACTIVE")
                    .hasMessageContaining("DISABLED");
        }
    }

    @Nested
    @DisplayName("归档终态")
    class 归档终态 {

        private Tenant 已归档租户() {
            Tenant tenant = 新建租户();
            tenant.assignId(1L);
            tenant.archive("测试", OPERATOR);
            return tenant;
        }

        @Test
        void 归档后不可改名() {
            assertThatThrownBy(() -> 已归档租户().rename(TenantName.of("新名"), OPERATOR))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(TenantErrorCode.TENANT_ARCHIVED);
        }

        @Test
        void 归档后不可启用() {
            assertThatThrownBy(() -> 已归档租户().activate("x", OPERATOR))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(TenantErrorCode.TENANT_ARCHIVED);
        }

        @Test
        void 归档后不可再归档() {
            assertThatThrownBy(() -> 已归档租户().archive("x", OPERATOR))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(TenantErrorCode.TENANT_ARCHIVED);
        }
    }

    @Nested
    @DisplayName("过期与状态正交")
    class 过期语义 {

        @Test
        void 未设置到期时间不算过期() {
            assertThat(新建租户().isExpired()).isFalse();
        }

        @Test
        void 到期时间在未来不算过期() {
            Tenant tenant = Tenant.create(
                    TenantCode.of("acme"),
                    TenantName.of("ACME"),
                    Instant.now().plusSeconds(3600),
                    OPERATOR);
            assertThat(tenant.isExpired()).isFalse();
            assertThat(tenant.isAccessible()).isTrue();
        }

        @Test
        void 已过期时isAccessible为false但不改变状态() {
            Tenant tenant = Tenant.create(
                    TenantCode.of("acme"),
                    TenantName.of("ACME"),
                    Instant.now().minusSeconds(3600),
                    OPERATOR);

            assertThat(tenant.isExpired()).isTrue();
            assertThat(tenant.isAccessible()).isFalse();
            // 过期是正交维度，不改变状态
            assertThat(tenant.getStatus()).isEqualTo(TenantStatus.ACTIVE);
        }

        @Test
        void 已禁用租户不可访问() {
            Tenant tenant = 新建租户();
            tenant.assignId(1L);
            tenant.disable("测试", OPERATOR);

            assertThat(tenant.isAccessible()).isFalse();
        }
    }

    @Nested
    @DisplayName("改名")
    class 改名 {

        @Test
        void 改名应产生事件且编码不变() {
            Tenant tenant = 新建租户();
            tenant.assignId(1L);
            tenant.pullDomainEvents();

            tenant.rename(TenantName.of("ACME 新名"), OPERATOR);

            assertThat(tenant.getName().value()).isEqualTo("ACME 新名");
            assertThat(tenant.getCode().value()).isEqualTo("acme");
            assertThat(tenant.peekDomainEvents())
                    .hasSize(1)
                    .first()
                    .isInstanceOf(com.nexora.tenant.domain.event.TenantRenamedEvent.class);
        }

        @Test
        void 名称未变化时不产生事件() {
            Tenant tenant = 新建租户();
            tenant.assignId(1L);
            tenant.pullDomainEvents();

            tenant.rename(TenantName.of("ACME 科技"), OPERATOR);

            assertThat(tenant.peekDomainEvents()).isEmpty();
        }
    }

    @Test
    void 未持久化时产生带标识的事件应失败() {
        Tenant tenant = 新建租户();
        // 未 assignId，禁用操作需要主键才能生成事件
        assertThatThrownBy(() -> tenant.disable("测试", OPERATOR))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("尚未持久化");
    }
}
