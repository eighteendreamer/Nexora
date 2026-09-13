package com.nexora.organization.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.event.OrganizationCreatedEvent;
import com.nexora.organization.domain.event.OrganizationDisabledEvent;
import com.nexora.organization.domain.event.OrganizationEnabledEvent;
import com.nexora.organization.domain.event.OrganizationUpdatedEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 企业聚合测试。
 *
 * <p>对应设计文档 {@code 09-test-plan.md} §2.1。状态机只有两个状态，
 * 这里穷举「ACTIVE × 停用/启用」与「DISABLED × 停用/启用」四种组合，
 * 而非只测顺手路径。
 */
class OrganizationTest {

    private static final long TENANT_ID = 1L;
    private static final String OPERATOR = "tester";

    private static Organization 新建企业() {
        return Organization.create(
                TENANT_ID,
                OrganizationCode.of("acme"),
                OrganizationName.of("ACME 集团"),
                OrganizationName.of("集团"),
                "互联网",
                "500-1000",
                OPERATOR);
    }

    /** 已落库（有主键）的企业，后续操作需要主键才能产生事件。 */
    private static Organization 已落库企业() {
        Organization organization = 新建企业();
        organization.assignId(10L);
        organization.pullDomainEvents();
        return organization;
    }

    @Nested
    @DisplayName("创建")
    class 创建 {

        @Test
        void 创建后状态应为ACTIVE且版本为0() {
            Organization organization = 新建企业();
            assertThat(organization.getStatus()).isEqualTo(OrganizationStatus.ACTIVE);
            assertThat(organization.getVersion()).isZero();
            assertThat(organization.isActive()).isTrue();
        }

        @Test
        void 创建后应收集到创建事件且主键以0占位() {
            Organization organization = 新建企业();
            assertThat(organization.peekDomainEvents()).hasSize(1);
            assertThat(organization.peekDomainEvents().get(0))
                    .isInstanceOf(OrganizationCreatedEvent.class)
                    .extracting(event -> ((OrganizationCreatedEvent) event).organizationId())
                    .isEqualTo(0L);
        }

        @Test
        void 回填主键后创建事件应带上真实标识() {
            Organization organization = 新建企业();
            organization.assignId(10L);

            assertThat(organization.pullDomainEvents())
                    .first()
                    .isInstanceOf(OrganizationCreatedEvent.class)
                    .extracting(event -> ((OrganizationCreatedEvent) event).organizationId())
                    .isEqualTo(10L);
        }

        @Test
        void 简称可缺省() {
            Organization organization = Organization.create(
                    TENANT_ID,
                    OrganizationCode.of("acme"),
                    OrganizationName.of("ACME"),
                    null,
                    null,
                    null,
                    OPERATOR);
            assertThat(organization.getShortName()).isNull();
        }
    }

    @Nested
    @DisplayName("状态机")
    class 状态机 {

        @Test
        void ACTIVE可停用并产生事件() {
            Organization organization = 已落库企业();
            organization.disable("业务调整", OPERATOR);

            assertThat(organization.getStatus()).isEqualTo(OrganizationStatus.DISABLED);
            assertThat(organization.isActive()).isFalse();
            assertThat(organization.peekDomainEvents())
                    .hasSize(1)
                    .first()
                    .isInstanceOf(OrganizationDisabledEvent.class);
        }

        @Test
        void DISABLED可启用并产生事件() {
            Organization organization = 已落库企业();
            organization.disable("维护", OPERATOR);
            organization.pullDomainEvents();

            organization.enable("维护完成", OPERATOR);

            assertThat(organization.getStatus()).isEqualTo(OrganizationStatus.ACTIVE);
            assertThat(organization.peekDomainEvents())
                    .hasSize(1)
                    .first()
                    .isInstanceOf(OrganizationEnabledEvent.class);
        }

        @Test
        void ACTIVE重复启用应被拒绝() {
            Organization organization = 已落库企业();

            assertThatThrownBy(() -> organization.enable("重复启用", OPERATOR))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(OrganizationErrorCode.ILLEGAL_STATUS_TRANSITION);
        }

        @Test
        void DISABLED重复停用应被拒绝() {
            Organization organization = 已落库企业();
            organization.disable("首次", OPERATOR);

            assertThatThrownBy(() -> organization.disable("重复", OPERATOR))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(OrganizationErrorCode.ILLEGAL_STATUS_TRANSITION);
        }

        @Test
        void 未持久化时停用应失败() {
            Organization organization = 新建企业();

            assertThatThrownBy(() -> organization.disable("测试", OPERATOR))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("尚未持久化");
        }
    }

    @Nested
    @DisplayName("可用性断言")
    class 可用性断言 {

        @Test
        void 启用状态下断言通过() {
            已落库企业().assertActive("新增部门");
        }

        @Test
        void 停用后新增下级应被拒绝且错误信息包含动作() {
            Organization organization = 已落库企业();
            organization.disable("业务调整", OPERATOR);

            assertThatThrownBy(() -> organization.assertActive("新增部门"))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("新增部门")
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(OrganizationErrorCode.ORGANIZATION_DISABLED);
        }
    }

    @Nested
    @DisplayName("修改")
    class 修改 {

        @Test
        void 改名应产生事件且编码不变() {
            Organization organization = 已落库企业();
            organization.rename(OrganizationName.of("ACME 新名"), OrganizationName.of("新简称"), OPERATOR);

            assertThat(organization.getName().value()).isEqualTo("ACME 新名");
            assertThat(organization.getShortName().value()).isEqualTo("新简称");
            assertThat(organization.getCode().value()).isEqualTo("acme");
            assertThat(organization.peekDomainEvents())
                    .hasSize(1)
                    .first()
                    .isInstanceOf(OrganizationUpdatedEvent.class);
        }

        @Test
        void 名称与简称均未变化时不产生事件() {
            Organization organization = 已落库企业();
            organization.rename(OrganizationName.of("ACME 集团"), OrganizationName.of("集团"), OPERATOR);

            assertThat(organization.peekDomainEvents()).isEmpty();
        }

        @Test
        void 修改画像应产生事件() {
            Organization organization = 已落库企业();
            organization.updateProfile("https://cdn/acme.png", "软件", "1000+", OPERATOR);

            assertThat(organization.getLogoUrl()).isEqualTo("https://cdn/acme.png");
            assertThat(organization.getIndustry()).isEqualTo("软件");
            assertThat(organization.peekDomainEvents()).hasSize(1);
        }

        @Test
        void 画像未变化时不产生事件() {
            Organization organization = 已落库企业();
            organization.updateProfile(null, "互联网", "500-1000", OPERATOR);

            assertThat(organization.peekDomainEvents()).isEmpty();
        }
    }

    @Test
    @DisplayName("取出事件后聚合内事件应被清空")
    void 取出事件后清空() {
        Organization organization = 新建企业();
        organization.pullDomainEvents();

        assertThat(organization.peekDomainEvents()).isEmpty();
        assertThat(organization.pullDomainEvents()).isEmpty();
    }
}
