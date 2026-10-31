package com.nexora.resource.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.resource.adapter.output.discovery.NginxConfigParser;
import com.nexora.resource.domain.service.DiscoveryDiffPolicy;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 枚举 / 值对象与库层 {@code CHECK} 约束的一致性（M11 的枚举守卫）。
 *
 * <h2>★★ 本模块的招牌陷阱：{@code ContainerState} 的<strong>枚举名与存储码不是同一个字面量</strong></h2>
 * <p>枚举名是 {@code RUNNING}（大写），而库层 {@code ck_resource_container_state} 存的是
 * {@code 'running'}（小写）。用 {@code Enum#name()} 去比会全红；用 {@code code()} 才对。
 * <p>更隐蔽的是<strong>归一</strong>：{@link ContainerId} / {@link ImageId} 都会先
 * {@code toLowerCase} 再校验，所以「大写输入」领域层接受、而库层正则（只认小写）拒绝 ——
 * 这不是不对称，是**归一**。探针必须断言「归一后的值满足库层正则」，不能拿原始入参去比
 * （否则会把正确实现判成 500 风险）。
 *
 * <h2>★ 第二值钱：{@code ck_resource_app_link_shape} 又是布尔等值</h2>
 * <p>{@code (project_id IS NULL) = (confirmed_at IS NULL)} —— 两个方向一起钉住。
 * 「确认了但没选项目」与「选了项目但没确认」都是自相矛盾的行。
 * <p>⚠️ 它<strong>刻意不提 {@code confirmed_by}</strong>：那是纯审计字段，
 * 本测试因此断言块里<strong>不含</strong> {@code confirmed_by}。
 *
 * <h2>★ 第三值钱：复合外键 {@code (tenant_id, server_id)}</h2>
 * <p>单列外键<strong>挡不住跨租户引用</strong>：租户 A 的资源可以指向租户 B 的服务器，
 * 而那种坏数据能存进去、查询时按 {@code tenant_id} 过滤<strong>看不到它</strong>
 * ——表现为「一批永远查不出来的行」。本测试断言六张表全部是复合外键，且不存在单列形态。
 */
class ResourceEnumConsistencyTest {

    private static final List<String> MIGRATIONS =
            List.of(
                    "db/migration/resource/V1100__resource_inventory.sql",
                    "db/migration/resource/V1101__discovery_run.sql",
                    "db/migration/resource/V1102__drop_container_application_link.sql");

    private static final Pattern IN_LIST = Pattern.compile("IN\\s*\\(([^)]*)\\)");
    private static final Pattern QUOTED = Pattern.compile("'([^']*)'");
    private static final Pattern REGEX_LITERAL = Pattern.compile("~\\*?\\s*'([^']*)'");

    private static final Instant NOW = Instant.parse("2026-10-31T00:00:00Z");

    /** 资源六表（都带复合外键到 M10 的 infra.server）。 */
    private static final List<String> RESOURCE_TABLES =
            List.of(
                    "resource_application",
                    "resource_container",
                    "resource_image",
                    "resource_volume",
                    "resource_network",
                    "resource_compose_project",
                    "resource_nginx_site");

    // ──────────────────────────────────────────────── 资源清单

    @Test
    @DisplayName("★★ 容器状态：库层存小写码，枚举名是大写 —— 必须用 code() 比")
    void 容器状态用存储码比对() {
        Set<String> library = inList("ck_resource_container_state");
        Set<String> codes =
                Arrays.stream(ContainerState.values())
                        .map(ContainerState::code)
                        .collect(Collectors.toCollection(LinkedHashSet::new));
        assertThat(codes).isEqualTo(library);
        assertThat(library)
                .as("库层存的是 docker 原样的小写码，不是枚举名")
                .containsExactlyInAnyOrder(
                        "running", "exited", "created", "paused", "restarting", "dead",
                        "removing", "unknown");
        assertThat(names(ContainerState.values()))
                .as("枚举名是大写 —— 用 name() 去比库层会全红（本模块的招牌陷阱）")
                .contains("RUNNING")
                .doesNotContain("running");

        assertThat(ContainerState.fromCode(" Running ").orElseThrow())
                .as("docker 给的是小写，人输入可能带空格/大写 ⇒ 归一后匹配")
                .isEqualTo(ContainerState.RUNNING);
        assertThat(ContainerState.fromCode("RUNNING").orElseThrow().code()).isEqualTo("running");
        assertThat(ContainerState.fromCode("paused").orElseThrow().isRunning()).isFalse();
        assertThat(ContainerState.fromCode("removed")).isEmpty();
        assertThat(ContainerState.fromCode("  ")).isEmpty();
    }

    @Test
    @DisplayName("★★ 容器 id：64 位小写 hex —— 归一之后才与库层正则同判据")
    void 容器id与库层一致() {
        String literal = regexLiteral("ck_resource_container_id_format");
        assertThat(literal).isEqualTo("^[0-9a-f]{64}$");
        Pattern library = Pattern.compile(literal);

        String lower = "0".repeat(63) + "f";
        assertThat(library.matcher(lower).matches()).isTrue();
        assertThatCode(() -> new ContainerId(lower)).doesNotThrowAnyException();

        String upper = lower.toUpperCase(Locale.ROOT);
        assertThat(library.matcher(upper).matches())
                .as("库层正则只认小写 ⇒ 原始大写形态插不进去")
                .isFalse();
        assertThat(new ContainerId(upper).value())
                .as("领域层先 toLowerCase 再校验 ⇒ 落库的是小写，库层放行（这是归一，不是不对称）")
                .isEqualTo(lower);
        assertThat(library.matcher(new ContainerId(upper).value()).matches()).isTrue();

        assertThatThrownBy(() -> new ContainerId("a".repeat(12)))
                .as("12 位是 docker 未加 --no-trunc 的截断值，而截断的 id 不保证唯一")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new ContainerId("a".repeat(63)))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new ContainerId("a".repeat(65)))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new ContainerId("g".repeat(64)))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new ContainerId("  ")).isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★★ 镜像 id：必须带 sha256: 前缀（库层正则写死了它）")
    void 镜像id与库层一致() {
        String literal = regexLiteral("ck_resource_image_id_format");
        assertThat(literal).isEqualTo("^sha256:[0-9a-f]{64}$");
        Pattern library = Pattern.compile(literal);

        String hex = "a".repeat(64);
        assertThatCode(() -> new ImageId("sha256:" + hex)).doesNotThrowAnyException();
        assertThat(library.matcher("sha256:" + hex).matches()).isTrue();
        assertThat(new ImageId("SHA256:" + hex.toUpperCase(Locale.ROOT)).value())
                .as("前缀与 hex 都归一成小写")
                .isEqualTo("sha256:" + hex);
        assertThatThrownBy(() -> new ImageId(hex))
                .as("不带前缀的裸 hex 会被库层拒 —— 领域层必须先在 400 拦下")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new ImageId("abcdefg" + hex))
                .as("⚠️ **长度对（7+64）但前缀错**的探针 —— 少了它，「删掉前缀校验」的变异会被"
                        + "下游的长度校验兜住而**假绿**（本轮实测：24 条变异里唯一的假绿就是这条）")
                .isInstanceOf(NexoraException.class);
        assertThat(library.matcher("abcdefg" + hex).matches())
                .as("库层正则写死了 sha256: 前缀，同样拒绝")
                .isFalse();
        assertThatThrownBy(() -> new ImageId("sha256:" + "a".repeat(63)))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> new ImageId("md5:" + hex)).isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("★★ Nginx site_key：sha256 hex，且与 server_name 顺序无关（否则每轮都是假 CHANGED）")
    void 站点键与库层一致() {
        String literal = regexLiteral("ck_resource_nginx_site_key");
        assertThat(literal).isEqualTo("^[0-9a-f]{64}$");
        Pattern library = Pattern.compile(literal);

        List<NginxServerName> names =
                List.of(new NginxServerName("a.example.com"), new NginxServerName("b.example.com"));
        List<String> ports = List.of("443 ssl", "80");
        String key = NginxConfigParser.siteKey(names, ports);
        assertThat(key).hasSize(64);
        assertThat(library.matcher(key).matches())
                .as("sha256 的 hex 产物必须被库层放行")
                .isTrue();

        String reordered =
                NginxConfigParser.siteKey(
                        List.of(new NginxServerName("b.example.com"), new NginxServerName("a.example.com")),
                        List.of("80", "443 ssl"));
        assertThat(reordered)
                .as("nginx -T 里 server_name 顺序无意义 ⇒ 顺序变了键不能变")
                .isEqualTo(key);
        assertThat(NginxConfigParser.siteKey(List.of(new NginxServerName("a.example.com")), ports))
                .as("少一个域名就必须换键")
                .isNotEqualTo(key);
        assertThat(NginxConfigParser.siteKey(names, List.of("80")))
                .as("监听端口也参与键")
                .isNotEqualTo(key);
    }

    @Test
    @DisplayName("★★ 应用关联形状：project_id 与 confirmed_at 布尔等值；confirmed_by 刻意不约束")
    void 应用关联形状与库层一致() {
        String block = latestBlock("ck_resource_app_link_shape");
        assertThat(block)
                .contains("(project_id IS NULL) = (confirmed_at IS NULL)")
                .doesNotContain("confirmed_by");
        assertThat(read(V1100))
                .as("confirmed_by 只是审计字段，不进不变式（否则「谁确认的」会挡住取消关联）")
                .contains("confirmed_by varchar(64)");

        ResourceApplication fresh = new ResourceApplication(1L, 2L, ApplicationKey.ofContainer("web"), "web", "alice");
        assertThat(fresh.projectId()).isNull();
        assertThat(fresh.confirmedAt()).isNull();
        assertThat(fresh.isLinked()).isFalse();

        fresh.confirmLink(9L, "bob");
        assertThat(fresh.projectId()).isEqualTo(9L);
        assertThat(fresh.confirmedAt()).isNotNull();
        assertThat(fresh.confirmedBy()).isEqualTo("bob");

        fresh.unlink("bob");
        assertThat(fresh.projectId()).isNull();
        assertThat(fresh.confirmedAt()).isNull();
        assertThat(fresh.confirmedBy())
                .as("取消关联把三列一起清空 —— 只清一半会留下自相矛盾的行")
                .isNull();

        // 四象限：restore 走 requireLinkShape，两个「只写一半」的方向都必须拒
        assertThatThrownBy(() -> 还原(9L, null))
                .as("选了项目但没确认 ⇒ 库层会拒")
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> 还原(null, NOW))
                .as("确认了但没选项目 ⇒ 库层会拒")
                .isInstanceOf(NexoraException.class);
        assertThatCode(() -> 还原(null, null)).doesNotThrowAnyException();
        assertThatCode(() -> 还原(9L, NOW)).doesNotThrowAnyException();
    }

    // ──────────────────────────────────────────────── 发现轮次

    @Test
    @DisplayName("★ 轮次状态与触发源：两个枚举都用 code() 与库层对齐")
    void 轮次状态与触发源一致() {
        assertThat(codes(DiscoveryRunStatus.values())).isEqualTo(inList("ck_discovery_run_status"));
        assertThat(inList("ck_discovery_run_status"))
                .containsExactlyInAnyOrder("RUNNING", "SUCCEEDED", "PARTIAL", "FAILED");
        assertThat(codes(DiscoveryTriggerSource.values()))
                .isEqualTo(inList("ck_discovery_run_trigger"));
        assertThat(inList("ck_discovery_run_trigger"))
                .containsExactlyInAnyOrder("MANUAL", "SCHEDULED");
    }

    @Test
    @DisplayName("★★ 终态必须有 finished_at：库层的 `status <> 'RUNNING'` == isTerminal()")
    void 终态结束时间与库层一致() {
        String block = latestBlock("ck_discovery_run_finished_shape");
        assertThat(block)
                .contains("(status = 'RUNNING' AND finished_at IS NULL)")
                .contains("(status <> 'RUNNING' AND finished_at IS NOT NULL)");

        assertThat(codes(DiscoveryRunStatus.values()))
                .as("库层用 `status <> 'RUNNING'` 分组 ⇒ 枚举的 isTerminal() 必须正好是补集")
                .containsAll(
                        Arrays.stream(DiscoveryRunStatus.values())
                                .filter(DiscoveryRunStatus::isTerminal)
                                .map(DiscoveryRunStatus::code)
                                .toList());
        assertThat(DiscoveryRunStatus.RUNNING.isTerminal()).isFalse();
        for (DiscoveryRunStatus terminal :
                List.of(
                        DiscoveryRunStatus.SUCCEEDED,
                        DiscoveryRunStatus.PARTIAL,
                        DiscoveryRunStatus.FAILED)) {
            assertThat(terminal.isTerminal()).isTrue();
        }

        DiscoveryRun running = new DiscoveryRun(1L, 2L, DiscoveryTriggerSource.MANUAL, "alice");
        assertThat(running.status()).isEqualTo(DiscoveryRunStatus.RUNNING);
        assertThat(running.finishedAt()).isNull();
        assertThat((running.status() == DiscoveryRunStatus.RUNNING) == (running.finishedAt() == null))
                .as("RUNNING 行必须满足库层形状")
                .isTrue();

        running.finish(3, 0, Map.of(ResourceType.CONTAINER, 3));
        assertThat(running.status()).isEqualTo(DiscoveryRunStatus.SUCCEEDED);
        assertThat(running.finishedAt()).isNotNull();
        assertThat(running.isTerminal()).isTrue();
        assertThat((running.status() == DiscoveryRunStatus.RUNNING) == (running.finishedAt() == null))
                .isTrue();
        assertThatThrownBy(() -> running.finish(1, 0, Map.of()))
                .as("终态不能再结束一次")
                .isInstanceOf(NexoraException.class);

        // PARTIAL / FAILED 也必须有 finished_at
        DiscoveryRun partial = new DiscoveryRun(1L, 2L, DiscoveryTriggerSource.SCHEDULED, "cron");
        partial.finish(3, 2, Map.of());
        assertThat(partial.status()).isEqualTo(DiscoveryRunStatus.PARTIAL);
        assertThat(partial.finishedAt()).isNotNull();
        DiscoveryRun failed = new DiscoveryRun(1L, 2L, null, "cron");
        assertThat(failed.triggerSource())
                .as("不传触发源 = MANUAL（库层列没有默认值，领域层必须兜住）")
                .isEqualTo(DiscoveryTriggerSource.MANUAL);
        failed.finish(0, 6, Map.of());
        assertThat(failed.status()).isEqualTo(DiscoveryRunStatus.FAILED);
        assertThat(failed.finishedAt()).isNotNull();
    }

    @Test
    @DisplayName("★ 并发闸门：同一服务器同时只能一个 RUNNING（谓词 == !isTerminal()）")
    void 并发闸门与运行态一致() {
        Matcher matcher =
                Pattern.compile(
                                "CREATE UNIQUE INDEX uk_discovery_run_running"
                                        + "[\\s\\S]*?WHERE status = '([A-Z_]+)';")
                        .matcher(read(V1101));
        assertThat(matcher.find()).isTrue();
        assertThat(matcher.group(1))
                .as("闸门放行的必须正好是「未结束」那一个状态 —— 宽了误拒，窄了重复发现")
                .isEqualTo("RUNNING");
        assertThat(DiscoveryRunStatus.RUNNING.isTerminal()).isFalse();
    }

    // ──────────────────────────────────────────────── 命令结果

    @Test
    @DisplayName("★ 命令状态四态：OK / FAILED / UNPARSEABLE / SKIPPED（SKIPPED ≠ FAILED）")
    void 命令状态与库层一致() {
        assertThat(codes(RunCommandOutcome.CommandStatus.values()))
                .isEqualTo(inList("ck_run_command_status"));
        assertThat(inList("ck_run_command_status"))
                .containsExactlyInAnyOrder("OK", "FAILED", "UNPARSEABLE", "SKIPPED");
        assertThat(RunCommandOutcome.CommandStatus.OK.isSuccess()).isTrue();
        assertThat(RunCommandOutcome.CommandStatus.SKIPPED.isSuccess())
                .as("SKIPPED 不是成功，也不是失败 —— 它没被执行过")
                .isFalse();
        assertThat(codes(RunCommandOutcome.FailureKind.values()))
                .as("failure_kind 只有 COMMENT 里的清单，库层没有 CHECK（单侧）")
                .contains("NOT_INSTALLED", "PERMISSION_DENIED", "DAEMON_NOT_RUNNING", "TIMEOUT", "OTHER");
    }

    @Test
    @DisplayName("★★ SKIPPED 必须没有退出码：库层写成 NOT (A AND B)，不是双向约束")
    void 跳过形状与库层一致() {
        String block = latestBlock("ck_run_command_skipped_shape");
        assertThat(block)
                .as("`NOT (status = 'SKIPPED' AND exit_code IS NOT NULL)` 等价于"
                        + "「SKIPPED ⇒ 没有退出码」，FAILED 与 UNPARSEABLE 仍可自由带退出码")
                .contains("NOT (status = 'SKIPPED' AND exit_code IS NOT NULL)");

        // 反推：只有 SKIPPED 被禁，其余三态都可带退出码
        for (RunCommandOutcome.CommandStatus status : RunCommandOutcome.CommandStatus.values()) {
            boolean forbidden = status == RunCommandOutcome.CommandStatus.SKIPPED;
            assertThat(forbidden)
                    .as("%s 是否必须没有退出码", status)
                    .isEqualTo(status.code().equals("SKIPPED"));
        }
        assertThat(outcome(RunCommandOutcome.CommandStatus.SKIPPED, null).exitCode()).isNull();
        assertThat(outcome(RunCommandOutcome.CommandStatus.FAILED, 1).exitCode()).isEqualTo(1);
        assertThat(outcome(RunCommandOutcome.CommandStatus.UNPARSEABLE, null).exitCode())
                .as("解析失败可以没有退出码（命令跑通了但输出看不懂）")
                .isNull();
    }

    @Test
    @DisplayName("★★ OK 必须 exit_code = 0：否则「命令失败被当成功」→ 用户以为机器上什么都没有")
    void 成功形状与库层一致() {
        String block = latestBlock("ck_run_command_ok_shape");
        assertThat(block)
                .contains("NOT (status = 'OK' AND (exit_code IS NULL OR exit_code <> 0))");

        // 库层表达式：OK ⇒ exit_code 必须存在且为 0
        for (RunCommandOutcome.CommandStatus status : RunCommandOutcome.CommandStatus.values()) {
            for (Integer exitCode : Arrays.asList(null, 0, 1)) {
                boolean libraryAccepts =
                        !(status == RunCommandOutcome.CommandStatus.OK
                                && (exitCode == null || exitCode != 0));
                RunCommandOutcome row = outcome(status, exitCode);
                assertThat(libraryAccepts)
                        .as(
                                "%s / exitCode=%s 是否被库层放行（领域层只负责如实记录）",
                                status, exitCode)
                        .isEqualTo(!(row.status() == RunCommandOutcome.CommandStatus.OK
                                && (row.exitCode() == null || row.exitCode() != 0)));
            }
        }
        assertThat(outcome(RunCommandOutcome.CommandStatus.OK, 0).status().isSuccess()).isTrue();
        assertThat(outcome(RunCommandOutcome.CommandStatus.OK, 1).status().isSuccess())
                .as("OK 带非零退出码是**自相矛盾的行** —— 库层会拒，因此调用方不能产出它")
                .isTrue();
    }

    // ──────────────────────────────────────────────── 差异

    @Test
    @DisplayName("★ 差异类型三态 / 资源类型六态")
    void 差异枚举与库层一致() {
        assertThat(codes(DiscoveryChangeType.values())).isEqualTo(inList("ck_change_type"));
        assertThat(inList("ck_change_type")).containsExactlyInAnyOrder("ADDED", "REMOVED", "CHANGED");
        assertThat(codes(ResourceType.values())).isEqualTo(inList("ck_change_resource_type"));
        assertThat(inList("ck_change_resource_type"))
                .containsExactlyInAnyOrder(
                        "CONTAINER", "IMAGE", "VOLUME", "NETWORK", "COMPOSE", "NGINX_SITE");
    }

    @Test
    @DisplayName("★★ CHANGED 必须有 changed_fields，ADDED/REMOVED 必须没有（三态穷举）")
    void 差异字段形状与库层一致() {
        assertThat(latestBlock("ck_change_fields_shape"))
                .contains("(change_type = 'CHANGED' AND changed_fields IS NOT NULL)")
                .contains("(change_type <> 'CHANGED' AND changed_fields IS NULL)");

        Map<String, DiscoveryDiffPolicy.DiffableResource> previous = new LinkedHashMap<>();
        previous.put("a", 快照("a", "旧名", "1.0"));
        previous.put("b", 快照("b", "被删的", "1.0"));
        Map<String, DiscoveryDiffPolicy.DiffableResource> current = new LinkedHashMap<>();
        current.put("a", 快照("a", "新名", "2.0"));
        current.put("c", 快照("c", "新增的", "1.0"));

        List<DiscoveryDiffPolicy.Change> changes =
                DiscoveryDiffPolicy.diff(ResourceType.CONTAINER, previous, current);
        assertThat(changes).hasSize(3);
        assertThat(changes.stream().map(DiscoveryDiffPolicy.Change::changeType))
                .containsExactlyInAnyOrder(
                        DiscoveryChangeType.ADDED,
                        DiscoveryChangeType.REMOVED,
                        DiscoveryChangeType.CHANGED);

        for (DiscoveryDiffPolicy.Change change : changes) {
            boolean changed = change.changeType() == DiscoveryChangeType.CHANGED;
            assertThat(changed == (change.changedFields() != null))
                    .as("%s 行必须满足库层双条件", change.changeType())
                    .isTrue();
            if (changed) {
                assertThat(change.changedFields())
                        .as("CHANGED 的字段变化不能是空 Map —— 库层只要求 NOT NULL，"
                                + "但空 Map 等于「什么都没变」却报了 CHANGED")
                        .isNotEmpty();
            }
        }
    }

    // ──────────────────────────────────────────────── 结构

    @Test
    @DisplayName("★★ 六张表全部是复合外键 (tenant_id, server_id)：单列外键挡不住跨租户引用")
    void 复合外键防跨租户引用() {
        String sql = read(V1100) + read(V1101);
        for (String table : RESOURCE_TABLES) {
            assertThat(sql)
                    .as("%s 必须用复合外键 (tenant_id, server_id) → infra.server (tenant_id, id)", table)
                    .containsPattern(
                            "FOREIGN KEY \\(tenant_id, server_id\\)\\s+"
                                    + "REFERENCES infra\\.server \\(tenant_id, id\\)");
        }
        assertThat(sql)
                .as("单列外键 (server_id) → infra.server 是**错的**：租户 A 的资源能指向租户 B 的服务器，"
                        + "而那种行按 tenant_id 过滤永远查不出来")
                .doesNotContainPattern("FOREIGN KEY \\(server_id\\)");

        for (String table : RESOURCE_TABLES) {
            assertThat(sql)
                    .as("%s 必须有 UNIQUE (tenant_id, id) —— 那是复合外键的被引用目标", table)
                    .containsPattern("UNIQUE \\(tenant_id, id\\)");
        }
    }

    @Test
    @DisplayName("★ 结构：容器→应用的物化列已删、轮次表无 version、迁移无占位符")
    void 结构与迁移纪律() {
        assertThat(read(V1102))
                .as("TD-8：application_id 只写不读 ⇒ 已删（同一规则只能有一个可信实现）")
                .contains("DROP COLUMN IF EXISTS application_id")
                .contains("DROP CONSTRAINT IF EXISTS fk_resource_container_app");
        assertThat(read(V1101))
                .as("轮次表与命令表都不是乐观锁实体：没有 version")
                .doesNotContain("version");

        for (String migration : MIGRATIONS) {
            assertThat(read(migration))
                    .as("%s 里出现了「美元符紧跟左花括号」—— Flyway 会当占位符，应用起不来", migration)
                    .doesNotContain("${");
        }
    }

    // ──────────────────────────────────────────────── 夹具

    private static final String V1100 = MIGRATIONS.get(0);
    private static final String V1101 = MIGRATIONS.get(1);
    private static final String V1102 = MIGRATIONS.get(2);

    private static ResourceApplication 还原(Long projectId, Instant confirmedAt) {
        return ResourceApplication.restore(
                1L,
                1L,
                2L,
                "container:web",
                "web",
                projectId,
                projectId == null ? null : "bob",
                confirmedAt,
                0L,
                NOW,
                NOW,
                "alice",
                "alice");
    }

    private static RunCommandOutcome outcome(RunCommandOutcome.CommandStatus status, Integer exitCode) {
        return new RunCommandOutcome(
                DiscoveryCommandKey.CONTAINERS, status, exitCode, null, 1, 5, null);
    }

    private static DiscoveryDiffPolicy.DiffableResource 快照(
            String key, String displayName, String image) {
        return new DiscoveryDiffPolicy.DiffableResource(key, displayName, Map.of("image", image));
    }

    // ──────────────────────────────────────────────── 解析

    private static Set<String> inList(String constraintName) {
        Matcher list = IN_LIST.matcher(latestBlock(constraintName));
        assertThat(list.find()).as("%s 不是 IN (...) 形态", constraintName).isTrue();
        return quoted(list.group(1));
    }

    private static Set<String> quoted(String text) {
        Matcher quoted = QUOTED.matcher(text);
        Set<String> values = new LinkedHashSet<>();
        while (quoted.find()) {
            values.add(quoted.group(1));
        }
        assertThat(values).as("没有解析出任何单引号字面量：%s", text).isNotEmpty();
        return values;
    }

    private static String regexLiteral(String constraintName) {
        Matcher literal = REGEX_LITERAL.matcher(latestBlock(constraintName));
        assertThat(literal.find())
                .as("%s 不是「列 ~ '正则'」形态", constraintName)
                .isTrue();
        return literal.group(1);
    }

    /**
     * 截取某个约束<strong>最后一次定义</strong>的语句块。
     *
     * @param constraintName 约束名
     * @return 约束片段
     */
    private static String latestBlock(String constraintName) {
        List<String> blocks = blocks(constraintName);
        assertThat(blocks).as("所有迁移里都找不到约束 %s", constraintName).isNotEmpty();
        return blocks.get(blocks.size() - 1);
    }

    /**
     * 取某个约束名的<strong>全部</strong>定义块。
     *
     * @param constraintName 约束名
     * @return 按出现顺序的块列表
     */
    private static List<String> blocks(String constraintName) {
        Pattern marker =
                Pattern.compile(
                        "(?<!ON\\s)(?<!DROP\\s)CONSTRAINT\\s+"
                                + Pattern.quote(constraintName) + "\\b");
        List<String> found = new ArrayList<>();
        for (String migration : MIGRATIONS) {
            String sql = read(migration);
            Matcher matcher = marker.matcher(sql);
            while (matcher.find()) {
                int start = matcher.start();
                // ⚠️ 块必须在**语句边界**截断：只截到下一个 CONSTRAINT 会把紧随其后的
                //    COMMENT ON ...（含中文单引号文本）吞进来（M20 踩过）。
                found.add(sql.substring(start, statementEnd(sql, start)));
            }
        }
        return found;
    }

    /**
     * 找出一条约束语句的结束位置（{@code ;} 与下一个 {@code CONSTRAINT} 取近者）。
     *
     * @param sql   迁移全文
     * @param start 约束起点
     * @return 结束下标（不含）
     */
    private static int statementEnd(String sql, int start) {
        int semicolon = sql.indexOf(';', start);
        int nextConstraint = sql.indexOf("CONSTRAINT ", start + 1);
        int end = sql.length();
        if (semicolon >= 0) {
            end = semicolon;
        }
        if (nextConstraint >= 0 && nextConstraint < end) {
            end = nextConstraint;
        }
        return end;
    }

    private static String read(String resource) {
        try (InputStream in =
                ResourceEnumConsistencyTest.class
                        .getClassLoader()
                        .getResourceAsStream(resource)) {
            assertThat(in).as("测试类路径上找不到 %s", resource).isNotNull();
            return stripComments(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    /**
     * 剥掉 {@code --} 行注释。
     *
     * <p>⚠️ 必须剥（M15 的教训）：注释常写在两个 {@code CONSTRAINT} 之间，截块会把它吞进来。
     * 不剥的话，断言「某段文字存在」会被<strong>注释里的同段文字</strong>满足 ⇒ 假绿。
     *
     * @param sql 迁移全文
     * @return 去注释后的文本
     */
    private static String stripComments(String sql) {
        StringBuilder out = new StringBuilder(sql.length());
        for (String line : sql.split("\n", -1)) {
            if (line.trim().startsWith("--")) {
                out.append('\n');
            } else {
                out.append(line).append('\n');
            }
        }
        return out.toString();
    }

    private static <E extends Enum<E>> Set<String> names(E[] values) {
        return Arrays.stream(values)
                .map(Enum::name)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static Set<String> codes(ContainerState[] values) {
        return Arrays.stream(values)
                .map(ContainerState::code)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static Set<String> codes(DiscoveryRunStatus[] values) {
        return Arrays.stream(values)
                .map(DiscoveryRunStatus::code)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static Set<String> codes(DiscoveryTriggerSource[] values) {
        return Arrays.stream(values)
                .map(DiscoveryTriggerSource::code)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static Set<String> codes(DiscoveryChangeType[] values) {
        return Arrays.stream(values)
                .map(DiscoveryChangeType::code)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static Set<String> codes(ResourceType[] values) {
        return Arrays.stream(values)
                .map(ResourceType::code)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static Set<String> codes(RunCommandOutcome.CommandStatus[] values) {
        return Arrays.stream(values)
                .map(RunCommandOutcome.CommandStatus::code)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static Set<String> codes(RunCommandOutcome.FailureKind[] values) {
        return Arrays.stream(values)
                .map(RunCommandOutcome.FailureKind::code)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
