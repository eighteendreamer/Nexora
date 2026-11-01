package com.nexora.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.AbstractIntegrationTest;
import com.nexora.notification.api.EventSendResult;
import com.nexora.notification.api.NotificationFacade;
import com.nexora.notification.domain.model.EventCode;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.NotificationWorkflow;
import com.nexora.notification.domain.model.TemplateCode;
import com.nexora.notification.domain.repository.NotificationTemplateRepository;
import com.nexora.notification.domain.repository.NotificationWorkflowRepository;
import com.nexora.notification.infrastructure.NotificationBootstrapCatalog;
import com.nexora.notification.infrastructure.NotificationBootstrapInitializer;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.context.request.RequestContextHolder;

/**
 * O-59 告警预置的<strong>真实库</strong>集成测试。
 *
 * <h2>⚠️⚠️ 单元测试证明不了的三件事</h2>
 * <ol>
 *   <li><strong>预置数据真的能落库</strong> —— 模板码 {@code monitor.alert.fired} 要过
 *       {@code ck_notification_template_code_format}，工作流的
 *       {@code channels varchar(16)[]} 要过 {@code <@ ARRAY[...]}，收件人要过
 *       {@code bigint[]} 的往返。<strong>桩仓储不校验任何一条</strong>；</li>
 *   <li><strong>预置出来的配置真的能投递</strong> —— 模板占位符、偏好过滤、渠道解析
 *       全在真实链路上；</li>
 *   <li><strong>重复补齐不会产生第二份</strong> —— {@code uk_notification_workflow_event}
 *       会拦，但那要真库才拦得住。</li>
 * </ol>
 *
 * <h2>⚠️ 本类刻意不加类级 {@code @Transactional}</h2>
 * <p>与 {@code NotificationPersistenceIntegrationTest} 同一理由：初始化器与
 * {@code sendByEvent} 各自开自己的事务，套在测试事务里会让「提交之后才生效」的
 * 唯一约束<strong>看起来没生效</strong>。数据靠 {@link #清理()} 逐表删除。
 *
 * <h2>⚠️ 租户标识刻意用一个<u>在 M01 里不存在</u>的号段</h2>
 * <p>启动初始化器（{@code ApplicationReadyEvent}）会遍历 M01 的<strong>活跃租户</strong>
 * 补齐预置。本类用自己的号段，就不会与那条路径抢同一批行 ——
 * 否则「本类插的」与「启动时补的」混在一起，断言「恰好 2 条」会莫名其妙地红。
 */
@DisplayName("M20 告警预置（O-59）：真实库 + Flyway")
class NotificationBootstrapIntegrationTest extends AbstractIntegrationTest {

    /** 本类专用租户（M01 里不存在，避开启动初始化器的遍历）。 */
    private static final long TENANT = 9_930_001L;

    /** 收件人（= 租户所有者）。 */
    private static final long OWNER = 771L;

    private static final Instant AT = Instant.parse("2026-11-01T02:00:00Z");

    @Autowired
    private NotificationBootstrapInitializer initializer;

    @Autowired
    private NotificationTemplateRepository templateRepository;

    @Autowired
    private NotificationWorkflowRepository workflowRepository;

    @Autowired
    private NotificationFacade notificationFacade;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /**
     * 清理本类的数据。
     *
     * <p>⚠️ <strong>先子后父</strong>：{@code notification_delivery} → {@code notification}。
     */
    @AfterEach
    void 清理() {
        for (String table :
                List.of("notification_delivery", "notification", "notification_workflow",
                        "notification_template")) {
            jdbcTemplate.update(
                    "DELETE FROM platform." + table + " WHERE tenant_id = ?", TENANT);
        }
    }

    @Test
    @DisplayName("① 补齐后真实库里有 2 个模板 + 2 个工作流，收件人是所有者")
    void 补齐落库() {
        initializer.ensureForTenant(TENANT, List.of(OWNER));

        assertThat(templateRepository.findByCode(
                        TENANT, new TemplateCode(NotificationBootstrapCatalog.TEMPLATE_ALERT_FIRED)))
                .as("⚠️ 模板码要过 ck_notification_template_code_format —— 桩仓储不校验它")
                .isPresent();
        assertThat(templateRepository.findByCode(
                        TENANT, new TemplateCode(NotificationBootstrapCatalog.TEMPLATE_ALERT_RESOLVED)))
                .isPresent();

        NotificationWorkflow fired = workflowRepository
                .findByEventCode(TENANT, new EventCode(NotificationBootstrapCatalog.EVENT_ALERT_FIRED))
                .orElseThrow();
        assertThat(fired.recipientUserIds())
                .as("⚠️ 收件人必须是租户所有者 —— 这是 O-59 的全部意义")
                .containsExactly(OWNER);
        assertThat(fired.channels()).containsExactly(NotificationChannel.IN_APP);
        assertThat(fired.enabled()).isTrue();
        assertThat(fired.templateCode().value())
                .isEqualTo(NotificationBootstrapCatalog.TEMPLATE_ALERT_FIRED);

        assertThat(workflowRepository
                        .findByEventCode(
                                TENANT,
                                new EventCode(NotificationBootstrapCatalog.EVENT_ALERT_RESOLVED)))
                .as("恢复通知也必须预置 —— 少了它，告警恢复了没人知道")
                .isPresent();
    }

    @Test
    @DisplayName("② 重复补齐不产生第二份（幂等）")
    void 幂等() {
        initializer.ensureForTenant(TENANT, List.of(OWNER));
        initializer.ensureForTenant(TENANT, List.of(OWNER));

        // ⚠️ 每次重启都跑一遍初始化器 —— 若这里变成 4 条，说明「缺则补」被写成了「每次都插」，
        //    而 uk_notification_workflow_event 会让第二次插入直接抛错、启动失败。
        assertThat(count("notification_template")).isEqualTo(2);
        assertThat(count("notification_workflow")).isEqualTo(2);
    }

    @Test
    @DisplayName("③ 补齐后 sendByEvent 真的能投出一条站内信（预置 → 投递闭环）")
    void 告警能投出() {
        initializer.ensureForTenant(TENANT, List.of(OWNER));

        // ⚠️⚠️ **必须清掉测试框架塞进来的请求上下文** —— 本用例模拟的是
        //    M12 的**定时任务**调 sendByEvent（`AlertEvaluationService` → `NotificationAlertNotifier`），
        //    而定时任务线程**没有 HTTP 请求**。
        //
        //    ⚠️ 不清的话，`@SpringBootTest(webEnvironment = MOCK)` 的
        //    `ServletTestExecutionListener` 会挂上一个「假的」RequestAttributes：
        //    `CurrentOperatorResolver.inRequestThread()` 于是返回 true，转而去问 Sa-Token 要登录态 ——
        //    而 Sa-Token 的上下文**依附于真实请求**，这里没有，直接抛
        //    `SaTokenContextException: SaTokenContext 上下文尚未初始化`。
        //    ⚠️ 那**不是**产品缺陷（生产环境的定时任务真的没有 request attributes，
        //    `inRequestThread()` 会走 `anonymous` 分支），是**测试环境比生产多了一层假上下文**。
        //    清掉它，测试才和真实调用场景一致。
        RequestContextHolder.resetRequestAttributes();

        EventSendResult result = notificationFacade.sendByEvent(
                TENANT,
                NotificationBootstrapCatalog.EVENT_ALERT_FIRED,
                Map.of(
                        "ruleName", "CPU 持续偏高",
                        "severity", "CRITICAL",
                        "subject", "server:1:cpu",
                        "startedAt", AT.toString(),
                        "consecutiveBreaches", "3"));

        // ⚠️ 这一条同时证明了三件事：① 预置模板的占位符与调用方给的变量**对得上**
        //    （对不上会渲染出残留占位符 → 400 → 这里会是 FAILED）；
        //    ② 预置的 IN_APP 渠道**不需要 Provider**（否则 409）；
        //    ③ 收件人偏好默认放行（否则被拦成 0 条投递行）。
        assertThat(result.status())
                .as("预置的意义就是「配好就能发」—— 这里 FAILED 说明预置本身是坏的")
                .isEqualTo(EventSendResult.Status.SENT);
        assertThat(count("notification")).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT recipient_user_id FROM platform.notification WHERE tenant_id = ?",
                        Long.class,
                        TENANT))
                .as("收件人必须是工作流里配的那个所有者，不能是别人")
                .isEqualTo(OWNER);
    }

    /**
     * 统计本类租户在某表里的行数。
     *
     * @param table 表名（拼进 SQL，因此只传本类自己的常量）
     * @return 行数
     */
    private int count(String table) {
        Integer rows = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM platform." + table + " WHERE tenant_id = ?",
                Integer.class,
                TENANT);
        return rows == null ? 0 : rows;
    }
}
