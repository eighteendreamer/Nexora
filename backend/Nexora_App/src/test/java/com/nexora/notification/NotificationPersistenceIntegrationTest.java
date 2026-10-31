package com.nexora.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.AbstractIntegrationTest;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.notification.domain.model.DeliveryOutcome;
import com.nexora.notification.domain.model.DeliveryStatus;
import com.nexora.notification.domain.model.EventCode;
import com.nexora.notification.domain.model.Notification;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.NotificationDelivery;
import com.nexora.notification.domain.model.NotificationPreference;
import com.nexora.notification.domain.model.NotificationProvider;
import com.nexora.notification.domain.model.NotificationStatus;
import com.nexora.notification.domain.model.NotificationTemplate;
import com.nexora.notification.domain.model.NotificationWorkflow;
import com.nexora.notification.domain.model.PreferenceCategory;
import com.nexora.notification.domain.model.ProviderConfig;
import com.nexora.notification.domain.model.TemplateCode;
import com.nexora.notification.domain.repository.NotificationDeliveryRepository;
import com.nexora.notification.domain.repository.NotificationPreferenceRepository;
import com.nexora.notification.domain.repository.NotificationProviderRepository;
import com.nexora.notification.domain.repository.NotificationRepository;
import com.nexora.notification.domain.repository.NotificationTemplateRepository;
import com.nexora.notification.domain.repository.NotificationWorkflowRepository;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * M20 持久化层的集成测试（{@code 09-test-plan.md} §4.1 / §4.2 / §4.3）。
 *
 * <h2>⚠️ 本类刻意不加类级 {@code @Transactional}</h2>
 * <p>本类要在一个类里测<strong>多条 CHECK 违例</strong>：类级事务下，一次违例会让
 * PostgreSQL 把整个事务标成 <strong>aborted</strong>，后续语句全部失败 ——
 * 表现成「第一个违例用例过了、后面全 ERROR」，极易误读成「被测代码坏了」
 * （{@code MEMORY.md} 2.13）。
 *
 * <h2>⚠️ 库层 CHECK 只能用<u>原生 SQL</u> 测</h2>
 * <p>仓储只能写出<strong>合法</strong>对象（聚合的构造器已经把规则挡在前面）——
 * 「CHECK 真的在拦」必须<strong>绕开领域层</strong>才测得出来。
 * 而那正是这些约束存在的意义：<strong>挡住绕过领域层的写</strong>。
 *
 * <h2>⚠️ 本类同时验证三件「机制级」的事</h2>
 * <ol>
 *   <li><strong>{@code V2000} 真的应用到了真实库</strong>（此前只在临时库验过）；</li>
 *   <li><strong>数组列的往返</strong>（{@code channels varchar(16)[]} —— 全项目唯一的数组列）；</li>
 *   <li><strong>jsonb 列的往返</strong>（{@code config} —— {@code @Column(typeHandler = ...)}
 *       是否真的生效）。</li>
 * </ol>
 * ⚠️ 这三件事<strong>只有集成测试能验证</strong>：单元测试里没有数据库，
 * 而「构建绿」只说明编译得过。
 */
@DisplayName("M20 持久化层（09-test-plan §4.1 形状不变式 + §4.2 跨用户隔离）")
class NotificationPersistenceIntegrationTest extends AbstractIntegrationTest {

    /** 主测试租户。 */
    private static final long TENANT = 9_920_001L;

    /** 第二个租户（跨租户用例用）。 */
    private static final long OTHER_TENANT = 9_920_002L;

    /** 收件人。 */
    private static final long USER = 100L;

    /** 另一个收件人（跨用户用例用）。 */
    private static final long OTHER_USER = 200L;

    private static final Instant AT = Instant.parse("2026-10-09T04:00:00Z");

    private static final TemplateCode CODE = new TemplateCode("task.assigned");

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private NotificationDeliveryRepository deliveryRepository;

    @Autowired
    private NotificationTemplateRepository templateRepository;

    @Autowired
    private NotificationWorkflowRepository workflowRepository;

    @Autowired
    private NotificationProviderRepository providerRepository;

    @Autowired
    private NotificationPreferenceRepository preferenceRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /**
     * 清理本类的数据。
     *
     * <p>⚠️ <strong>有外键，必须「先子后父」</strong>（{@code MEMORY.md} 2.13）：
     * {@code notification_delivery} → {@code notification}。
     * 顺序错会在 {@code @AfterEach} 报外键错 → 表现为「整类 ERROR」，
     * 极易被误读成「被测代码坏了」。
     */
    @AfterEach
    void 清理本类的数据() {
        for (String table :
                List.of(
                        "notification_delivery",
                        "notification",
                        "notification_preference",
                        "notification_provider",
                        "notification_workflow",
                        "notification_template")) {
            jdbcTemplate.update(
                    "DELETE FROM platform." + table + " WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
        }
    }

    /**
     * {@code Instant} → {@code OffsetDateTime}。
     *
     * <p>⚠️ <strong>原生 SQL 的时间参数必须是 {@code OffsetDateTime}</strong> ——
     * 传 {@code java.time.Instant} 会得到「无法推测 SQL 类型」，而 Spring 把它包装成
     * {@code BadSqlGrammarException}（"bad SQL grammar"），
     * <strong>那个名字会让人去查 SQL 语法，而 SQL 完全正确</strong>（{@code MEMORY.md}）。
     *
     * @param instant 时刻，可为 {@code null}
     * @return 可绑定的时间，{@code instant} 为 {@code null} 时返回 {@code null}
     */
    private static OffsetDateTime ts(Instant instant) {
        return instant == null ? null : OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    /**
     * 造一条通知。
     *
     * @param tenantId 租户
     * @param userId   收件人
     * @return 通知
     */
    private static Notification notification(long tenantId, long userId) {
        return new Notification(tenantId, userId, CODE, "任务已分配", "「登录优化」已分配给你", "it", AT);
    }

    /**
     * 造一个模板。
     *
     * @param tenantId 租户
     * @return 模板
     */
    private static NotificationTemplate template(long tenantId) {
        return new NotificationTemplate(tenantId, CODE, "任务已分配", "「${taskName}」已分配给你", "it", AT);
    }

    // ═════════════════════════════════════════════════════════════
    // §4.1 仓储往返（**含数组与 jsonb 两个机制级验证**）
    // ═════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("§4.1 仓储往返")
    class 往返 {

        @Test
        @DisplayName("模板：insert → findById 全部字段一致")
        void 模板往返() {
            NotificationTemplate created = templateRepository.insert(template(TENANT));

            NotificationTemplate loaded =
                    templateRepository.findById(TENANT, created.id()).orElseThrow();

            assertThat(loaded.code()).isEqualTo(CODE);
            assertThat(loaded.body()).contains("${taskName}");
            assertThat(loaded.enabled()).isTrue();
            assertThat(loaded.version()).isZero();
        }

        @Test
        @DisplayName("⚠️⚠️ 工作流：**数组列** {@code varchar(16)[]} 往返（全项目唯一的数组列）")
        void 工作流数组往返() {
            NotificationWorkflow created =
                    workflowRepository.insert(
                            new NotificationWorkflow(
                                    TENANT,
                                    new EventCode("task.assigned"),
                                    CODE,
                                    List.of(
                                            NotificationChannel.IN_APP,
                                            NotificationChannel.EMAIL,
                                            NotificationChannel.WEBHOOK),
                                    "it",
                                    AT));

            NotificationWorkflow loaded =
                    workflowRepository.findByEventCode(TENANT, new EventCode("task.assigned"))
                            .orElseThrow();

            assertThat(loaded.channels())
                    .as("⚠️ 顺序与内容都要一致 —— 这是 StringArrayTypeHandler 的唯一证据")
                    .containsExactly(
                            NotificationChannel.IN_APP,
                            NotificationChannel.EMAIL,
                            NotificationChannel.WEBHOOK);
            assertThat(loaded.id()).isEqualTo(created.id());
        }

        @Test
        @DisplayName("⚠️⚠️ Provider：**jsonb 列** {@code config} 往返（验证 @Column(typeHandler) 真的生效）")
        void providerJsonb往返() {
            ProviderConfig config =
                    new ProviderConfig(
                            Map.of("host", "smtp.example.com", "port", "587"), "notification/smtp/main");

            NotificationProvider created =
                    providerRepository.insert(
                            new NotificationProvider(
                                    TENANT, NotificationChannel.EMAIL, "smtp-1", config, "it", AT));

            NotificationProvider loaded =
                    providerRepository.findById(TENANT, created.id()).orElseThrow();

            assertThat(loaded.config().settings())
                    .as("⚠️ 这是 JsonbStringTypeHandler 的唯一证据")
                    .containsEntry("host", "smtp.example.com")
                    .containsEntry("port", "587");
            assertThat(loaded.config().credentialRef()).isEqualTo("notification/smtp/main");
        }

        @Test
        @DisplayName("⚠️ 空配置的往返：{@code {}} 仍是**对象**（不是 null / 数组）")
        void 空配置往返() {
            NotificationProvider created =
                    providerRepository.insert(
                            new NotificationProvider(
                                    TENANT, NotificationChannel.EMAIL, "smtp-2",
                                    ProviderConfig.empty(), "it", AT));

            NotificationProvider loaded =
                    providerRepository.findById(TENANT, created.id()).orElseThrow();

            assertThat(loaded.config().settings()).isEmpty();
            // ⚠️ 直接查库确认是 jsonb 对象（库层 ck_..._config_object 要求它）
            String type =
                    jdbcTemplate.queryForObject(
                            "SELECT jsonb_typeof(config) FROM platform.notification_provider WHERE id = ?",
                            String.class, created.id());
            assertThat(type).isEqualTo("object");
        }

        @Test
        @DisplayName("通知：insert → findById 全部字段一致（含渲染后的快照与 suppressed_count）")
        void 通知往返() {
            Notification created = notificationRepository.insert(notification(TENANT, USER));

            Notification loaded = notificationRepository.findById(TENANT, created.id()).orElseThrow();

            assertThat(loaded.status()).isEqualTo(NotificationStatus.PENDING);
            assertThat(loaded.body()).isEqualTo("「登录优化」已分配给你");
            assertThat(loaded.suppressedCount()).isZero();
            assertThat(loaded.readAt()).isNull();
            assertThat(loaded.recipientUserId()).isEqualTo(USER);
        }

        @Test
        @DisplayName("投递：insert → listByNotification 一致（含 provider_code 为 null 的 IN_APP）")
        void 投递往返() {
            Notification created = notificationRepository.insert(notification(TENANT, USER));
            deliveryRepository.insert(
                    new NotificationDelivery(
                            TENANT, created.id(), NotificationChannel.IN_APP, null,
                            NotificationDelivery.DEFAULT_MAX_ATTEMPTS, AT));
            deliveryRepository.insert(
                    new NotificationDelivery(
                            TENANT, created.id(), NotificationChannel.EMAIL, "smtp-1",
                            NotificationDelivery.DEFAULT_MAX_ATTEMPTS, AT));

            List<NotificationDelivery> loaded =
                    deliveryRepository.listByNotification(TENANT, created.id());

            assertThat(loaded).hasSize(2);
            assertThat(loaded.get(0).channel()).isEqualTo(NotificationChannel.IN_APP);
            assertThat(loaded.get(0).providerCode()).as("IN_APP 没有 Provider").isNull();
            assertThat(loaded.get(1).providerCode()).isEqualTo("smtp-1");
        }

        @Test
        @DisplayName("⚠️ 乐观锁：版本不匹配时返回空（不是抛异常）")
        void 乐观锁() {
            Notification created = notificationRepository.insert(notification(TENANT, USER));

            // 第一次更新成功，版本 0 → 1
            created.markRead("it", AT.plusSeconds(1));
            assertThat(notificationRepository.updateWithVersion(created)).isPresent();

            // 第二次拿**旧的版本 0** 再更新 → 应失败（有人先改了）
            assertThat(notificationRepository.updateWithVersion(created))
                    .as("同一份带旧版本的对象重复更新必须失败")
                    .isEmpty();
        }

        @Test
        @DisplayName("⚠️ 列表：计数与列表用同一组条件（不会出现「列表 3 条、总数 10 条」）")
        void 列表计数一致() {
            templateRepository.insert(template(TENANT));
            templateRepository.insert(
                    new NotificationTemplate(
                            TENANT, new TemplateCode("system.notice"), "系统公告", "内容", "it", AT));
            // 别的租户的模板不该被算进来
            templateRepository.insert(template(OTHER_TENANT));

            PageSlice<NotificationTemplate> page = templateRepository.list(TENANT, false, 1, 10);

            assertThat(page.items()).hasSize(2);
            assertThat(page.total()).isEqualTo(2);
        }
    }

    // ═════════════════════════════════════════════════════════════
    // §4.2 收件箱的跨用户防线（**四个方法逐条**）
    // ═════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("§4.2 收件箱的跨用户防线（收件箱没有权限点，全靠它）")
    class 跨用户防线 {

        @Test
        @DisplayName("⚠️⚠️ listInbox：只返回自己的（别人的通知看不见）")
        void 列表只返回自己() {
            notificationRepository.insert(notification(TENANT, USER));
            notificationRepository.insert(notification(TENANT, OTHER_USER));

            PageSlice<Notification> mine =
                    notificationRepository.listInbox(TENANT, USER, false, 1, 20);

            assertThat(mine.items()).hasSize(1);
            assertThat(mine.total()).isEqualTo(1);
            assertThat(mine.items().get(0).recipientUserId()).isEqualTo(USER);
        }

        @Test
        @DisplayName("⚠️⚠️ findByIdForRecipient：别人的 id → 空（调用方转 404）")
        void 详情跨用户为空() {
            Notification mine = notificationRepository.insert(notification(TENANT, USER));

            assertThat(notificationRepository.findByIdForRecipient(TENANT, USER, mine.id()))
                    .isPresent();
            assertThat(
                            notificationRepository.findByIdForRecipient(
                                    TENANT, OTHER_USER, mine.id()))
                    .as("⚠️ 别人的通知必须查不到 —— 这是收件箱详情唯一的防线")
                    .isEmpty();
            // ⚠️ 但「管理侧」的 findById 仍能查到（投递任务要用它）
            assertThat(notificationRepository.findById(TENANT, mine.id())).isPresent();
        }

        @Test
        @DisplayName("⚠️⚠️ countUnread：只算自己的")
        void 未读计数只算自己() {
            notificationRepository.insert(notification(TENANT, USER));
            notificationRepository.insert(notification(TENANT, USER));
            notificationRepository.insert(notification(TENANT, OTHER_USER));

            assertThat(notificationRepository.countUnread(TENANT, USER)).isEqualTo(2);
            assertThat(notificationRepository.countUnread(TENANT, OTHER_USER)).isEqualTo(1);
        }

        @Test
        @DisplayName("⚠️⚠️ markAllRead：只影响自己，且**别人的仍是未读**")
        void 全部已读只影响自己() {
            notificationRepository.insert(notification(TENANT, USER));
            notificationRepository.insert(notification(TENANT, OTHER_USER));

            int rows = notificationRepository.markAllRead(TENANT, USER, "it", AT.plusSeconds(5));

            assertThat(rows).isEqualTo(1);
            assertThat(notificationRepository.countUnread(TENANT, USER)).isZero();
            assertThat(notificationRepository.countUnread(TENANT, OTHER_USER))
                    .as("⚠️ 别人的未读数不该被改 —— 断言副作用没发生")
                    .isEqualTo(1);
        }

        @Test
        @DisplayName("⚠️ markAllRead 幂等：重复调用影响 0 行（不刷新已读行的 read_at）")
        void 全部已读幂等() {
            notificationRepository.insert(notification(TENANT, USER));

            assertThat(notificationRepository.markAllRead(TENANT, USER, "it", AT.plusSeconds(5)))
                    .isEqualTo(1);
            assertThat(notificationRepository.markAllRead(TENANT, USER, "it", AT.plusSeconds(9)))
                    .as("第二次没有未读行可改")
                    .isZero();
        }

        @Test
        @DisplayName("⚠️ 未读数走的是**只扫未读行**的条件（已读后不再计入）")
        void 已读后不计入() {
            Notification created = notificationRepository.insert(notification(TENANT, USER));
            created.markRead("it", AT.plusSeconds(1));
            notificationRepository.updateWithVersion(created);

            assertThat(notificationRepository.countUnread(TENANT, USER)).isZero();
        }
    }

    // ═════════════════════════════════════════════════════════════
    // §4.3 投递的条件更新（并发控制的唯一落点）
    // ═════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("§4.3 投递的条件更新（并发控制）")
    class 条件更新 {

        /**
         * 造一条投递。
         *
         * @param notificationId 所属通知
         * @return 投递
         */
        private NotificationDelivery pending(long notificationId) {
            return new NotificationDelivery(
                    TENANT, notificationId, NotificationChannel.EMAIL, "smtp-1",
                    NotificationDelivery.DEFAULT_MAX_ATTEMPTS, AT);
        }

        @Test
        @DisplayName("⚠️⚠️ 领取：第一次成功，第二次**影响 0 行**（有人先领走了 → 调用方跳过）")
        void 并发领取只有一条成功() {
            Notification n = notificationRepository.insert(notification(TENANT, USER));
            NotificationDelivery first = deliveryRepository.insert(pending(n.id()));

            // 第一个人领取
            first.claim(AT.plusSeconds(1));
            assertThat(deliveryRepository.updateIfStatus(first, DeliveryStatus.PENDING)).isTrue();

            // 第二个人拿的是**同一份 PENDING 快照**（模拟并发）
            NotificationDelivery second =
                    NotificationDelivery.restore(
                            first.id(), TENANT, n.id(), NotificationChannel.EMAIL, "smtp-1",
                            DeliveryStatus.PENDING, 0, NotificationDelivery.DEFAULT_MAX_ATTEMPTS,
                            DeliveryOutcome.none(), null, null, AT, AT);
            second.claim(AT.plusSeconds(2));

            assertThat(deliveryRepository.updateIfStatus(second, DeliveryStatus.PENDING))
                    .as("⚠️ 库里已经是 SENDING，条件更新必须影响 0 行 —— 而那是**正常结果**，不是报错")
                    .isFalse();

            // 库里的 attempt_count 只被加了 1 次
            Integer attempts =
                    jdbcTemplate.queryForObject(
                            "SELECT attempt_count FROM platform.notification_delivery WHERE id = ?",
                            Integer.class, first.id());
            assertThat(attempts).as("⚠️ 两次领取只能算一次").isEqualTo(1);
        }

        @Test
        @DisplayName("⚠️ 成功：SENDING → DELIVERED，写入 delivered_at 与响应码")
        void 成功() {
            Notification n = notificationRepository.insert(notification(TENANT, USER));
            NotificationDelivery d = deliveryRepository.insert(pending(n.id()));
            d.claim(AT.plusSeconds(1));
            deliveryRepository.updateIfStatus(d, DeliveryStatus.PENDING);

            d.succeed(DeliveryOutcome.of("250", "ok"), AT.plusSeconds(2));
            assertThat(deliveryRepository.updateIfStatus(d, DeliveryStatus.SENDING)).isTrue();

            NotificationDelivery loaded = deliveryRepository.findById(TENANT, d.id()).orElseThrow();
            assertThat(loaded.status()).isEqualTo(DeliveryStatus.DELIVERED);
            assertThat(loaded.deliveredAt()).isNotNull();
            assertThat(loaded.outcome().code()).isEqualTo("250");
        }

        @Test
        @DisplayName("⚠️ 失败未达上限：回到 PENDING，且 attempt_count 保留")
        void 失败可重试() {
            Notification n = notificationRepository.insert(notification(TENANT, USER));
            NotificationDelivery d = deliveryRepository.insert(pending(n.id()));
            d.claim(AT.plusSeconds(1));
            deliveryRepository.updateIfStatus(d, DeliveryStatus.PENDING);

            assertThat(d.fail(DeliveryOutcome.of("421", "temp"), AT.plusSeconds(2)))
                    .as("第 1 次失败仍可重试")
                    .isFalse();
            assertThat(deliveryRepository.updateIfStatus(d, DeliveryStatus.SENDING)).isTrue();

            NotificationDelivery loaded = deliveryRepository.findById(TENANT, d.id()).orElseThrow();
            assertThat(loaded.status()).isEqualTo(DeliveryStatus.PENDING);
            assertThat(loaded.attemptCount()).isEqualTo(1);
            assertThat(loaded.deliveredAt()).isNull();
        }

        @Test
        @DisplayName("⚠️⚠️ findClaimable：只捞 PENDING 且**未达上限**的（超时回收留下的那行不能被领）")
        void 待投递扫描() {
            Notification n = notificationRepository.insert(notification(TENANT, USER));
            NotificationDelivery claimable = deliveryRepository.insert(pending(n.id()));

            // 造一条「PENDING 且 attempt == max」—— 模拟「领取后超时被回收」
            jdbcTemplate.update(
                    "INSERT INTO platform.notification_delivery "
                            + "(tenant_id, notification_id, channel, provider_code, status,"
                            + " attempt_count, max_attempts, created_at, updated_at)"
                            + " VALUES (?, ?, 'EMAIL', 'smtp-1', 'PENDING', 3, 3, ?, ?)",
                    TENANT, n.id(), ts(AT), ts(AT));

            List<NotificationDelivery> found = deliveryRepository.findClaimable(50);

            assertThat(found).extracting(NotificationDelivery::id).containsExactly(claimable.id());
            assertThat(found.get(0).claimable()).isTrue();
        }

        @Test
        @DisplayName("⚠️⚠️ findStuckSending：只捞超过阈值的 SENDING")
        void 卡住的发送扫描() {
            Notification n = notificationRepository.insert(notification(TENANT, USER));
            NotificationDelivery stuck = deliveryRepository.insert(pending(n.id()));
            stuck.claim(AT);
            deliveryRepository.updateIfStatus(stuck, DeliveryStatus.PENDING);

            assertThat(deliveryRepository.findStuckSending(AT.plusSeconds(600), 50))
                    .as("阈值晚于 updated_at → 捞得到")
                    .extracting(NotificationDelivery::id)
                    .contains(stuck.id());
            assertThat(deliveryRepository.findStuckSending(AT.minusSeconds(600), 50))
                    .as("阈值早于 updated_at → 捞不到（避免把「正在发」的回收掉）")
                    .extracting(NotificationDelivery::id)
                    .doesNotContain(stuck.id());
        }

        @Test
        @DisplayName("⚠️ 清理：分批删除超过保留期的行（**PG 的 DELETE 没有 LIMIT**）")
        void 清理分批() {
            Notification n = notificationRepository.insert(notification(TENANT, USER));
            deliveryRepository.insert(pending(n.id()));

            assertThat(deliveryRepository.deleteOlderThan(AT.plusSeconds(1), 10)).isEqualTo(1);
            assertThat(deliveryRepository.listByNotification(TENANT, n.id())).isEmpty();
        }
    }

    // ═════════════════════════════════════════════════════════════
    // 偏好的整体替换
    // ═════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("偏好的整体替换（⚠️「取消勾选」必须真的生效）")
    class 偏好替换 {

        /**
         * 造一条偏好。
         *
         * @param category 分类
         * @param enabled  是否接收
         * @return 偏好
         */
        private NotificationPreference pref(String category, boolean enabled) {
            return new NotificationPreference(
                    TENANT, USER, NotificationChannel.EMAIL, new PreferenceCategory(category),
                    enabled, "it", AT);
        }

        @Test
        @DisplayName("⚠️⚠️ 先删后插：新清单里没有的组合**真的消失**（取消勾选不会静默失效）")
        void 取消勾选真的生效() {
            preferenceRepository.replaceAll(
                    TENANT, USER, List.of(pref("task", true), pref("system", false)));
            assertThat(preferenceRepository.listByUser(TENANT, USER)).hasSize(2);

            // 新清单只留 task —— system 那条必须被删掉
            preferenceRepository.replaceAll(TENANT, USER, List.of(pref("task", true)));

            assertThat(preferenceRepository.listByUser(TENANT, USER))
                    .as("⚠️ 只插入/更新会让 system 那条仍在库里（仍是「明确关闭」）")
                    .hasSize(1)
                    .extracting(p -> p.category().value())
                    .containsExactly("task");
        }

        @Test
        @DisplayName("⚠️ 空清单 = 全部恢复默认（删光）")
        void 空清单删光() {
            preferenceRepository.replaceAll(TENANT, USER, List.of(pref("task", false)));

            preferenceRepository.replaceAll(TENANT, USER, List.of());

            assertThat(preferenceRepository.listByUser(TENANT, USER)).isEmpty();
        }

        @Test
        @DisplayName("⚠️⚠️ 越权防线：清单里混入**别人的**行 → 直接拒，且不写任何数据")
        void 混入别人的行被拒() {
            NotificationPreference foreign =
                    new NotificationPreference(
                            TENANT, OTHER_USER, NotificationChannel.EMAIL,
                            new PreferenceCategory("task"), false, "it", AT);

            assertThatThrownBy(
                            () -> preferenceRepository.replaceAll(TENANT, USER, List.of(foreign)))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThat(preferenceRepository.listByUser(TENANT, OTHER_USER))
                    .as("被拒的请求不该改到别人")
                    .isEmpty();
        }

        @Test
        @DisplayName("⚠️ 整体替换**换 id**（删掉重建），且只影响自己")
        void 只影响自己() {
            preferenceRepository.replaceAll(TENANT, OTHER_USER, List.of(
                    new NotificationPreference(
                            TENANT, OTHER_USER, NotificationChannel.EMAIL,
                            new PreferenceCategory("task"), false, "it", AT)));

            preferenceRepository.replaceAll(TENANT, USER, List.of(pref("task", true)));

            assertThat(preferenceRepository.listByUser(TENANT, OTHER_USER))
                    .as("⚠️ 别人的偏好不该被动")
                    .hasSize(1);
        }
    }

    // ═════════════════════════════════════════════════════════════
    // §4.1 库层约束「真插一条」（17 条，**只能用原生 SQL**）
    // ═════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("§4.1 库层约束「真插一条」（26 条 = 本类 @Test 计数，2026-10-31 实测）")
    class 库层约束 {

        /**
         * 直接插一行通知（绕过领域层）。
         *
         * @param tenantId   租户
         * @param status     状态
         * @param body       正文
         * @return 无
         */
        private void rawInsertNotification(long tenantId, String status, String body) {
            jdbcTemplate.update(
                    "INSERT INTO platform.notification "
                            + "(tenant_id, recipient_user_id, template_code, title, body, status,"
                            + " suppressed_count, created_at, updated_at, version)"
                            + " VALUES (?, ?, 'task.assigned', 't', ?, ?, 0, ?, ?, 0)",
                    tenantId, USER, body, status, ts(AT), ts(AT));
        }

        /**
         * 直接插一行投递（绕过领域层）。
         *
         * @param tenantId       租户
         * @param notificationId 所属通知
         * @param status         状态
         * @param attemptCount   已尝试次数
         * @param maxAttempts    上限
         * @param deliveredAt    送达时刻，可为 {@code null}
         */
        private void rawInsertDelivery(
                long tenantId, long notificationId, String status, int attemptCount, int maxAttempts,
                Instant deliveredAt) {
            rawInsertDelivery(tenantId, notificationId, status, attemptCount, maxAttempts,
                    deliveredAt, null);
        }

        /**
         * 直接插一行投递（带 {@code suppressed_reason}，O-50）。
         *
         * @param tenantId         租户
         * @param notificationId   所属通知
         * @param status           状态
         * @param attemptCount     已尝试次数
         * @param maxAttempts      上限
         * @param deliveredAt      送达时刻，可为 {@code null}
         * @param suppressedReason 被拦原因，可为 {@code null}
         */
        private void rawInsertDelivery(
                long tenantId, long notificationId, String status, int attemptCount, int maxAttempts,
                Instant deliveredAt, String suppressedReason) {
            jdbcTemplate.update(
                    "INSERT INTO platform.notification_delivery "
                            + "(tenant_id, notification_id, channel, provider_code, status,"
                            + " attempt_count, max_attempts, delivered_at, suppressed_reason,"
                            + " created_at, updated_at)"
                            + " VALUES (?, ?, 'EMAIL', 'smtp-1', ?, ?, ?, ?, ?, ?, ?)",
                    tenantId, notificationId, status, attemptCount, maxAttempts,
                    ts(deliveredAt), suppressedReason, ts(AT), ts(AT));
        }

        /**
         * 取一行通知的 id。
         *
         * @return id
         */
        private long anyNotificationId() {
            Long id =
                    jdbcTemplate.queryForObject(
                            "SELECT id FROM platform.notification WHERE tenant_id = ? ORDER BY id DESC LIMIT 1",
                            Long.class, TENANT);
            return id == null ? -1L : id;
        }

        @Test
        @DisplayName("① 合法 PENDING 通知 → 成功")
        void 合法通知() {
            rawInsertNotification(TENANT, "PENDING", "正文");

            assertThat(
                            jdbcTemplate.queryForObject(
                                    "SELECT count(*) FROM platform.notification WHERE tenant_id = ?",
                                    Integer.class, TENANT))
                    .isEqualTo(1);
        }

        @Test
        @DisplayName("② 非法状态 → 被 ck_notification_status 拒")
        void 非法状态被拒() {
            assertThatThrownBy(() -> rawInsertNotification(TENANT, "BOGUS", "正文"))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_notification_status");
        }

        @Test
        @DisplayName("③ 正文残留 ${ → 被 ck_notification_body_rendered 拒")
        void 残留占位符被拒() {
            assertThatThrownBy(() -> rawInsertNotification(TENANT, "PENDING", "你好 ${name}"))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_notification_body_rendered");
        }

        @Test
        @DisplayName("④ tenant_id = 0 → 被拒")
        void 租户零被拒() {
            assertThatThrownBy(() -> rawInsertNotification(0L, "PENDING", "正文"))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        @Test
        @DisplayName("⑤ Provider 的 config 带 password 键 → 被 ck_..._config_no_secret 拒")
        void 配置带凭据键被拒() {
            assertThatThrownBy(
                            () ->
                                    jdbcTemplate.update(
                                            "INSERT INTO platform.notification_provider "
                                                    + "(tenant_id, channel, code, config, created_at, updated_at, version)"
                                                    + " VALUES (?, 'EMAIL', 'smtp-x',"
                                                    + " '{\"host\":\"h\",\"password\":\"p\"}'::jsonb, ?, ?, 0)",
                                            TENANT, ts(AT), ts(AT)))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_notification_provider_config_no_secret");
        }

        @Test
        @DisplayName("⑥ 合法 PENDING 投递（attempt=0）→ 成功")
        void 合法投递() {
            rawInsertNotification(TENANT, "PENDING", "正文");

            rawInsertDelivery(TENANT, anyNotificationId(), "PENDING", 0, 3, null);

            assertThat(
                            jdbcTemplate.queryForObject(
                                    "SELECT count(*) FROM platform.notification_delivery WHERE tenant_id = ?",
                                    Integer.class, TENANT))
                    .isEqualTo(1);
        }

        @Test
        @DisplayName("⑦ SENDING 但 attempt_count = 0 → 被 ck_..._sending_shape 拒")
        void 发送中却零次被拒() {
            rawInsertNotification(TENANT, "PENDING", "正文");

            assertThatThrownBy(
                            () -> rawInsertDelivery(TENANT, anyNotificationId(), "SENDING", 0, 3, null))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_notification_delivery_sending_shape");
        }

        @Test
        @DisplayName("⑧ DELIVERED 但无 delivered_at → 被 ck_..._delivered_shape 拒")
        void 已送达却无时刻被拒() {
            rawInsertNotification(TENANT, "PENDING", "正文");

            assertThatThrownBy(
                            () -> rawInsertDelivery(TENANT, anyNotificationId(), "DELIVERED", 1, 3, null))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_notification_delivery_delivered_shape");
        }

        @Test
        @DisplayName("⑨ FAILED 但 attempt < max → 被 ck_..._failed_shape 拒")
        void 失败却未用尽被拒() {
            rawInsertNotification(TENANT, "PENDING", "正文");

            assertThatThrownBy(
                            () -> rawInsertDelivery(TENANT, anyNotificationId(), "FAILED", 1, 3, null))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_notification_delivery_failed_shape");
        }

        @Test
        @DisplayName("⑩ 非终态却有 delivered_at → 被 ck_..._not_delivered_shape 拒")
        void 未送达却有时刻被拒() {
            rawInsertNotification(TENANT, "PENDING", "正文");

            assertThatThrownBy(
                            () ->
                                    rawInsertDelivery(
                                            TENANT, anyNotificationId(), "PENDING", 0, 3, AT.plusSeconds(9)))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_notification_delivery_not_delivered_shape");
        }

        @Test
        @DisplayName("⑪ 跨租户的投递 → 被**复合外键**拒（库里根本不可能存在）")
        void 跨租户投递被拒() {
            rawInsertNotification(TENANT, "PENDING", "正文");
            long notificationId = anyNotificationId();

            assertThatThrownBy(
                            () -> rawInsertDelivery(OTHER_TENANT, notificationId, "PENDING", 0, 3, null))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("fk_notification_delivery_notification");
        }

        @Test
        @DisplayName("⑫ ⚠️ 转换 PENDING → SENDING → PENDING（重试）**合法**（不能被约束误拦）")
        void 重试转换合法() {
            rawInsertNotification(TENANT, "PENDING", "正文");
            rawInsertDelivery(TENANT, anyNotificationId(), "PENDING", 0, 3, null);

            int toSending =
                    jdbcTemplate.update(
                            "UPDATE platform.notification_delivery SET status = 'SENDING', attempt_count = 1"
                                    + " WHERE tenant_id = ?",
                            TENANT);
            int backToPending =
                    jdbcTemplate.update(
                            "UPDATE platform.notification_delivery SET status = 'PENDING'"
                                    + " WHERE tenant_id = ?",
                            TENANT);

            assertThat(toSending).isEqualTo(1);
            assertThat(backToPending)
                    .as("⚠️ 合法的转换必须走得通 —— 形状约束不能误拦状态机")
                    .isEqualTo(1);
        }

        @Test
        @DisplayName("⑬ ⚠️ 转换 SENDING → DELIVERED **合法**")
        void 送达转换合法() {
            rawInsertNotification(TENANT, "PENDING", "正文");
            rawInsertDelivery(TENANT, anyNotificationId(), "PENDING", 0, 3, null);
            jdbcTemplate.update(
                    "UPDATE platform.notification_delivery SET status = 'SENDING', attempt_count = 1"
                            + " WHERE tenant_id = ?",
                    TENANT);

            int rows =
                    jdbcTemplate.update(
                            "UPDATE platform.notification_delivery SET status = 'DELIVERED', delivered_at = ?"
                                    + " WHERE tenant_id = ?",
                            ts(AT.plusSeconds(9)), TENANT);

            assertThat(rows).isEqualTo(1);
        }

        @Test
        @DisplayName("⑭ ⚠️ 转换 DELIVERED → SENDING（回退）**库层拦不住** —— 已知限制，转换归领域层")
        void 回退库层拦不住() {
            rawInsertNotification(TENANT, "PENDING", "正文");
            rawInsertDelivery(TENANT, anyNotificationId(), "PENDING", 0, 3, null);

            // ① PENDING → SENDING（attempt=1，delivered_at 仍为 NULL）
            jdbcTemplate.update(
                    "UPDATE platform.notification_delivery SET status = 'SENDING', attempt_count = 1"
                            + " WHERE tenant_id = ?",
                    TENANT);
            // ② SENDING → DELIVERED（写入 delivered_at）
            jdbcTemplate.update(
                    "UPDATE platform.notification_delivery SET status = 'DELIVERED', delivered_at = ?"
                            + " WHERE tenant_id = ?",
                    ts(AT.plusSeconds(9)), TENANT);

            // ③ ⚠️ 回退必须在**一条语句**里同时清 delivered_at ——
            //    否则撞上的是 ck_..._not_delivered_shape（**形状**约束），
            //    而那证明的是「形状拦住了半吊子回退」，**不是**「转换被拦住了」。
            //    ⚠️ 这正是我第一版测试写错的地方（MEMORY.md 2.4：先自查「我的测试是否真能测出这个行为」）。
            int rows =
                    jdbcTemplate.update(
                            "UPDATE platform.notification_delivery"
                                    + " SET status = 'SENDING', delivered_at = NULL WHERE tenant_id = ?",
                            TENANT);

            assertThat(rows)
                    .as(
                            "⚠️ **刻意断言它能成功**：CHECK 只能看当前行、看不到旧值，"
                                    + "因此「回退」在库层拦不住（03-database-design §三）。"
                                    + "转换由 DeliveryStatus.requireTransitionTo 管 —— "
                                    + "若哪天这条断言变红，说明有人加了触发器，"
                                    + "那会让状态机变成两份实现")
                    .isEqualTo(1);
        }

        @Test
        @DisplayName("⑮ 行数断言")
        void 行数断言() {
            rawInsertNotification(TENANT, "PENDING", "正文");
            rawInsertDelivery(TENANT, anyNotificationId(), "PENDING", 0, 3, null);

            assertThat(
                            jdbcTemplate.queryForObject(
                                    "SELECT count(*) FROM platform.notification WHERE tenant_id = ?",
                                    Integer.class, TENANT))
                    .isEqualTo(1);
            assertThat(
                            jdbcTemplate.queryForObject(
                                    "SELECT count(*) FROM platform.notification_delivery WHERE tenant_id = ?",
                                    Integer.class, TENANT))
                    .isEqualTo(1);
        }

        @Test
        @DisplayName("⑯ 带 encrypted_secret 的 Provider → 成功（O-49）")
        void 带凭据密文成功() {
            // ⚠️ 必须给 created_by：本列在库层**可空**，而聚合的构造器要求它非空 ——
            //    这是「**库层比领域层松**」的方向（安全方向，MEMORY.md 3.6）：
            //    领域层更严只会让「绕过领域层的写」读不回来，**不会**让合法写入失败。
            //    ⚠️ 而反向（库层更严）才危险：那会让「领域层通过、写库失败」。
            jdbcTemplate.update(
                    "INSERT INTO platform.notification_provider "
                            + "(tenant_id, channel, code, encrypted_secret, config, created_by,"
                            + " created_at, updated_at, version)"
                            + " VALUES (?, 'EMAIL', 'smtp-1', 'v1:abc',"
                            + " '{\"host\":\"h\"}'::jsonb, 'it', ?, ?, 0)",
                    TENANT, ts(AT), ts(AT));

            assertThat(
                            providerRepository.findUsableByChannel(TENANT, NotificationChannel.EMAIL))
                    .as("⚠️ 这同时验证了 findUsableByChannel 的「有凭据密文才算可用」")
                    .isPresent();
        }

        @Test
        @DisplayName("⚠️⚠️ 「可用」的两条<u>反例</u>：停用 / 没有凭据 → 都<u>不</u>可用")
        void 不可用的两条分支() {
            // ⚠️⚠️ 这条规则（`enabled = true` **且** `encrypted_secret IS NOT NULL`）
            //    在**生产里只有一份实现** —— `findUsableByChannel` 的 SQL 条件。
            //    因此它的**两条反例**必须在这里覆盖：
            //    否则「有人把 SQL 里的 `enabled = eq(true)` 删掉」**不会有任何测试变红**。
            //
            // ⚠️ 早先只覆盖了正例（`⑯`），而正例**证明不了**条件真的在生效 ——
            //    去掉任何一个条件，正例仍然通过（`MEMORY.md` 2.18：
            //    「两条路径产生同一可观察结果时，绿测试无法证明是哪条在生效」）。
            jdbcTemplate.update(
                    "INSERT INTO platform.notification_provider "
                            + "(tenant_id, channel, code, encrypted_secret, config, enabled, created_by,"
                            + " created_at, updated_at, version)"
                            + " VALUES (?, 'EMAIL', 'smtp-disabled', 'v1:abc',"
                            + " '{\"host\":\"h\"}'::jsonb, false, 'it', ?, ?, 0)",
                    TENANT, ts(AT), ts(AT));
            jdbcTemplate.update(
                    "INSERT INTO platform.notification_provider "
                            + "(tenant_id, channel, code, encrypted_secret, config, created_by,"
                            + " created_at, updated_at, version)"
                            + " VALUES (?, 'EMAIL', 'smtp-no-cred', NULL,"
                            + " '{\"host\":\"h\"}'::jsonb, 'it', ?, ?, 0)",
                    TENANT, ts(AT), ts(AT));

            assertThat(
                            providerRepository.findUsableByChannel(TENANT, NotificationChannel.EMAIL))
                    .as("⚠️ 停用的（enabled = false）与没有凭据密文的都不算「可用」")
                    .isEmpty();
        }

        @Test
        @DisplayName("⑰ 空白 encrypted_secret → 被 ck_..._secret_shape 拒（O-49）")
        void 空白凭据被拒() {
            assertThatThrownBy(
                            () ->
                                    jdbcTemplate.update(
                                            "INSERT INTO platform.notification_provider "
                                                    + "(tenant_id, channel, code, encrypted_secret, config,"
                                                    + " created_at, updated_at, version)"
                                                    + " VALUES (?, 'EMAIL', 'smtp-1', '   ',"
                                                    + " '{}'::jsonb, ?, ?, 0)",
                                            TENANT, ts(AT), ts(AT)))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_notification_provider_secret_shape");
        }

        @Test
        @DisplayName("⑰-b 明文形态的 encrypted_secret → 被 ck_..._secret_shape 拒（O-49）")
        void 明文凭据被拒() {
            // ⚠️ 这条防的是「有人为了省事，直接把口令写进密文列」——
            //    形状约束用 `~ '^v[0-9]+:'` 而不是 `LIKE 'v%:'`：
            //    PG 的 LIKE 是**整串匹配**，「以 v 开头且以冒号结尾」，
            //    真实密文 `v1:<base64>` 永不满足（M10 V1003 的真实事故）
            assertThatThrownBy(
                            () ->
                                    jdbcTemplate.update(
                                            "INSERT INTO platform.notification_provider "
                                                    + "(tenant_id, channel, code, encrypted_secret, config,"
                                                    + " created_at, updated_at, version)"
                                                    + " VALUES (?, 'EMAIL', 'smtp-1', 'hunter2',"
                                                    + " '{}'::jsonb, ?, ?, 0)",
                                            TENANT, ts(AT), ts(AT)))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_notification_provider_secret_shape");
        }

        @Test
        @DisplayName("⑱ 工作流渠道含非法取值 → 被 ck_..._channels_valid 拒")
        void 非法渠道被拒() {
            assertThatThrownBy(
                            () ->
                                    jdbcTemplate.update(
                                            "INSERT INTO platform.notification_workflow "
                                                    + "(tenant_id, event_code, template_code, channels,"
                                                    + " created_at, updated_at, version)"
                                                    + " VALUES (?, 'task.assigned', 'task.assigned',"
                                                    + " ARRAY['BOGUS']::varchar(16)[], ?, ?, 0)",
                                            TENANT, ts(AT), ts(AT)))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_notification_workflow_channels_valid");
        }

        @Test
        @DisplayName("⑲ 工作流渠道为空数组 → 被 ck_..._channels_not_empty 拒")
        void 空渠道被拒() {
            assertThatThrownBy(
                            () ->
                                    jdbcTemplate.update(
                                            "INSERT INTO platform.notification_workflow "
                                                    + "(tenant_id, event_code, template_code, channels,"
                                                    + " created_at, updated_at, version)"
                                                    + " VALUES (?, 'task.assigned', 'task.assigned',"
                                                    + " ARRAY[]::varchar(16)[], ?, ?, 0)",
                                            TENANT, ts(AT), ts(AT)))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        @Test
        @DisplayName("⑳ 偏好分类格式非法 → 被 ck_..._category_format 拒")
        void 分类格式被拒() {
            assertThatThrownBy(
                            () ->
                                    jdbcTemplate.update(
                                            "INSERT INTO platform.notification_preference "
                                                    + "(tenant_id, user_id, channel, category, enabled,"
                                                    + " created_at, updated_at, version)"
                                                    + " VALUES (?, ?, 'EMAIL', 'Task.1', true, ?, ?, 0)",
                                            TENANT, USER, ts(AT), ts(AT)))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_notification_preference_category_format");
        }

        // ── O-50：SUPPRESSED 的形状（真插一条，桩仓储证明不了 DDL）────────────

        @Test
        @DisplayName("㉑ 合法 SUPPRESSED（有原因、attempt=0）→ 成功，且原因读得回来")
        void 合法被拦投递() {
            rawInsertNotification(TENANT, "PENDING", "正文");

            rawInsertDelivery(
                    TENANT, anyNotificationId(), "SUPPRESSED", 0, 3, null,
                    NotificationDelivery.SUPPRESS_REASON_PREFERENCE_OFF);

            // ⚠️ 这一条是 O-50 的**唯一**库层证据：
            //    「为什么没发」必须能从数据里读出来，而不是只在内存里。
            assertThat(
                            jdbcTemplate.queryForObject(
                                    "SELECT suppressed_reason FROM platform.notification_delivery"
                                            + " WHERE tenant_id = ?",
                                    String.class, TENANT))
                    .isEqualTo(NotificationDelivery.SUPPRESS_REASON_PREFERENCE_OFF);
        }

        @Test
        @DisplayName("㉒ SUPPRESSED 但没有原因 → 被 ck_..._suppressed_reason 拒（布尔等值的一个方向）")
        void 被拦却无原因被拒() {
            rawInsertNotification(TENANT, "PENDING", "正文");

            assertThatThrownBy(
                            () ->
                                    rawInsertDelivery(
                                            TENANT, anyNotificationId(), "SUPPRESSED", 0, 3, null, null))
                    .as("没有原因的 SUPPRESSED 行 = 「查不到为什么没发」")
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_notification_delivery_suppressed_reason");
        }

        @Test
        @DisplayName("㉓ ⚠️ **不是** SUPPRESSED 却带原因 → 被同一个约束拒（布尔等值的<u>另一个</u>方向）")
        void 未被拦却带原因被拒() {
            rawInsertNotification(TENANT, "PENDING", "正文");

            // ⚠️⚠️ 这一条是「写成单侧 OR 就漏掉」的那一半：
            //    `status <> 'SUPPRESSED' OR suppressed_reason IS NOT NULL` 会放行它。
            //    那种行看起来像「被拦了但没原因」，谁也解释不了。
            assertThatThrownBy(
                            () ->
                                    rawInsertDelivery(
                                            TENANT, anyNotificationId(), "PENDING", 0, 3, null,
                                            NotificationDelivery.SUPPRESS_REASON_PREFERENCE_OFF))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_notification_delivery_suppressed_reason");
        }

        @Test
        @DisplayName("㉔ SUPPRESSED 且 attempt_count = 1 → 被 ck_..._suppressed_shape 拒（它是「从未尝试」）")
        void 被拦却尝试过被拒() {
            rawInsertNotification(TENANT, "PENDING", "正文");

            assertThatThrownBy(
                            () ->
                                    rawInsertDelivery(
                                            TENANT, anyNotificationId(), "SUPPRESSED", 1, 3, null,
                                            NotificationDelivery.SUPPRESS_REASON_PREFERENCE_OFF))
                    .as("有尝试次数的 SUPPRESSED 行 = 「发了之后才说没打算发」")
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_notification_delivery_suppressed_shape");
        }
    }
}
