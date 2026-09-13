package com.nexora.organization.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.event.InvitationAcceptedEvent;
import com.nexora.organization.domain.event.InvitationRevokedEvent;
import com.nexora.organization.domain.event.InvitationSentEvent;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 企业邀请聚合测试。
 *
 * <p>对应设计文档 {@code 09-test-plan.md} §2.6。邀请是安全敏感对象：
 * 过期必须<strong>惰性判定并被动作拒绝</strong>，令牌必须高熵且不出现在事件里。
 */
class OrganizationInvitationTest {

    private static final long TENANT_ID = 1L;
    private static final long ORG_ID = 100L;
    private static final String INVITER = "inviter";
    private static final String TOKEN = "tok-abc123";

    private static OrganizationInvitation 新建邀请() {
        OrganizationInvitation invitation = OrganizationInvitation.create(
                TENANT_ID,
                ORG_ID,
                50L,
                Email.of("lisi@acme.com"),
                TOKEN,
                7,
                INVITER);
        invitation.assignId(70L);
        return invitation;
    }

    private static void 断言错误码(Runnable 动作, OrganizationErrorCode 期望) {
        assertThatThrownBy(动作::run)
                .isInstanceOf(NexoraException.class)
                .extracting(ex -> ((NexoraException) ex).getErrorCode())
                .isEqualTo(期望);
    }

    @Nested
    @DisplayName("创建")
    class 创建 {

        @Test
        void 创建后状态为PENDING且过期时间在未来() {
            OrganizationInvitation invitation = 新建邀请();

            assertThat(invitation.getStatus()).isEqualTo(InvitationStatus.PENDING);
            assertThat(invitation.isPending()).isTrue();
            assertThat(invitation.isExpired()).isFalse();
            assertThat(invitation.getAcceptedAt()).isNull();
        }

        @Test
        void 创建事件不应携带令牌() {
            assertThat(新建邀请().peekDomainEvents())
                    .first()
                    .isInstanceOf(InvitationSentEvent.class)
                    .satisfies(event -> assertThat(event.toString()).doesNotContain(TOKEN));
        }

        @Test
        void 有效期必须为正数() {
            assertThatThrownBy(() -> OrganizationInvitation.create(
                            TENANT_ID, ORG_ID, 50L, Email.of("lisi@acme.com"), TOKEN, 0, INVITER))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("有效期");
        }

        @Test
        void 令牌不能为空且长度不超过64() {
            assertThatThrownBy(() -> OrganizationInvitation.create(
                            TENANT_ID, ORG_ID, 50L, Email.of("lisi@acme.com"), "  ", 7, INVITER))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("令牌不能为空");

            assertThatThrownBy(() -> OrganizationInvitation.create(
                            TENANT_ID,
                            ORG_ID,
                            50L,
                            Email.of("lisi@acme.com"),
                            "t".repeat(65),
                            7,
                            INVITER))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("长度");
        }

        @Test
        void 令牌首尾空白应被裁剪() {
            OrganizationInvitation invitation = OrganizationInvitation.create(
                    TENANT_ID, ORG_ID, null, Email.of("lisi@acme.com"), "  tok-1  ", 7, INVITER);

            assertThat(invitation.getToken()).isEqualTo("tok-1");
        }

        @Test
        void 员工标识可缺省() {
            OrganizationInvitation invitation = OrganizationInvitation.create(
                    TENANT_ID, ORG_ID, null, Email.of("lisi@acme.com"), TOKEN, 7, INVITER);

            assertThat(invitation.getEmployeeId()).isNull();
        }
    }

    @Nested
    @DisplayName("接受")
    class 接受 {

        @Test
        void 待接受邀请可被接受并产生事件() {
            OrganizationInvitation invitation = 新建邀请();
            invitation.pullDomainEvents();

            invitation.accept("u-100", INVITER);

            assertThat(invitation.getStatus()).isEqualTo(InvitationStatus.ACCEPTED);
            assertThat(invitation.getAcceptedAt()).isNotNull();
            assertThat(invitation.peekDomainEvents())
                    .first()
                    .isInstanceOf(InvitationAcceptedEvent.class)
                    .extracting(event -> ((InvitationAcceptedEvent) event).userId())
                    .isEqualTo("u-100");
        }

        @Test
        void 重复接受应被拒绝() {
            OrganizationInvitation invitation = 新建邀请();
            invitation.accept("u-100", INVITER);

            断言错误码(
                    () -> invitation.accept("u-200", INVITER),
                    OrganizationErrorCode.INVITATION_ALREADY_ACCEPTED);
        }

        @Test
        void 账号标识为空应被拒绝() {
            OrganizationInvitation invitation = 新建邀请();

            assertThatThrownBy(() -> invitation.accept("  ", INVITER))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void 已过期邀请不可接受() {
            OrganizationInvitation expired = 已过期邀请();

            断言错误码(
                    () -> expired.accept("u-100", INVITER),
                    OrganizationErrorCode.INVITATION_EXPIRED);
        }

        @Test
        void 未持久化时接受应失败() {
            OrganizationInvitation unsaved = OrganizationInvitation.create(
                    TENANT_ID, ORG_ID, 50L, Email.of("lisi@acme.com"), TOKEN, 7, INVITER);

            assertThatThrownBy(() -> unsaved.accept("u-100", INVITER))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("尚未持久化");
        }
    }

    @Nested
    @DisplayName("撤销")
    class 撤销 {

        @Test
        void 待接受邀请可被撤销并产生事件() {
            OrganizationInvitation invitation = 新建邀请();
            invitation.pullDomainEvents();

            invitation.revoke(INVITER);

            assertThat(invitation.getStatus()).isEqualTo(InvitationStatus.REVOKED);
            assertThat(invitation.peekDomainEvents())
                    .first()
                    .isInstanceOf(InvitationRevokedEvent.class);
        }

        @Test
        void 已接受的邀请不可撤销() {
            OrganizationInvitation invitation = 新建邀请();
            invitation.accept("u-100", INVITER);

            断言错误码(
                    () -> invitation.revoke(INVITER),
                    OrganizationErrorCode.INVITATION_ALREADY_ACCEPTED);
        }

        @Test
        void 已撤销的邀请不可重复撤销() {
            OrganizationInvitation invitation = 新建邀请();
            invitation.revoke(INVITER);

            断言错误码(
                    () -> invitation.revoke(INVITER),
                    OrganizationErrorCode.INVITATION_REVOKED);
        }

        @Test
        void 已撤销的邀请不可接受() {
            OrganizationInvitation invitation = 新建邀请();
            invitation.revoke(INVITER);

            断言错误码(
                    () -> invitation.accept("u-100", INVITER),
                    OrganizationErrorCode.INVITATION_REVOKED);
        }

        @Test
        void 已过期邀请不可撤销() {
            断言错误码(
                    () -> 已过期邀请().revoke(INVITER),
                    OrganizationErrorCode.INVITATION_EXPIRED);
        }
    }

    /** 通过 rehydrate 构造一条已过期的邀请（create 不允许负数有效期）。 */
    private static OrganizationInvitation 已过期邀请() {
        Instant now = Instant.now();
        return OrganizationInvitation.rehydrate(
                70L,
                TENANT_ID,
                ORG_ID,
                50L,
                Email.of("lisi@acme.com"),
                TOKEN,
                InvitationStatus.PENDING,
                now.minus(1, ChronoUnit.DAYS),
                null,
                INVITER,
                now.minus(8, ChronoUnit.DAYS),
                INVITER,
                now.minus(8, ChronoUnit.DAYS),
                INVITER);
    }
}
