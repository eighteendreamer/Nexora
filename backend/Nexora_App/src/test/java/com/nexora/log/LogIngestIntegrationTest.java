package com.nexora.log;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.AbstractIntegrationTest;
import com.nexora.log.domain.model.LogPath;
import com.nexora.log.domain.model.LogSource;
import com.nexora.log.domain.model.SourceCursor;
import com.nexora.log.domain.model.SourceKind;
import com.nexora.log.domain.port.LogSearchPort;
import com.nexora.log.domain.repository.LogCursorRepository;
import com.nexora.log.domain.repository.LogSourceRepository;
import com.nexora.log.application.LogIngestService;
import com.nexora.server.api.CommandOrigin;
import com.nexora.server.api.CommandOutcome;
import com.nexora.server.api.ServerExecutionFacade;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * M13 采集轮（{@code LogIngestService.ingestOnce}）的集成测试 —— **桩 M10 通道 + 真 Loki**。
 *
 * <h2>⚠️⚠️ 它验证四件单测证明不了的事</h2>
 * <ol>
 *   <li><strong>D101 的 origin 真的到达 M10 门面</strong>：桩记录 `CommandOrigin` ——
 *       必须是 <strong>{@code SCHEDULER}</strong>（定时采集不写审计的整链前提）。
 *       ⚠️ 这是「验证『发布了没有』而不是『类存在』」（{@code MEMORY.md} 2.13）的同款；</li>
 *   <li><strong>复合命令真的构造了</strong>（桩记录 command —— 断言含
 *       {@code ==NEXORA:S<id>==} 与 FILE 的 {@code cursor=} 回显）；</li>
 *   <li><strong>「先推后推进」整链</strong>：读 → 推真 Loki → 游标推进；空批不动；</li>
 *   <li><strong>失败退避</strong>：rc=1 → {@code READ_FAILED}、服务器不存在 → {@code SERVER_GONE}，
 *       游标均**不动**。</li>
 * </ol>
 *
 * <h2>⚠️ 桩的替换方式</h2>
 * <p>{@code @Primary} 的 {@link ServerExecutionFacade} 桩 —— 注入图里
 * （{@code ServerExecAdapter} → 门面）解析到桩；其它一切（真 PG / 真 Loki）都是真的。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Import(LogIngestIntegrationTest.StubFacadeConfig.class)
@DisplayName("M13 采集轮（桩 M10 通道 + 真 Loki）")
class LogIngestIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT = 9_943_001L;
    private static final long SERVER = 9_943_101L;

    /**
     * 桩：可编排的「门面返回什么」，并**按服务器**记录调用。
     *
     * ⚠️ 按服务器记录而不是「最后一次」：{@code ingestOnce} 会遍历**所有租户的启用源**——
     * 测试库里若有别的服务器上的残留源，会把「最后一次调用」覆盖成别人的
     * （断言会偶发假红）。
     */
    static class StubFacade implements ServerExecutionFacade {

        final AtomicReference<Optional<CommandOutcome>> next = new AtomicReference<>(Optional.empty());

        /** 服务器 id → 该服务器上的调用记录（顺序保存）。 */
        final java.util.Map<Long, java.util.List<Call>> callsByServer =
                new java.util.concurrent.ConcurrentHashMap<>();

        /** 一次调用。 */
        record Call(String command, CommandOrigin origin) {
        }

        /** 某服务器的调用次数。 */
        int callCount(long serverId) {
            return callsByServer.getOrDefault(serverId, java.util.List.of()).size();
        }

        /** 某服务器的最后一次调用（可空）。 */
        Call lastCall(long serverId) {
            java.util.List<Call> calls = callsByServer.getOrDefault(serverId, java.util.List.of());
            return calls.isEmpty() ? null : calls.get(calls.size() - 1);
        }

        @Override
        public Optional<CommandOutcome> execute(
                long tenantId, long serverId, String command,
                java.time.Duration timeout, int maxOutputBytes, String operator,
                CommandOrigin origin) {
            callsByServer
                    .computeIfAbsent(
                            serverId, key -> new java.util.concurrent.CopyOnWriteArrayList<>())
                    .add(new Call(command, origin));
            return next.get();
        }
    }

    /** 测试配置：桩替换真门面。 */
    @TestConfiguration
    static class StubFacadeConfig {

        /** @return 桩门面 */
        @Bean
        @Primary
        StubFacade stubServerExecutionFacade() {
            return new StubFacade();
        }
    }

    @Autowired
    private StubFacade stub;

    @Autowired
    private LogIngestService ingestService;

    @Autowired
    private LogSourceRepository sourceRepository;

    @Autowired
    private LogCursorRepository cursorRepository;

    @Autowired
    private LogSearchPort searchPort;

    @Autowired
    private JdbcTemplate jdbc;

    private LogSource source;

    @BeforeEach
    void 准备源() {
        // ⚠️ 桩是**共享 bean**（同一个 Spring 上下文跨用例复用）——必须按用例重置，
        //    否则调用记录从上一个用例带过来（断言会「差一」假红；实测踩过）。
        stub.callsByServer.clear();
        stub.next.set(Optional.empty());
        // ⚠️ 每个用例一条新源（bigserial 天然隔离 —— Loki 里残留的旧行按 source_id 过滤）。
        source = sourceRepository.insert(new LogSource(
                TENANT, SERVER, "ingest-it-" + System.nanoTime(), SourceKind.FILE,
                null, new LogPath("/var/log/it.log"), null, 60, "tester", Instant.now()));
        cursorRepository.upsert(new SourceCursor(source, Instant.now()));
    }

    @AfterEach
    void 清理() {
        jdbc.update("DELETE FROM observability.log_source_cursor WHERE tenant_id = ?", TENANT);
        jdbc.update("DELETE FROM observability.log_source WHERE tenant_id = ?", TENANT);
    }

    /** 构造 FILE 节输出。 */
    private static String fileSection(long sourceId, String body, int exitCode, String cursorEcho) {
        StringBuilder out = new StringBuilder("==NEXORA:S").append(sourceId).append("==\n");
        if (!body.isEmpty()) {
            out.append(body).append('\n');
        }
        out.append("rc=").append(exitCode).append('\n');
        if (cursorEcho != null) {
            out.append("cursor=").append(cursorEcho).append('\n');
        }
        return out.toString();
    }

    /** 检索某源在最近 10 分钟的行数。 */
    private int countInLoki(long sourceId) {
        var outcome = searchPort.search(TENANT, new com.nexora.log.domain.model.LogQuery(
                null, sourceId, null, false, false,
                com.nexora.log.domain.model.QueryWindow.of(
                        Instant.now().minusSeconds(600), Instant.now(), 30, 168, Instant.now()),
                100, com.nexora.log.domain.model.SearchDirection.BACKWARD, 0));
        return outcome.page().lines().size();
    }

    @Test
    @DisplayName("⚠️⚠️ 一轮成功：SCHEDULER origin + 复合命令 + 推真 Loki + 游标推进")
    void 一轮成功() {
        stub.next.set(Optional.of(new CommandOutcome(
                0, fileSection(source.id(), "line-one\nline-two", 0, "100:7"), "", false)));

        ingestService.ingestOnce(Instant.now());

        // ① origin 是 SCHEDULER（按时间表采集不写审计 —— D101 的整链验证）
        StubFacade.Call call = stub.lastCall(SERVER);
        assertThat(call).isNotNull();
        assertThat(call.origin()).isEqualTo(CommandOrigin.SCHEDULER);
        // ② 复合命令真的构造了（含节头与 FILE 的 cursor= 回显）
        assertThat(call.command()).contains("==NEXORA:S" + source.id() + "==");
        assertThat(call.command()).contains("echo cursor=");
        // ③ 推真 Loki：能检索到两行
        assertThat(countInLoki(source.id())).isEqualTo(2);
        // ④ 游标按回显推进 + lastSuccessAt 落上
        SourceCursor cursor = cursorRepository.findBySourceId(source.id()).orElseThrow();
        assertThat(cursor.cursor()).isEqualTo("100:7");
        assertThat(cursor.lastSuccessAt()).isNotNull();
        assertThat(cursor.consecutiveFailures()).isZero();
    }

    @Test
    @DisplayName("⚠️ 空批（rc=0 无新行）：不推空批、游标按回显保持")
    void 空批不动() {
        stub.next.set(Optional.of(new CommandOutcome(
                0, fileSection(source.id(), "", 0, "100:7"), "", false)));

        ingestService.ingestOnce(Instant.now());

        assertThat(countInLoki(source.id())).isZero();
        SourceCursor cursor = cursorRepository.findBySourceId(source.id()).orElseThrow();
        assertThat(cursor.cursor()).isEqualTo("100:7");
        assertThat(cursor.consecutiveFailures()).isZero();
    }

    @Test
    @DisplayName("⚠️ 节失败（rc=1）→ READ_FAILED、游标不动")
    void 节失败() {
        stub.next.set(Optional.of(new CommandOutcome(
                0, fileSection(source.id(), "", 1, null), "", false)));

        ingestService.ingestOnce(Instant.now());

        SourceCursor cursor = cursorRepository.findBySourceId(source.id()).orElseThrow();
        assertThat(cursor.cursor()).isEmpty();
        assertThat(cursor.consecutiveFailures()).isEqualTo(1);
        assertThat(cursor.lastFailureKind()).isEqualTo("READ_FAILED");
    }

    @Test
    @DisplayName("⚠️ 服务器不存在（门面空返回）→ SERVER_GONE、游标不动")
    void 服务器不存在() {
        stub.next.set(Optional.empty());

        ingestService.ingestOnce(Instant.now());

        SourceCursor cursor = cursorRepository.findBySourceId(source.id()).orElseThrow();
        assertThat(cursor.cursor()).isEmpty();
        assertThat(cursor.lastFailureKind()).isEqualTo("SERVER_GONE");
    }

    @Test
    @DisplayName("⚠️ 退避：连续失败后下一轮【不发起调用】（桩的调用计数不增）")
    void 退避() {
        stub.next.set(Optional.of(new CommandOutcome(
                0, fileSection(source.id(), "", 1, null), "", false)));
        ingestService.ingestOnce(Instant.now());
        assertThat(stub.callCount(SERVER)).isEqualTo(1);

        ingestService.ingestOnce(Instant.now().plusSeconds(5));
        // ⚠️ interval=60s × failures=1 → 5 秒后仍在退避窗口内 → 该服务器不应再发起调用
        assertThat(stub.callCount(SERVER)).isEqualTo(1);
    }
}
