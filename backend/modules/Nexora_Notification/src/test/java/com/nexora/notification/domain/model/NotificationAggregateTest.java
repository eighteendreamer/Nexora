package com.nexora.notification.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 两个核心聚合的单元测试（{@code 09-test-plan.md} §3.1–§3.3）。
 *
 * <p>⚠️ 最要紧的一组是 {@link Notification#recomputeStatus} —— 它是
 * <strong>派生状态的唯一入口</strong>，也是「要不要发 {@code CompletedEvent}」的判据。
 */
class NotificationAggregateTest {

    private static final long TENANT = 9920001L;
    private static final long RECIPIENT = 100L;
    private static final long NOTIFICATION_ID = 501L;
    private static final Instant NOW = Instant.parse("2026-10-09T05:00:00Z");
    private static final TemplateCode CODE = new TemplateCode("task.assigned");

    /**
     * 造一条合法的通知。
     *
     * @return 通知
     */
    private static Notification notification() {
        return new Notification(
                TENANT, RECIPIENT, CODE, "任务已分配", "「登录优化」已分配给你", "u1", NOW);
    }

    /**
     * 造一条已送达的投递行。
     *
     * @param channel 渠道
     * @return 投递行
     */
    private static NotificationDelivery delivered(NotificationChannel channel) {
        NotificationDelivery delivery = pending(channel);
        delivery.claim(NOW);
        delivery.succeed(DeliveryOutcome.of("250", "ok"), NOW);
        return delivery;
    }

    /**
     * 造一条已失败的投递行（用尽重试次数）。
     *
     * @param channel 渠道
     * @return 投递行
     */
    private static NotificationDelivery failed(NotificationChannel channel) {
        NotificationDelivery delivery = pending(channel);
        for (int i = 0; i < NotificationDelivery.DEFAULT_MAX_ATTEMPTS; i++) {
            delivery.claim(NOW);
            delivery.fail(DeliveryOutcome.of("550", "rejected"), NOW);
        }
        return delivery;
    }

    /**
     * 造一条<strong>被偏好拦掉</strong>的投递行（O-50）。
     *
     * @param channel 渠道
     * @return 投递行（{@code SUPPRESSED}）
     */
    private static NotificationDelivery suppressed(NotificationChannel channel) {
        return NotificationDelivery.suppressed(
                TENANT, NOTIFICATION_ID, channel,
                NotificationDelivery.SUPPRESS_REASON_PREFERENCE_OFF, NOW);
    }

    /**
     * 造一条待投递的行。
     *
     * @param channel 渠道
     * @return 投递行
     */
    private static NotificationDelivery pending(NotificationChannel channel) {
        String providerCode = channel.requiresProvider() ? "smtp-1" : null;
        return new NotificationDelivery(
                TENANT, NOTIFICATION_ID, channel, providerCode,
                NotificationDelivery.DEFAULT_MAX_ATTEMPTS, NOW);
    }

    @Nested
    @DisplayName("Notification 的构造与不变式")
    class CreationTest {

        @Test
        @DisplayName("新建：PENDING、suppressedCount=0、未读")
        void 新建() {
            Notification n = notification();

            assertThat(n.status()).isEqualTo(NotificationStatus.PENDING);
            assertThat(n.suppressedCount()).isZero();
            assertThat(n.readAt()).isNull();
            assertThat(n.read()).isFalse();
            assertThat(n.version()).isZero();
        }

        @ParameterizedTest
        @DisplayName("⚠️ 正文残留 ${ 被拒（02 §2.4 第 4 条：用户不该收到「尊敬的 ${name}」）")
        @ValueSource(strings = {"你好 ${name}", "${a}${b}", "尾部 ${"})
        void 正文残留占位符被拒(String body) {
            assertThatThrownBy(
                            () -> new Notification(TENANT, RECIPIENT, CODE, "标题", body, "u1", NOW))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("占位符");
        }

        @Test
        @DisplayName("⚠️ 正文超 4000 被拒（与库层 ck_notification_body_length 同源）")
        void 正文超长被拒() {
            String tooLong = "x".repeat(Notification.BODY_MAX_LENGTH + 1);
            assertThatThrownBy(
                            () -> new Notification(TENANT, RECIPIENT, CODE, "标题", tooLong, "u1", NOW))
                    .isInstanceOf(NexoraException.class);
        }

        @ParameterizedTest
        @DisplayName("⚠️ 标题/正文为空或空白被拒")
        @ValueSource(strings = {"", "   "})
        void 内容为空被拒(String blank) {
            assertThatThrownBy(
                            () -> new Notification(TENANT, RECIPIENT, CODE, blank, "正文", "u1", NOW))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(
                            () -> new Notification(TENANT, RECIPIENT, CODE, "标题", blank, "u1", NOW))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 标题超 256 被拒（与库层 varchar(256) 同源）")
        void 标题超长被拒() {
            String tooLong = "x".repeat(Notification.TITLE_MAX_LENGTH + 1);
            assertThatThrownBy(
                            () -> new Notification(TENANT, RECIPIENT, CODE, tooLong, "正文", "u1", NOW))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 租户或收件人非正被拒")
        void 租户与收件人被校验() {
            assertThatThrownBy(() -> new Notification(0L, RECIPIENT, CODE, "t", "b", "u1", NOW))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new Notification(TENANT, 0L, CODE, "t", "b", "u1", NOW))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 没有 setStatus（派生状态的唯一入口是 recomputeStatus）")
        void 没有setStatus() {
            List<String> names =
                    Arrays.stream(Notification.class.getDeclaredMethods()).map(Method::getName).toList();
            assertThat(names).doesNotContain("setStatus", "setSuppressedCount");
        }

        @Test
        @DisplayName("restore 往返：字段原样还原")
        void restore往返() {
            Notification n =
                    Notification.restore(
                            501L, TENANT, RECIPIENT, CODE, "标题", "正文",
                            NotificationStatus.PARTIAL, 2, NOW, "u1", NOW, "u2", NOW, 7L);

            assertThat(n.id()).isEqualTo(501L);
            assertThat(n.status()).isEqualTo(NotificationStatus.PARTIAL);
            assertThat(n.suppressedCount()).isEqualTo(2);
            assertThat(n.read()).isTrue();
            assertThat(n.version()).isEqualTo(7L);
        }
    }

    @Nested
    @DisplayName("Notification.recomputeStatus（⭐ 派生状态的唯一入口）")
    class RecomputeTest {

        @Test
        @DisplayName("无投递行 + 无被拦 → 保持 PENDING（任务还没跑），返回 false")
        void 任务未跑() {
            Notification n = notification();

            assertThat(n.recomputeStatus(List.of(), 0)).isFalse();
            assertThat(n.status()).isEqualTo(NotificationStatus.PENDING);
        }

        @Test
        @DisplayName("⚠️ 无投递行 + 有被拦 → DELIVERED，返回 true（02 §3.4 的「无人接收」）")
        void 全部被拦() {
            Notification n = notification();

            assertThat(n.recomputeStatus(List.of(), 3)).isTrue();
            assertThat(n.status()).isEqualTo(NotificationStatus.DELIVERED);
            assertThat(n.suppressedCount()).isEqualTo(3);
            assertThat(n.fullySuppressed()).isTrue();
        }

        @Test
        @DisplayName("⚠️ 全渠道被拦且**落了 SUPPRESSED 行** → 仍是 DELIVERED（不是 FAILED）")
        void 全被拦有行仍送达() {
            Notification n = notification();

            // ⚠️ 这是 O-50 的核心判据：被拦的渠道**有行**，但那些行既不是 DELIVERED
            //    也不是 FAILED。若把它们算进分母，`delivered == 0` 会让通知变成 FAILED
            //    —— 用户什么也没做错，却看到「投递失败」。
            boolean terminal =
                    n.recomputeStatus(
                            List.of(
                                    suppressed(NotificationChannel.EMAIL),
                                    suppressed(NotificationChannel.WEBHOOK)),
                            2);

            assertThat(terminal).isTrue();
            assertThat(n.status()).isEqualTo(NotificationStatus.DELIVERED);
            assertThat(n.suppressedCount()).isEqualTo(2);
        }

        @Test
        @DisplayName("⚠️ 部分被拦：送达的那条算数，被拦的不算「部分失败」")
        void 部分被拦仍是送达() {
            Notification n = notification();

            n.recomputeStatus(
                    List.of(
                            delivered(NotificationChannel.IN_APP),
                            suppressed(NotificationChannel.EMAIL)),
                    1);

            assertThat(n.status())
                    .as("用户自己关掉了邮件 —— 剩下的渠道全部送达，就是 DELIVERED")
                    .isEqualTo(NotificationStatus.DELIVERED);
        }

        @Test
        @DisplayName("⚠️ 部分被拦 + 有渠道失败 → FAILED（被拦不影响「失败」这个结论）")
        void 部分被拦且有失败() {
            Notification n = notification();

            n.recomputeStatus(
                    List.of(
                            failed(NotificationChannel.EMAIL),
                            suppressed(NotificationChannel.WEBHOOK)),
                    1);

            assertThat(n.status()).isEqualTo(NotificationStatus.FAILED);
        }

        @Test
        @DisplayName("⚠️ 只有 SUPPRESSED 行 + 其余还没开投 → 保持 PENDING")
        void 有被拦但还没开投() {
            Notification n = notification();

            assertThat(
                            n.recomputeStatus(
                                    List.of(
                                            pending(NotificationChannel.EMAIL),
                                            suppressed(NotificationChannel.WEBHOOK)),
                                    1))
                    .as("SUPPRESSED 不算「已开始投递」—— 否则界面会显示「投递中」而一次尝试都没发生")
                    .isFalse();
            assertThat(n.status()).isEqualTo(NotificationStatus.PENDING);
        }

        @Test
        @DisplayName("⚠️ 投递行都还是 PENDING → **保持 PENDING**（「有投递开始」还没发生）")
        void 尚未开始投递() {
            Notification n = notification();

            assertThat(n.recomputeStatus(List.of(pending(NotificationChannel.EMAIL)), 0)).isFalse();
            assertThat(n.status())
                    .as("§3.1 的 DELIVERING 判据是「**有投递开始**」—— 刚建好投递行不算")
                    .isEqualTo(NotificationStatus.PENDING);
        }

        @Test
        @DisplayName("⚠️ 有投递行进入 SENDING → DELIVERING（这才叫「有投递开始」）")
        void 投递进行中() {
            Notification n = notification();
            NotificationDelivery sending = pending(NotificationChannel.EMAIL);
            sending.claim(NOW);

            assertThat(n.recomputeStatus(List.of(sending), 0)).isFalse();
            assertThat(n.status()).isEqualTo(NotificationStatus.DELIVERING);
        }

        @Test
        @DisplayName("⚠️⚠️ 重试期间（失败回退到 PENDING 但 attemptCount=1）→ 仍是 DELIVERING，**不回退**")
        void 重试期间不回退() {
            Notification n = notification();
            // 先进入 DELIVERING
            NotificationDelivery sending = pending(NotificationChannel.EMAIL);
            sending.claim(NOW);
            n.recomputeStatus(List.of(sending), 0);
            assertThat(n.status()).isEqualTo(NotificationStatus.DELIVERING);

            // ⚠️ 投递失败 → 回到 PENDING（attemptCount = 1）
            NotificationDelivery retrying = pending(NotificationChannel.EMAIL);
            retrying.claim(NOW);
            retrying.fail(DeliveryOutcome.of("500", "boom"), NOW);

            boolean terminal = n.recomputeStatus(List.of(retrying), 0);

            // ⚠️ 只看状态会得到「所有行都是 PENDING」→ 目标 PENDING →
            //    `DELIVERING → PENDING` 是**非法转换** → 每一次重试都抛异常。
            //    ⭐ 判据：attemptCount > 0 才是「曾经离开过 PENDING」的持久证据。
            assertThat(terminal).isFalse();
            assertThat(n.status()).isEqualTo(NotificationStatus.DELIVERING);
        }

        @Test
        @DisplayName("⚠️⚠️ 尚未开始投递时重算，**不会推动状态** —— 这正是发送时能安全重算 suppressedCount 的原因")
        void 未开始时不推动状态() {
            Notification n = notification();

            boolean terminal =
                    n.recomputeStatus(List.of(pending(NotificationChannel.EMAIL)), 2);

            assertThat(terminal).isFalse();
            assertThat(n.status()).isEqualTo(NotificationStatus.PENDING);
            assertThat(n.suppressedCount())
                    .as("⚠️ 状态没动，但 suppressedCount 被写进去了 —— 部分被拦的场景靠它")
                    .isEqualTo(2);
        }

        @Test
        @DisplayName("全部成功 → DELIVERED，返回 true")
        void 全部成功() {
            Notification n = notification();
            n.recomputeStatus(List.of(pending(NotificationChannel.EMAIL)), 0);

            boolean terminal =
                    n.recomputeStatus(
                            List.of(
                                    delivered(NotificationChannel.EMAIL),
                                    delivered(NotificationChannel.IN_APP)),
                            0);

            assertThat(terminal).isTrue();
            assertThat(n.status()).isEqualTo(NotificationStatus.DELIVERED);
        }

        @Test
        @DisplayName("部分成功部分失败 → PARTIAL，返回 true")
        void 部分成功() {
            Notification n = notification();
            n.recomputeStatus(List.of(pending(NotificationChannel.EMAIL)), 0);

            boolean terminal =
                    n.recomputeStatus(
                            List.of(
                                    delivered(NotificationChannel.EMAIL),
                                    failed(NotificationChannel.WEBHOOK)),
                            0);

            assertThat(terminal).isTrue();
            assertThat(n.status()).isEqualTo(NotificationStatus.PARTIAL);
        }

        @Test
        @DisplayName("全部失败 → FAILED，返回 true")
        void 全部失败() {
            Notification n = notification();
            n.recomputeStatus(List.of(pending(NotificationChannel.EMAIL)), 0);

            boolean terminal =
                    n.recomputeStatus(List.of(failed(NotificationChannel.EMAIL)), 0);

            assertThat(terminal).isTrue();
            assertThat(n.status()).isEqualTo(NotificationStatus.FAILED);
        }

        @Test
        @DisplayName("⚠️⚠️ 投递行已全到终态、而状态还是 PENDING → 内部先补记 DELIVERING（不撞「跳步」非法边）")
        void 未记账时先补记投递中() {
            Notification n = notification();
            assertThat(n.status()).as("前提：还没重算过").isEqualTo(NotificationStatus.PENDING);

            // ⚠️ 直接给「全失败」—— 若不做两步，PENDING → FAILED 会撞上状态机（02 §3.3 的跳步）
            boolean terminal = n.recomputeStatus(List.of(failed(NotificationChannel.EMAIL)), 0);

            assertThat(terminal).isTrue();
            assertThat(n.status()).isEqualTo(NotificationStatus.FAILED);
        }

        @Test
        @DisplayName("⚠️ 已到终态后再重算 → 返回 false（06 §6.2：不重复发 CompletedEvent）")
        void 终态后不重复报完成() {
            Notification n = notification();
            n.recomputeStatus(List.of(), 1);
            assertThat(n.status()).isEqualTo(NotificationStatus.DELIVERED);

            // 再重算（模拟「又扫了一次」）
            assertThat(n.recomputeStatus(List.of(), 1)).isFalse();
            assertThat(n.recomputeStatus(List.of(delivered(NotificationChannel.EMAIL)), 1)).isFalse();
        }

        @Test
        @DisplayName("⚠️ 被拦数为负被拒（与库层 ck_notification_suppressed_non_negative 同源）")
        void 被拦数非负() {
            assertThatThrownBy(() -> notification().recomputeStatus(List.of(), -1))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 投递行清单为 null 被拒")
        void 清单为空被拒() {
            assertThatThrownBy(() -> notification().recomputeStatus(null, 0))
                    .isInstanceOf(NullPointerException.class);
        }
    }

    @Nested
    @DisplayName("Notification.markRead（幂等）")
    class MarkReadTest {

        @Test
        @DisplayName("首次标记返回 true，重复标记返回 false（网络重试到达两次不该报错）")
        void 幂等() {
            Notification n = notification();

            assertThat(n.markRead("u2", NOW)).isTrue();
            assertThat(n.readAt()).isEqualTo(NOW);
            assertThat(n.read()).isTrue();

            assertThat(n.markRead("u2", NOW.plusSeconds(60))).isFalse();
            assertThat(n.readAt()).as("重复标记不覆盖首次时刻").isEqualTo(NOW);
        }
    }

    @Nested
    @DisplayName("NotificationDelivery（⭐ 幂等的核心）")
    class DeliveryTest {

        @Test
        @DisplayName("新建：PENDING、attemptCount=0、未送达")
        void 新建() {
            NotificationDelivery d = pending(NotificationChannel.EMAIL);

            assertThat(d.status()).isEqualTo(DeliveryStatus.PENDING);
            assertThat(d.attemptCount()).isZero();
            assertThat(d.deliveredAt()).isNull();
            assertThat(d.claimable()).isTrue();
            assertThat(d.outcome().isEmpty()).isTrue();
        }

        @Test
        @DisplayName("claim：PENDING → SENDING，且 attemptCount +1")
        void claim() {
            NotificationDelivery d = pending(NotificationChannel.EMAIL);

            d.claim(NOW);

            assertThat(d.status()).isEqualTo(DeliveryStatus.SENDING);
            assertThat(d.attemptCount()).isEqualTo(1);
            assertThat(d.sending()).isTrue();
            assertThat(d.claimable()).isFalse();
        }

        @Test
        @DisplayName("⚠️ claim 两次被拒（SENDING → SENDING = 并发重复领取）")
        void 重复领取被拒() {
            NotificationDelivery d = pending(NotificationChannel.EMAIL);
            d.claim(NOW);

            assertThatThrownBy(() -> d.claim(NOW)).isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("succeed：SENDING → DELIVERED，写入 deliveredAt 与结果")
        void succeed() {
            NotificationDelivery d = pending(NotificationChannel.EMAIL);
            d.claim(NOW);

            d.succeed(DeliveryOutcome.of("250", "ok"), NOW);

            assertThat(d.status()).isEqualTo(DeliveryStatus.DELIVERED);
            assertThat(d.deliveredAt()).isEqualTo(NOW);
            assertThat(d.outcome().code()).isEqualTo("250");
        }

        @Test
        @DisplayName("⚠️ fail：未达上限 → PENDING（返回 false），达上限 → FAILED（返回 true）")
        void fail的去向() {
            NotificationDelivery d = pending(NotificationChannel.EMAIL);

            d.claim(NOW);
            assertThat(d.fail(DeliveryOutcome.of("421", "temp"), NOW)).as("第 1 次失败仍可重试").isFalse();
            assertThat(d.status()).isEqualTo(DeliveryStatus.PENDING);
            assertThat(d.deliveredAt()).isNull();

            d.claim(NOW);
            assertThat(d.fail(DeliveryOutcome.of("421", "temp"), NOW)).isFalse();
            assertThat(d.attemptCount()).isEqualTo(2);

            d.claim(NOW);
            assertThat(d.fail(DeliveryOutcome.of("550", "permanent"), NOW)).as("第 3 次失败已用尽").isTrue();
            assertThat(d.status()).isEqualTo(DeliveryStatus.FAILED);
            assertThat(d.attemptCount()).isEqualTo(NotificationDelivery.DEFAULT_MAX_ATTEMPTS);
        }

        @Test
        @DisplayName("⚠️ 已达上限后 claim 被拒（否则「重试上限」形同虚设）")
        void 达上限后不可领取() {
            NotificationDelivery d = failed(NotificationChannel.EMAIL);

            assertThat(d.status()).isEqualTo(DeliveryStatus.FAILED);
            assertThat(d.claimable()).isFalse();
            assertThatThrownBy(() -> d.claim(NOW)).isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ recycle：SENDING → PENDING（D103 的恢复路径）")
        void 超时回收() {
            NotificationDelivery d = pending(NotificationChannel.EMAIL);
            d.claim(NOW);
            assertThat(d.sending()).isTrue();

            d.recycle(NOW.plusSeconds(600));

            assertThat(d.status()).isEqualTo(DeliveryStatus.PENDING);
            assertThat(d.claimable()).as("回收后可再次领取（attemptCount 不退回）").isTrue();
            assertThat(d.attemptCount()).isEqualTo(1);
        }

        @Test
        @DisplayName("⚠️ 非 SENDING 时不可 succeed / fail / recycle")
        void 状态前置() {
            NotificationDelivery d = pending(NotificationChannel.EMAIL);

            assertThatThrownBy(() -> d.succeed(null, NOW)).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> d.fail(null, NOW)).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> d.recycle(NOW)).isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ IN_APP 不该有 providerCode（它不经过 Provider）")
        void 站内信无provider() {
            assertThatThrownBy(
                            () ->
                                    new NotificationDelivery(
                                            TENANT, NOTIFICATION_ID, NotificationChannel.IN_APP,
                                            "smtp-1", 3, NOW))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 外部渠道的 providerCode 不可为空白（没有时传 null）")
        void provider不可为空白() {
            assertThatThrownBy(
                            () ->
                                    new NotificationDelivery(
                                            TENANT, NOTIFICATION_ID, NotificationChannel.EMAIL,
                                            "   ", 3, NOW))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("restore 往返：字段原样还原")
        void restore往返() {
            NotificationDelivery d =
                    NotificationDelivery.restore(
                            900L, TENANT, NOTIFICATION_ID, NotificationChannel.EMAIL, "smtp-1",
                            DeliveryStatus.FAILED, 3, 3, DeliveryOutcome.of("550", "no"),
                            null, null, NOW, NOW);

            assertThat(d.id()).isEqualTo(900L);
            assertThat(d.status()).isEqualTo(DeliveryStatus.FAILED);
            assertThat(d.attemptCount()).isEqualTo(3);
            assertThat(d.outcome().code()).isEqualTo("550");
        }
    }
}
