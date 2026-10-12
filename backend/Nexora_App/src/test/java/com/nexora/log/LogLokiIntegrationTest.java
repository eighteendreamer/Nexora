package com.nexora.log;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.AbstractIntegrationTest;
import com.nexora.log.adapter.output.loki.LokiHttp;
import com.nexora.log.adapter.output.loki.LokiPushAdapter;
import com.nexora.log.adapter.output.loki.LokiSearchAdapter;
import com.nexora.log.domain.model.LogLine;
import com.nexora.log.domain.model.LogQuery;
import com.nexora.log.domain.model.LogStream;
import com.nexora.log.domain.model.QueryWindow;
import com.nexora.log.domain.model.SearchDirection;
import com.nexora.log.domain.port.LogSearchPort;
import com.nexora.log.domain.service.SearchCursorCodec;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.json.JsonMapper;

/**
 * M13 × 真实 {@code nexora-loki} 的适配器集成测试（{@code 09} 用例 690–695 / 703 的适配器面）。
 *
 * <h2>⚠️ 前置：本机 {@code nexora-loki} 容器在跑（E1 起，保留运行）</h2>
 * <p>本类<strong>不用注入的 bean</strong>（它的 baseUrl 来自 Spring 配置），而是
 * <strong>手工构造适配器</strong>——这样：
 * <ul>
 *   <li>「降级」用例可以指到一个<strong>没人监听的端口</strong>（注入的 bean 做不到）；</li>
 *   <li>容器不可达时失败信息<strong>指向明确的构造</strong>（而不是一片看不懂的上下文错误）。</li>
 * </ul>
 *
 * <h2>⚠️ 它证明的三件事（单测证明不了的）</h2>
 * <ol>
 *   <li><strong>纳秒字符串真的被 Loki 接受</strong>（E1 的坑：数字 → 400）；</li>
 *   <li><strong>租户隔离在真 Loki 上成立</strong>（{@code X-Scope-OrgID} = 租户 id，E2 的平台侧复验）；</li>
 *   <li><strong>同纳秒翻页的 {@code |k} 排他真的不丢行</strong>（用例 692 —— 三轮查询合起来
 *       恰好覆盖同一纳秒的全部三行）。</li>
 * </ol>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@DisplayName("M13 × 真 Loki（push / query / 隔离 / |k 翻页 / 降级）")
class LogLokiIntegrationTest extends AbstractIntegrationTest {

    /** 本机 Loki（E1 起保留运行）。 */
    private static final String LOKI_URL = "http://127.0.0.1:3100";

    /** 隔离用例的租户。 */
    private static final long TENANT_A = 9_942_001L;

    private static final long TENANT_B = 9_942_002L;

    /** 源 id（隔离用例）。 */
    private static final long SOURCE = 9_942_101L;

    /** 另一个源（同纳秒翻页用例 —— 用独立的流避免互相干扰）。 */
    private static final long SOURCE_PAGING = 9_942_102L;

    @Autowired
    private JsonMapper jsonMapper;

    private LokiPushAdapter pushAdapter() {
        return new LokiPushAdapter(new LokiHttp(LOKI_URL), jsonMapper);
    }

    private LokiSearchAdapter searchAdapter(String url) {
        return new LokiSearchAdapter(new LokiHttp(url), jsonMapper);
    }

    /** 造一行。 */
    private static LogLine line(long sourceId, Instant ts, String content) {
        return new LogLine(ts, content, sourceId);
    }

    /** 造一个流。 */
    private static LogStream stream(long sourceId, Instant ts, List<String> contents) {
        return new LogStream(
                Map.of("server_id", "9", "source_id", String.valueOf(sourceId), "kind", "FILE"),
                contents.stream().map(content -> line(sourceId, ts, content)).toList());
    }

    /** 检索（固定方向/条数，便于聚焦断言）。 */
    private LogSearchPort.SearchOutcome search(long tenant, long sourceId, Instant from,
            Instant to, int limit, int boundarySkip) {
        LogQuery query = new LogQuery(
                null, sourceId, null, false, false,
                QueryWindow.of(from, to, 30, 168, Instant.now()),
                limit, SearchDirection.BACKWARD, boundarySkip);
        return searchAdapter(LOKI_URL).search(tenant, query);
    }

    @Test
    @DisplayName("690/703：push 真行 → query 拿回来（纳秒字符串 + 内容原样）")
    void 推送与检索闭环() {
        Instant ts = Instant.now().minusSeconds(300).truncatedTo(ChronoUnit.SECONDS);
        String content = "m13-loki-loop-" + System.nanoTime();
        pushAdapter().push(TENANT_A, List.of(stream(SOURCE, ts, List.of(content))));

        var outcome = search(TENANT_A, SOURCE,
                ts.minusSeconds(60), ts.plusSeconds(60), 10, 0);
        assertThat(outcome.degraded()).isFalse();
        assertThat(outcome.page().lines())
                .anySatisfy(found -> {
                    assertThat(found.line()).isEqualTo(content);
                    assertThat(found.timestamp()).isEqualTo(ts);
                });
    }

    @Test
    @DisplayName("⚠️ 673：租户隔离在真 Loki 上成立（B 查不到 A 的行）")
    void 租户隔离() {
        Instant ts = Instant.now().minusSeconds(300).truncatedTo(ChronoUnit.SECONDS);
        pushAdapter().push(TENANT_A, List.of(stream(
                SOURCE, ts, List.of("only-for-tenant-a-" + System.nanoTime()))));

        var outcome = search(TENANT_B, SOURCE,
                ts.minusSeconds(60), ts.plusSeconds(60), 10, 0);
        assertThat(outcome.page().lines()).isEmpty();
    }

    @Test
    @DisplayName("⚠️ 692：同纳秒三行 + limit=2 → |k 游标翻页恰好覆盖三行（不丢不重）")
    void 同纳秒翻页() {
        Instant ts = Instant.now().minusSeconds(300).truncatedTo(ChronoUnit.SECONDS);
        String tag = "same-ns-" + System.nanoTime();
        pushAdapter().push(TENANT_A, List.of(stream(
                SOURCE_PAGING, ts, List.of(tag + "-1", tag + "-2", tag + "-3"))));

        Instant from = ts.minusSeconds(60);
        Instant to = ts.plusSeconds(60);

        // 第一页：limit=2 → 拿到 2 行；nextFrom 带 |k
        var page1 = search(TENANT_A, SOURCE_PAGING, from, to, 2, 0);
        assertThat(page1.page().lines()).hasSize(2);
        assertThat(page1.page().hasMore()).isTrue();
        String nextFrom = page1.page().nextFrom();
        assertThat(nextFrom).contains("|");

        // 第二页：to = nextFrom 解码后的边界 + skip=k → 恰好拿到剩下的那一行
        SearchCursorCodec.Boundary boundary = SearchCursorCodec.decode(nextFrom);
        var page2 = search(TENANT_A, SOURCE_PAGING, from, boundary.timestamp(), 2,
                boundary.skip());
        assertThat(page2.page().lines()).hasSize(1);
        assertThat(page2.page().hasMore()).isFalse();

        // 三行合起来 = 推送的三行（不丢不重）
        var all = new java.util.ArrayList<String>();
        page1.page().lines().forEach(line -> all.add(line.line()));
        page2.page().lines().forEach(line -> all.add(line.line()));
        assertThat(all).containsExactlyInAnyOrder(tag + "-1", tag + "-2", tag + "-3");
    }

    @Test
    @DisplayName("⚠️ 695：Loki 不可达 → degraded=true + 空页（不是异常穿出）")
    void 降级() {
        var deadSearch = searchAdapter("http://127.0.0.1:9");
        LogQuery query = new LogQuery(
                null, SOURCE, null, false, false,
                QueryWindow.of(Instant.now().minusSeconds(600), Instant.now(), 30, 168,
                        Instant.now()),
                10, SearchDirection.BACKWARD, 0);
        var outcome = deadSearch.search(TENANT_A, query);
        assertThat(outcome.degraded()).isTrue();
        assertThat(outcome.page().lines()).isEmpty();
    }
}
