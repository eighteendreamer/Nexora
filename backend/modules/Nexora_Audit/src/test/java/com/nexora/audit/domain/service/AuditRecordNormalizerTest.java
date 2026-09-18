package com.nexora.audit.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.audit.domain.model.ActorType;
import com.nexora.audit.domain.model.AuditAction;
import com.nexora.audit.domain.model.AuditCallContext;
import com.nexora.audit.domain.model.AuditNormalization;
import com.nexora.audit.domain.model.AuditResult;
import com.nexora.audit.domain.model.ClientIp;
import com.nexora.core.audit.AuditEvent;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 记录归一单元测试（{@code 09-test-plan.md} §2.4、§2.5）。
 *
 * <p>{@code AuditEventPublisher#publish} 的契约是<strong>不得抛异常影响主流程</strong>，
 * 因此归一必须「归一 + 告警」而不是「抛异常」——本类同时锁住这两件事：
 * 非法输入不抛异常、但归一动作必须被计数（否则上游坏数据会长期存在）。
 */
class AuditRecordNormalizerTest {

    private static final Instant NOW = Instant.parse("2026-09-18T10:00:00Z");

    private static AuditEvent event(String action, String tenantId, String operatorId,
            boolean success, String detail, Instant occurredAt) {
        return new AuditEvent(action, "test", "r-1", tenantId, operatorId, success, false, detail, occurredAt);
    }

    private static AuditRecordNormalizer.Normalized normalize(
            AuditEvent event, AuditCallContext context) {
        return AuditRecordNormalizer.normalize(event, context, NOW);
    }

    @Nested
    @DisplayName("结果映射")
    class 结果映射 {

        @Test
        void 结果_success为true映射为SUCCEEDED() {
            assertThat(normalize(event("iam.user.create", "7", "u-1", true, null, NOW),
                    AuditCallContext.NON_HTTP).log().result())
                    .isEqualTo(AuditResult.SUCCEEDED);
        }

        @Test
        void 结果_success为false映射为FAILED() {
            assertThat(normalize(event("iam.auth.login", "7", null, false, null, NOW),
                    AuditCallContext.NON_HTTP).log().result())
                    .isEqualTo(AuditResult.FAILED);
        }
    }

    @Nested
    @DisplayName("动作与资源")
    class 动作与资源 {

        @Test
        void 动作_两段式合法() {
            assertThat(normalize(event("iam.login", "7", "u-1", true, null, NOW),
                    AuditCallContext.NON_HTTP).log().action())
                    .isEqualTo(AuditAction.of("iam.login"));
        }

        @Test
        void 动作_五段式合法() {
            assertThat(normalize(event("a.b.c.d.e", "7", "u-1", true, null, NOW),
                    AuditCallContext.NON_HTTP).log().action())
                    .isEqualTo(AuditAction.of("a.b.c.d.e"));
        }

        @Test
        void 动作_一段式非法归一且不抛异常() {
            var normalized = normalize(event("login", "7", "u-1", true, null, NOW),
                    AuditCallContext.NON_HTTP);

            assertThat(normalized.log().action()).isEqualTo(AuditAction.INVALID);
            assertThat(normalized.applied()).contains(AuditNormalization.ACTION_INVALID);
        }

        @Test
        void 动作_含大写非法归一() {
            var normalized = normalize(event("IAM.User.Disable", "7", "u-1", true, null, NOW),
                    AuditCallContext.NON_HTTP);

            assertThat(normalized.log().action()).isEqualTo(AuditAction.INVALID);
        }

        @Test
        void 资源类型为空归一为unknown() {
            var normalized = normalize(
                    new AuditEvent("iam.user.create", " ", null, "7", "u-1", true, false, null, NOW),
                    AuditCallContext.NON_HTTP);

            assertThat(normalized.log().resourceType())
                    .isEqualTo(AuditRecordNormalizer.UNKNOWN_RESOURCE_TYPE);
            assertThat(normalized.applied()).contains(AuditNormalization.RESOURCE_TYPE_MISSING);
        }

        @Test
        void 资源标识也应过脱敏() {
            var normalized = normalize(
                    new AuditEvent(
                            "iam.user.create", "iam", "token=abcdefghij", "7", "u-1", true, false, null, NOW),
                    AuditCallContext.NON_HTTP);

            assertThat(normalized.log().resourceId()).doesNotContain("abcdefghij");
            assertThat(normalized.applied()).contains(AuditNormalization.DETAIL_REDACTED);
        }
    }

    @Nested
    @DisplayName("说明与时间")
    class 说明与时间 {

        @Test
        void 详情_超长截断并置truncated() {
            String longDetail = "x".repeat(2500);

            var normalized = normalize(event("iam.user.create", "7", "u-1", true, longDetail, NOW),
                    AuditCallContext.NON_HTTP);

            assertThat(normalized.log().detail().text()).hasSize(2000);
            assertThat(normalized.log().detail().truncated()).isTrue();
            assertThat(normalized.applied()).contains(AuditNormalization.DETAIL_TRUNCATED);
        }

        @Test
        void 详情_含敏感值时应脱敏并置redacted() {
            var normalized = normalize(
                    event("iam.user.create", "7", "u-1", true, "password=Abc123!", NOW),
                    AuditCallContext.NON_HTTP);

            assertThat(normalized.log().detail().text())
                    .isEqualTo("password=" + SensitiveValueRedactor.MASK);
            assertThat(normalized.log().detail().redacted()).isTrue();
        }

        @Test
        void 详情_occurredAt为null时用当前时间() {
            var normalized = normalize(event("iam.user.create", "7", "u-1", true, null, null),
                    AuditCallContext.NON_HTTP);

            assertThat(normalized.log().occurredAt()).isEqualTo(NOW);
            assertThat(normalized.applied()).contains(AuditNormalization.OCCURRED_AT_MISSING);
        }

        @Test
        void 详情_occurredAt远超当前时间时纠正() {
            var normalized = normalize(
                    event("iam.user.create", "7", "u-1", true, null, NOW.plusSeconds(3600)),
                    AuditCallContext.NON_HTTP);

            assertThat(normalized.log().occurredAt()).isEqualTo(NOW);
            assertThat(normalized.applied()).contains(AuditNormalization.OCCURRED_AT_FUTURE);
        }

        @Test
        void 租户_无法解析时归并为平台级() {
            var normalized = normalize(event("iam.user.create", null, "u-1", true, null, NOW),
                    AuditCallContext.NON_HTTP);

            assertThat(normalized.log().tenantId()).isZero();
            assertThat(normalized.applied()).contains(AuditNormalization.TENANT_UNRESOLVED);
        }
    }

    @Nested
    @DisplayName("操作人解析")
    class 操作人解析 {

        @Test
        void 操作人_事件字段优先于运行期上下文() {
            // 异步场景下运行期上下文指向的是「处理线程」的身份，而不是发起动作的人
            AuditCallContext context = new AuditCallContext("u-session", true, null, null, null);

            var normalized = normalize(event("iam.user.create", "7", "u-event", true, null, NOW), context);

            assertThat(normalized.log().operatorId()).isEqualTo("u-event");
            assertThat(normalized.log().actorType()).isEqualTo(ActorType.USER);
        }

        @Test
        void 操作人_无事件字段时用上下文() {
            AuditCallContext context = new AuditCallContext("u-session", true, null, null, null);

            var normalized = normalize(event("iam.user.create", "7", null, true, null, NOW), context);

            assertThat(normalized.log().operatorId()).isEqualTo("u-session");
        }

        @Test
        void 操作人_无请求上下文时归为SYSTEM() {
            var normalized = normalize(event("iam.user.create", "7", null, true, null, NOW),
                    AuditCallContext.NON_HTTP);

            assertThat(normalized.log().actorType()).isEqualTo(ActorType.SYSTEM);
            assertThat(normalized.log().operatorId()).isNull();
        }

        @Test
        void 操作人_全无时归为ANONYMOUS且operatorId为null() {
            AuditCallContext context = new AuditCallContext(null, true, null, null, null);

            var normalized = normalize(event("iam.auth.login", "7", null, false, null, NOW), context);

            assertThat(normalized.log().actorType()).isEqualTo(ActorType.ANONYMOUS);
            assertThat(normalized.log().operatorId()).isNull();
        }

        @Test
        void 操作人_占位anonymous不作为操作人() {
            AuditCallContext context = new AuditCallContext(
                    ActorResolver.ANONYMOUS_PLACEHOLDER, true, null, null, null);

            var normalized = normalize(event("iam.auth.login", "7", null, false, null, NOW), context);

            assertThat(normalized.log().actorType()).isEqualTo(ActorType.ANONYMOUS);
        }
    }

    @Test
    void 上下文_补全客户端信息与链路标识() {
        AuditCallContext context = new AuditCallContext(
                "u-1", true, ClientIp.parse("10.0.0.9").orElseThrow(), "JUnit", "trace-1");

        var normalized = normalize(event("iam.user.create", "7", null, true, null, NOW), context);

        assertThat(normalized.log().clientIp().value()).isEqualTo("10.0.0.9");
        assertThat(normalized.log().userAgent()).isEqualTo("JUnit");
        assertThat(normalized.log().traceId()).isEqualTo("trace-1");
    }
}
