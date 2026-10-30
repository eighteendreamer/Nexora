package com.nexora.monitor.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/**
 * {@link MonitorErrorCode} 的契约守卫（{@code 09-test-plan.md} 用例 478 / 479）。
 *
 * <h2>⚠️ 为什么需要它（这类故障全部「不报错」）</h2>
 * <ul>
 *   <li><strong>码写错</strong>（复制粘贴时把 {@code MONITOR_PROBE_INTERVAL_INVALID} 写成
 *       {@code MONITOR_PROBE_TIMEOUT_INVALID}）—— 编译通过，前端按码映射的文案**静默错位**；</li>
 *   <li><strong>状态码写错</strong>（409 写成 400）—— 编译通过，前端的分支判断
 *       （「冲突 → 提示刷新」vs「非法 → 提示改输入」）**静默走错**；</li>
 *   <li><strong>多一个 / 少一个码</strong> —— 编译通过。多的是死配置，
 *       少的会让某个失败路径没有码可用，只能临时借用别模块的（{@code MEMORY.md} 4.5 的坑）。</li>
 * </ul>
 *
 * <h2>⚠️ 与 {@code 04-api-contract.md} §四 的关系</h2>
 * <p>下表是那份文档的**逐字抄录**（顺序也一致）。两边不一致时<u>本测试红</u> ——
 * 这正是要的：改契约必须同时改这里，否则「文档说 400、实际 409」会一直没人发现。
 * ⚠️ 不要在实现里「顺手加一个码」而不回来改这张表。
 */
class MonitorErrorCodeTest {

    /**
     * 契约表（{@code 04} §四 的 20 行，**顺序与文档一致**）。
     *
     * <p>用 {@link LinkedHashMap} 是为了让失败信息按文档顺序打印 —— 排查时能直接对上行号。
     */
    private static final Map<String, HttpStatus> CONTRACT = contract();

    private static Map<String, HttpStatus> contract() {
        Map<String, HttpStatus> expected = new LinkedHashMap<>();
        // ── 探测项 ──
        expected.put("MONITOR_PROBE_NOT_FOUND", HttpStatus.NOT_FOUND);
        expected.put("MONITOR_PROBE_TARGET_INVALID", HttpStatus.BAD_REQUEST);
        expected.put("MONITOR_PROBE_INTERVAL_INVALID", HttpStatus.BAD_REQUEST);
        expected.put("MONITOR_PROBE_TIMEOUT_INVALID", HttpStatus.BAD_REQUEST);
        expected.put("MONITOR_PROBE_THRESHOLD_INVALID", HttpStatus.BAD_REQUEST);
        expected.put("MONITOR_PROBE_SERVER_REQUIRED", HttpStatus.BAD_REQUEST);
        expected.put("MONITOR_PROBE_TARGET_DUPLICATE", HttpStatus.CONFLICT);
        expected.put("MONITOR_PROBE_TARGET_BLOCKED", HttpStatus.BAD_REQUEST);
        expected.put("MONITOR_PROBE_KIND_IMMUTABLE", HttpStatus.BAD_REQUEST);
        // ── 服务器（容器端点前置）──
        expected.put("MONITOR_SERVER_NOT_FOUND", HttpStatus.NOT_FOUND);
        // ── 告警规则 ──
        expected.put("MONITOR_RULE_NOT_FOUND", HttpStatus.NOT_FOUND);
        expected.put("MONITOR_RULE_NAME_DUPLICATE", HttpStatus.CONFLICT);
        expected.put("MONITOR_RULE_SOURCE_MISMATCH", HttpStatus.BAD_REQUEST);
        expected.put("MONITOR_RULE_CHANNEL_INVALID", HttpStatus.BAD_REQUEST);
        expected.put("MONITOR_RULE_COMPARATOR_INVALID", HttpStatus.BAD_REQUEST);
        expected.put("MONITOR_SEVERITY_INVALID", HttpStatus.BAD_REQUEST);
        // ── 告警 ──
        expected.put("MONITOR_ALERT_NOT_FOUND", HttpStatus.NOT_FOUND);
        expected.put("MONITOR_ALERT_STATE_INVALID", HttpStatus.CONFLICT);
        // ── 指标查询 ──
        expected.put("MONITOR_METRIC_QUERY_INVALID", HttpStatus.BAD_REQUEST);
        // ── 通用 ──
        expected.put("MONITOR_VERSION_CONFLICT", HttpStatus.CONFLICT);
        return expected;
    }

    @Test
    @DisplayName("478 错误码**恰好**是契约里的那 20 个（「恰好」而不是「包含」）")
    void exactlyTheTwentyContractCodes() {
        // ⚠️ 「恰好」：多一个就是**死配置**（前端永远收不到它），
        //    少一个会让某条失败路径没有码可用。两者都不会报错。
        assertThat(codes())
                .as("04 §四 的错误码清单（顺序与文档一致）")
                .containsExactlyElementsOf(CONTRACT.keySet());
    }

    @Test
    @DisplayName("478 枚举名与 code() **逐字一致**（防复制粘贴改错码）")
    void enumNameMatchesCode() {
        // ⚠️ 这是最隐蔽的一种：`MONITOR_PROBE_TIMEOUT_INVALID("MONITOR_PROBE_INTERVAL_INVALID", …)`
        //    编译通过、单测各自绿，只有**前端按码映射的文案**会静默错位。
        for (MonitorErrorCode errorCode : MonitorErrorCode.values()) {
            assertThat(errorCode.code())
                    .as("%s 的 code()", errorCode.name())
                    .isEqualTo(errorCode.name());
        }
    }

    @Test
    @DisplayName("479 每个码的 HTTP 状态与 04 §四 逐条一致")
    void httpStatusMatchesContract() {
        Map<String, HttpStatus> actual = new LinkedHashMap<>();
        for (MonitorErrorCode errorCode : MonitorErrorCode.values()) {
            actual.put(errorCode.code(), errorCode.httpStatus());
        }

        // ⚠️ 用整张表比对（而不是逐条 containsEntry）：这样多出/缺少的码也会在这里被看见。
        assertThat(actual).as("码 → HTTP 状态").isEqualTo(CONTRACT);

        // 再按类归纳一次 —— 便于「状态选取原则」被读懂（400 请求不合法 / 404 不存在 / 409 冲突）
        assertThat(statuses(actual, HttpStatus.NOT_FOUND))
                .as("404 = 不存在或不属于本租户（刻意不区分）")
                .containsExactlyInAnyOrder(
                        "MONITOR_PROBE_NOT_FOUND",
                        "MONITOR_SERVER_NOT_FOUND",
                        "MONITOR_RULE_NOT_FOUND",
                        "MONITOR_ALERT_NOT_FOUND");
        assertThat(statuses(actual, HttpStatus.CONFLICT))
                .as("409 = 状态冲突（唯一约束 / 状态机 / 乐观锁）")
                .containsExactlyInAnyOrder(
                        "MONITOR_PROBE_TARGET_DUPLICATE",
                        "MONITOR_RULE_NAME_DUPLICATE",
                        "MONITOR_ALERT_STATE_INVALID",
                        "MONITOR_VERSION_CONFLICT");
    }

    @Test
    @DisplayName("⚠️ 不定义 MONITOR_CONFIRMATION_REQUIRED（复用平台的 CONFIRMATION_REQUIRED）")
    void doesNotRedefinePlatformConfirmation() {
        // ⚠️ `MEMORY.md` 4.5：同一语义只能有**一个**码。`CommandSupport.requireConfirmed`
        //    抛的是平台码；本模块再造一个会让「缺 confirmed」出现两条链路。
        assertThat(codes()).doesNotContain("MONITOR_CONFIRMATION_REQUIRED");
    }

    @Test
    @DisplayName("每个码的 message 非空（空消息会渲染成一条空白提示）")
    void messagesAreNotBlank() {
        for (MonitorErrorCode errorCode : MonitorErrorCode.values()) {
            assertThat(errorCode.message())
                    .as("%s 的 message", errorCode.code())
                    .isNotBlank();
        }
    }

    private static List<String> codes() {
        return java.util.Arrays.stream(MonitorErrorCode.values())
                .map(MonitorErrorCode::code)
                .toList();
    }

    private static List<String> statuses(Map<String, HttpStatus> actual, HttpStatus status) {
        return actual.entrySet().stream()
                .filter(entry -> entry.getValue() == status)
                .map(Map.Entry::getKey)
                .toList();
    }
}
