package com.nexora.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.log.domain.model.ConditionKind;
import com.nexora.log.domain.model.LogAlert;
import com.nexora.log.domain.model.LogRule;
import com.nexora.log.domain.port.LogAlertNotifierPort;
import com.nexora.monitor.adapter.output.alert.NotificationAlertNotifier;
import com.nexora.monitor.domain.model.Alert;
import com.nexora.monitor.domain.model.AlertRule;
import com.nexora.monitor.domain.model.AlertSeverity;
import com.nexora.monitor.domain.model.AlertSource;
import com.nexora.monitor.domain.model.AlertState;
import com.nexora.monitor.domain.model.Comparator;
import com.nexora.monitor.domain.model.MetricKind;
import com.nexora.monitor.domain.port.AlertNotifier.AlertEventKind;
import com.nexora.notification.api.EventSendResult;
import com.nexora.notification.api.NotificationFacade;
import com.nexora.notification.infrastructure.NotificationBootstrapCatalog;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * M12 与 M20 之间的<strong>告警通知契约守卫</strong>（O-59）。
 *
 * <h2>⚠️⚠️ 它防的是「两边各自的测试都绿、合起来是断的」</h2>
 * <p>O-59 让 M20 为每个租户<strong>预置</strong>一条模板 + 一条工作流，而 M12 的
 * {@code NotificationAlertNotifier} 按<strong>事件码</strong>和<strong>模板变量名</strong>
 * 去用它。这两组字符串<strong>分别写在两个模块里</strong>：
 *
 * <table border="1">
 *   <caption>两侧各写一份，谁也不引用谁</caption>
 *   <tr><th>契约</th><th>M12 侧</th><th>M20 侧</th></tr>
 *   <tr><td>事件码</td><td>{@code NotificationAlertNotifier.EVENT_ALERT_FIRED}</td>
 *       <td>{@code NotificationBootstrapCatalog.EVENT_ALERT_FIRED}</td></tr>
 *   <tr><td>变量名</td><td>{@code variablesOf(...)} 里 {@code put} 的 key</td>
 *       <td>模板正文里的 {@code ${...}} 占位符</td></tr>
 * </table>
 *
 * <p>⚠️ 任何一侧写错，<strong>两边的单元测试都不会红</strong>：
 * <ul>
 *   <li>事件码写错 → M20 的工作流<strong>永远匹配不上</strong>，投递返回 {@code NO_WORKFLOW}，
 *       而「预置成功了」的测试照样绿（它只查了行存在）；</li>
 *   <li>变量名多写一个 → 渲染后残留 {@code ${...}}，发送 <strong>400</strong>，
 *       而「模板存在且启用」的测试照样绿。</li>
 * </ul>
 * <p>→ <strong>判据：跨层的字符串契约必须有<u>跨层</u>的断言</strong>
 * （{@code MEMORY.md}：两层各自都绿、合起来是断的）。
 *
 * <h2>⚠️ 为什么不比较「常量 vs 常量」</h2>
 * <p>变量那一半<strong>没有</strong>常量可比 —— M12 的 {@code variablesOf} 是
 * {@code private}，真实产出才是唯一事实。因此本类<strong>真的调一次 {@code notify(...)}</strong>、
 * 把 {@code sendByEvent} 收到的变量抓下来比。
 * ⚠️ 抄一份清单到常量里只能证明「我抄得对」。
 */
@DisplayName("跨模块契约：M12 告警投递 ↔ M20 告警预置")
class NotificationBootstrapContractTest {

    private static final long TENANT = 7L;
    private static final long RULE_ID = 3L;
    private static final Instant NOW = Instant.parse("2026-11-01T00:00:00Z");

    @Test
    @DisplayName("① 预置工作流的事件码必须与 M12 的契约事件码逐字一致")
    void 事件码一致() {
        assertThat(NotificationBootstrapCatalog.EVENT_ALERT_FIRED)
                .as("⚠️ 不一致 ⇒ M20 预置的工作流永远匹配不上，告警投递返回 NO_WORKFLOW 而不报错")
                .isEqualTo(NotificationAlertNotifier.EVENT_ALERT_FIRED);
        assertThat(NotificationBootstrapCatalog.EVENT_ALERT_RESOLVED)
                .as("⚠️ 同上 —— 恢复通知会比触发通知更隐蔽：没人会去查「恢复为什么没来」")
                .isEqualTo(NotificationAlertNotifier.EVENT_ALERT_RESOLVED);

        assertThat(NotificationBootstrapCatalog.EVENT_LOG_ALERT_FIRED)
                .isEqualTo(com.nexora.log.adapter.output.alert.NotificationAlertNotifier.EVENT_ALERT_FIRED);
        assertThat(NotificationBootstrapCatalog.EVENT_LOG_ALERT_RESOLVED)
                .isEqualTo(com.nexora.log.adapter.output.alert.NotificationAlertNotifier.EVENT_ALERT_RESOLVED);

        // 预置的工作流必须恰好覆盖 M12 与 M13 会发的四个事件
        assertThat(NotificationBootstrapCatalog.WORKFLOWS)
                .extracting(NotificationBootstrapCatalog.WorkflowSeed::eventCode)
                .as("预置的工作流必须覆盖 M12 监控与 M13 日志告警事件")
                .containsExactlyInAnyOrder(
                        NotificationAlertNotifier.EVENT_ALERT_FIRED,
                        NotificationAlertNotifier.EVENT_ALERT_RESOLVED,
                        com.nexora.log.adapter.output.alert.NotificationAlertNotifier.EVENT_ALERT_FIRED,
                        com.nexora.log.adapter.output.alert.NotificationAlertNotifier.EVENT_ALERT_RESOLVED);
    }

    @Test
    @DisplayName("② 预置模板的每个占位符都必须由对应模块（M12 / M13）真的产出")
    void 占位符都被产出() {
        Set<String> monitorProvided = variablesProducedByNotifier();
        Set<String> monitorUsed = placeholdersInCatalog("monitor.");

        assertThat(monitorProvided).isNotEmpty();
        assertThat(monitorUsed).isNotEmpty();
        assertThat(monitorProvided)
                .as("M12 模板用了 M12 不产出的变量")
                .containsAll(monitorUsed);

        Set<String> logProvided = variablesProducedByLogNotifier();
        Set<String> logUsed = placeholdersInCatalog("log.");

        assertThat(logProvided).isNotEmpty();
        assertThat(logUsed).isNotEmpty();
        assertThat(logProvided)
                .as("M13 模板用了 M13 不产出的变量")
                .containsAll(logUsed);
    }

    @Test
    @DisplayName("③ 两个预置模板必须说不同的话（复制粘贴会把「恢复」写成「触发」）")
    void 两个模板不同() {
        // ⚠️ 复制粘贴是最常见的错法：两个模板内容一样，于是「已恢复」的通知
        //    长得和「告警触发」一模一样 —— 收件人会以为告警又响了一次。
        assertThat(NotificationBootstrapCatalog.TEMPLATES)
                .extracting(NotificationBootstrapCatalog.TemplateSeed::title)
                .doesNotHaveDuplicates();
        assertThat(NotificationBootstrapCatalog.TEMPLATES)
                .extracting(NotificationBootstrapCatalog.TemplateSeed::body)
                .doesNotHaveDuplicates();
    }

    // ── 抓取 ─────────────────────────────────────────────────────

    /**
     * 真的调一次 {@code notify(...)}，把 M12 传给 M20 的变量名抓下来。
     *
     * @return M12 实际产出的变量名集合
     */
    @SuppressWarnings("unchecked")
    private static Set<String> variablesProducedByNotifier() {
        NotificationFacade facade = mock(NotificationFacade.class);
        when(facade.sendByEvent(anyLong(), anyString(), any(), any()))
                .thenReturn(new EventSendResult(
                        EventSendResult.Status.SENT, 1, 1, 0, List.of(1L)));

        new NotificationAlertNotifier(facade)
                .notify(rule(), alert(), AlertEventKind.FIRED, NOW);

        ArgumentCaptor<Map<String, String>> captor = ArgumentCaptor.forClass(Map.class);
        verify(facade).sendByEvent(eq(TENANT), anyString(), captor.capture(), eq(List.of("IN_APP")));
        return new LinkedHashSet<>(captor.getValue().keySet());
    }

    @SuppressWarnings("unchecked")
    private static Set<String> variablesProducedByLogNotifier() {
        NotificationFacade facade = mock(NotificationFacade.class);
        when(facade.sendByEvent(anyLong(), anyString(), any(), any()))
                .thenReturn(new EventSendResult(
                        EventSendResult.Status.SENT, 1, 1, 0, List.of(1L)));

        LogRule logRule = LogRule.restore(
                RULE_ID,
                TENANT,
                "ERROR 激增",
                10L,
                ConditionKind.KEYWORD,
                "ERROR",
                300,
                5,
                com.nexora.log.domain.model.AlertSeverity.CRITICAL,
                10,
                List.of("IN_APP"),
                true,
                0L,
                "test",
                NOW,
                "test",
                NOW);
        LogAlert logAlert = new LogAlert(TENANT, RULE_ID, 7, NOW);

        new com.nexora.log.adapter.output.alert.NotificationAlertNotifier(facade)
                .notify(logRule, logAlert, LogAlertNotifierPort.EventKind.FIRED, NOW);

        ArgumentCaptor<Map<String, String>> captor = ArgumentCaptor.forClass(Map.class);
        verify(facade).sendByEvent(eq(TENANT), anyString(), captor.capture(), eq(List.of("IN_APP")));
        return new LinkedHashSet<>(captor.getValue().keySet());
    }

    /**
     * 取出预置目录里指定前缀的模板（标题 + 正文）用到的 {@code ${name}} 占位符。
     *
     * @param codePrefix 模板码前缀（如 {@code monitor.} / {@code log.}）
     * @return 占位符名集合
     */
    private static Set<String> placeholdersInCatalog(String codePrefix) {
        Pattern placeholder = Pattern.compile("\\$\\{([a-zA-Z][a-zA-Z0-9]*)\\}");
        Set<String> names = new LinkedHashSet<>();
        for (NotificationBootstrapCatalog.TemplateSeed seed :
                NotificationBootstrapCatalog.TEMPLATES) {
            if (!seed.code().startsWith(codePrefix)) {
                continue;
            }
            Matcher matcher = placeholder.matcher(seed.title() + "\n" + seed.body());
            while (matcher.find()) {
                names.add(matcher.group(1));
            }
        }
        return names;
    }

    private static AlertRule rule() {
        return AlertRule.restore(
                RULE_ID,
                TENANT,
                "CPU 持续偏高",
                AlertSource.METRIC,
                MetricKind.CPU_USAGE,
                Comparator.GT,
                BigDecimal.valueOf(90),
                null,
                3,
                AlertSeverity.CRITICAL,
                10,
                List.of("IN_APP"),
                true,
                "test",
                NOW,
                "test",
                NOW,
                0L);
    }

    private static Alert alert() {
        Alert alert = new Alert(TENANT, RULE_ID, "server:1:cpu", NOW);
        alert.transitionTo(AlertState.PENDING, 1, NOW);
        alert.transitionTo(AlertState.FIRING, 2, NOW);
        return alert;
    }
}
