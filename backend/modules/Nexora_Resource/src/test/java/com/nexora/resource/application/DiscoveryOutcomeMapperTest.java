package com.nexora.resource.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.resource.adapter.output.discovery.DiscoveryOutputParser.ParsedSection;
import com.nexora.resource.domain.model.DiscoveryCommandKey;
import com.nexora.resource.domain.model.DiscoveryRunStatus;
import com.nexora.resource.domain.model.ResourceInventory;
import com.nexora.resource.domain.model.RunCommandOutcome;
import com.nexora.resource.domain.model.RunCommandOutcome.CommandStatus;
import com.nexora.resource.domain.model.RunCommandOutcome.FailureKind;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 发现结果的分类映射（{@code 09-test-plan.md} 用例 151–168）。
 *
 * <h2>⚠️⚠️ 本类覆盖的是本模块<u>最要紧的三个「不报错的分界」</u></h2>
 * <p>{@code 02-domain-model} §4.2 / §4.3 与 {@code DiscoveryOutcomeMapper} 的类注释
 * 把它们写得很清楚，而<strong>它们错了不会有任何报错</strong> ——
 * 界面只会显示一个不太对的状态，而用户据此做出**相反的操作**：
 *
 * | 分界 | 混错的后果 |
 * |---|---|
 * | **节不存在 → `SKIPPED`**（不是 `FAILED`） | 「失败」是一个**未经验证的断言** —— 命令根本没被执行过，报「失败」会让人去查一个不存在的问题 |
 * | **`UNPARSEABLE` ≠ 「真的没有资源」** | 前者要改解析器（Docker 升级了），后者是正常 —— 混在一起会让「格式不认识」被当成「这台机器很干净」 |
 * | **`SKIPPED` 的 `exitCode` 必须是 `null`** | 库层的 `ck_run_command_skipped_shape` 也拦这个 |
 *
 * <h2>⚠️⚠️ 为什么它<u>不需要 SSH 就能测</u></h2>
 * <p>{@code DiscoveryOutcomeMapper} 是<strong>纯函数</strong>：它只吃
 * 「分节结果」（{@code Map<DiscoveryCommandKey, ParsedSection>}），
 * 不碰数据库、不碰网络。
 * <p>⚠️ 因此「需要一台真实被管机器」<strong>不是</strong>跳过本组用例的理由 ——
 * 本类正是那个误解的纠正（{@code 09-test-plan} §十一 11.1 第 3 条）。
 */
class DiscoveryOutcomeMapperTest {

    /** 造一个分节结果。 */
    private static ParsedSection section(DiscoveryCommandKey key, Integer exitCode, String output) {
        return new ParsedSection(key, exitCode, output);
    }

    @Nested
    @DisplayName("⚠️ 分界一：节不存在 → SKIPPED（**不是 FAILED**）")
    class 节不存在 {

        @Test
        @DisplayName("section 为 null → SKIPPED，且 exitCode / failureKind 都是 null")
        void 节不存在是SKIPPED() {
            RunCommandOutcome outcome =
                    DiscoveryOutcomeMapper.classify(DiscoveryCommandKey.NGINX_SITES, null, null);

            assertThat(outcome.status())
                    .as("⚠️ 它**没被执行过** —— 「失败」是一个未经验证的断言")
                    .isEqualTo(CommandStatus.SKIPPED);
            assertThat(outcome.exitCode()).isNull();
            assertThat(outcome.failureKind()).isNull();
            assertThat(outcome.itemCount()).isZero();
        }

        @Test
        @DisplayName("⚠️ SKIPPED 与 FAILED 是两件事（同一节，有输出 vs 没有）")
        void SKIPPED不等于FAILED() {
            RunCommandOutcome skipped =
                    DiscoveryOutcomeMapper.classify(DiscoveryCommandKey.SERVICES, null, null);
            RunCommandOutcome failed = DiscoveryOutcomeMapper.classify(
                    DiscoveryCommandKey.SERVICES, section(DiscoveryCommandKey.SERVICES, 1, "x"), null);

            assertThat(skipped.status()).isNotEqualTo(failed.status());
            assertThat(skipped.exitCode()).isNull();
            assertThat(failed.exitCode()).isEqualTo(1);
        }

        @Test
        @DisplayName("整轮失败时 9 条全部 SKIPPED（它们确实一条都没跑）")
        void 整轮失败全部SKIPPED() {
            List<RunCommandOutcome> outcomes = DiscoveryOutcomeMapper.allSkipped();

            assertThat(outcomes).hasSize(9);
            assertThat(outcomes).allSatisfy(outcome -> {
                assertThat(outcome.status()).isEqualTo(CommandStatus.SKIPPED);
                assertThat(outcome.exitCode()).as("⚠️ 没执行过就不该有退出码").isNull();
            });
        }
    }

    @Nested
    @DisplayName("⚠️ 分界二：UNPARSEABLE ≠ 「真的没有资源」")
    class 解析不出来的分界 {

        @Test
        @DisplayName("⚠️ 退出码 0 + 输出**非空** + 解析出 0 条 → UNPARSEABLE")
        void 输出非空却解析不出() {
            RunCommandOutcome outcome = DiscoveryOutcomeMapper.classify(
                    DiscoveryCommandKey.CONTAINERS,
                    section(DiscoveryCommandKey.CONTAINERS, 0, "这不是 docker ps 的输出"), null);

            assertThat(outcome.status())
                    .as("⚠️ 要改解析器（Docker 升级了），而不是「这台机器很干净」")
                    .isEqualTo(CommandStatus.UNPARSEABLE);
            assertThat(outcome.exitCode()).isZero();
        }

        @Test
        @DisplayName("⚠️ 退出码 0 + 输出**为空** → OK + 0 条（**真的没有资源**）")
        void 输出为空是OK() {
            RunCommandOutcome outcome = DiscoveryOutcomeMapper.classify(
                    DiscoveryCommandKey.CONTAINERS,
                    section(DiscoveryCommandKey.CONTAINERS, 0, ""), null);

            assertThat(outcome.status())
                    .as("⚠️ 与上一条**必须是两个状态** —— 用户要做的事完全不同")
                    .isEqualTo(CommandStatus.OK);
            assertThat(outcome.itemCount()).isZero();
        }

        @Test
        @DisplayName("退出码 0 + 解析出条目 → OK + 正确的条目数")
        void 正常解析() {
            String row = "a".repeat(64) + "\tweb-1\tapp:1\trunning\t\t\t\t";
            RunCommandOutcome outcome = DiscoveryOutcomeMapper.classify(
                    DiscoveryCommandKey.CONTAINERS,
                    section(DiscoveryCommandKey.CONTAINERS, 0, row), null);

            assertThat(outcome.status()).isEqualTo(CommandStatus.OK);
            assertThat(outcome.itemCount()).isEqualTo(1);
        }

        @Test
        @DisplayName("⚠️ 服务 / 端口 / 进程三节按**非空行数**计（它们不落资源表）")
        void 不落库的三节按行数() {
            RunCommandOutcome services = DiscoveryCommandOutcomeMapperProbe.classify(
                    DiscoveryCommandKey.SERVICES, 0, "a\nb\n\nc\n");
            RunCommandOutcome processes = DiscoveryCommandOutcomeMapperProbe.classify(
                    DiscoveryCommandKey.PROCESSES, 0, "  1 root 0.0 0.1 init\n");

            assertThat(services.itemCount()).as("空行不计").isEqualTo(3);
            assertThat(processes.itemCount()).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("⚠️ 分界三：退出码非 0 → FAILED + failureKind")
    class 失败分类 {

        @Test
        @DisplayName("退出码 127 → NOT_INSTALLED（**最常见**：机器上没装 Docker）")
        void 退出码127是没装() {
            RunCommandOutcome outcome = DiscoveryOutcomeMapper.classify(
                    DiscoveryCommandKey.CONTAINERS,
                    section(DiscoveryCommandKey.CONTAINERS, 127, ""), null);

            assertThat(outcome.status()).isEqualTo(CommandStatus.FAILED);
            assertThat(outcome.failureKind())
                    .as("127 = command not found —— 一台没装 Docker 的机器上这是常态")
                    .isEqualTo(FailureKind.NOT_INSTALLED);
        }

        @Test
        @DisplayName("stderr 含 permission denied → PERMISSION_DENIED；含 daemon → DAEMON_NOT_RUNNING")
        void stderr分类() {
            assertThat(DiscoveryOutcomeMapper.classify(
                            DiscoveryCommandKey.LISTENING_PORTS,
                            section(DiscoveryCommandKey.LISTENING_PORTS, 1, ""),
                            "bash: /dev/tcp: Permission denied")
                    .failureKind())
                    .isEqualTo(FailureKind.PERMISSION_DENIED);

            assertThat(DiscoveryOutcomeMapper.classify(
                            DiscoveryCommandKey.CONTAINERS,
                            section(DiscoveryCommandKey.CONTAINERS, 1, ""),
                            "Cannot connect to the Docker daemon at unix:///var/run/docker.sock")
                    .failureKind())
                    .isEqualTo(FailureKind.DAEMON_NOT_RUNNING);
        }

        @Test
        @DisplayName("⚠️ 认不出的失败归 OTHER，且 stderr 摘要被带上（截断到 500）")
        void 其它失败带摘要() {
            RunCommandOutcome outcome = DiscoveryOutcomeMapper.classify(
                    DiscoveryCommandKey.NGINX_SITES,
                    section(DiscoveryCommandKey.NGINX_SITES, 1, ""),
                    "nginx: [alert] could not open error log file");

            assertThat(outcome.failureKind()).isEqualTo(FailureKind.OTHER);
            assertThat(outcome.stderrExcerpt()).contains("could not open error log file");

            RunCommandOutcome longStderr = DiscoveryOutcomeMapper.classify(
                    DiscoveryCommandKey.NGINX_SITES,
                    section(DiscoveryCommandKey.NGINX_SITES, 1, ""), "x".repeat(900));
            assertThat(longStderr.stderrExcerpt())
                    .as("与库层的 varchar(500) 同宽")
                    .hasSize(500);
        }
    }

    @Nested
    @DisplayName("轮次状态：0 成功 → FAILED，全成功 → SUCCEEDED，其余 → PARTIAL")
    class 轮次状态 {

        @Test
        @DisplayName("⚠️ 一条都没成功 → FAILED（不是 PARTIAL）")
        void 全失败是FAILED() {
            assertThat(DiscoveryOutcomeMapper.runStatusOf(0, 9)).isEqualTo(DiscoveryRunStatus.FAILED);
        }

        @Test
        @DisplayName("⚠️ PARTIAL 是**常态**（没装 Docker 的机器上 docker ps 返回 127 而 nginx -T 成功）")
        void 部分成功是PARTIAL() {
            assertThat(DiscoveryOutcomeMapper.runStatusOf(5, 4))
                    .isEqualTo(DiscoveryRunStatus.PARTIAL);
            assertThat(DiscoveryOutcomeMapper.runStatusOf(8, 1))
                    .as("1 条失败也是 PARTIAL —— 它是常态，不是异常")
                    .isEqualTo(DiscoveryRunStatus.PARTIAL);
        }

        @Test
        @DisplayName("全部成功 → SUCCEEDED")
        void 全成功是SUCCEEDED() {
            assertThat(DiscoveryOutcomeMapper.runStatusOf(9, 0))
                    .isEqualTo(DiscoveryRunStatus.SUCCEEDED);
        }
    }

    @Nested
    @DisplayName("装配清单：退出码非 0 的那一类为空（不是「解析出一半」）")
    class 装配清单 {

        @Test
        @DisplayName("⚠️ 某一节失败 → 该类的清单为空，其余类照常")
        void 失败的节不给清单() {
            Map<DiscoveryCommandKey, ParsedSection> sections = new EnumMap<>(DiscoveryCommandKey.class);
            String row = "a".repeat(64) + "\tweb-1\tapp:1\trunning\t\t\t\t";
            sections.put(DiscoveryCommandKey.CONTAINERS,
                    section(DiscoveryCommandKey.CONTAINERS, 0, row));
            // 镜像节失败（退出码 1）—— 它可能**部分**解析得出来，但不该给
            sections.put(DiscoveryCommandKey.IMAGES,
                    section(DiscoveryCommandKey.IMAGES, 1,
                            "{\"ID\":\"sha256:" + "1".repeat(64) + "\",\"Repository\":\"a/b\"}"));

            ResourceInventory inventory = DiscoveryOutcomeMapper.toInventory(sections);

            assertThat(inventory.containers()).hasSize(1);
            assertThat(inventory.images())
                    .as("⚠️ 失败的节不给清单 —— 半截数据比空更坏（差异判定会把它当「大量删除」）")
                    .isEmpty();
            assertThat(inventory.volumes()).isEmpty();
        }

        @Test
        @DisplayName("逐条判定按 DiscoveryCommandKey 的**声明顺序**（界面按它展示）")
        void 逐条顺序与枚举一致() {
            List<RunCommandOutcome> outcomes =
                    DiscoveryOutcomeMapper.classifyAll(Map.of(), null);

            assertThat(outcomes).extracting(RunCommandOutcome::key)
                    .containsExactly(DiscoveryCommandKey.values());
        }

        @Test
        @DisplayName("各类资源的数量按类型给出（事件载荷用）")
        void 数量映射() {
            Map<String, Integer> counts = DiscoveryOutcomeMapper.countOf(ResourceInventory.EMPTY);

            assertThat(counts).containsOnlyKeys(
                    "CONTAINER", "IMAGE", "VOLUME", "NETWORK", "COMPOSE", "NGINX_SITE");
            assertThat(counts.values()).allSatisfy(count -> assertThat(count).isZero());
        }
    }

    /** 便捷入口（把「退出码 + 输出」直接喂进去，避免每处都构造 {@code ParsedSection}）。 */
    private static final class DiscoveryCommandOutcomeMapperProbe {

        /**
         * 工具类，不实例化。
         */
        private DiscoveryCommandOutcomeMapperProbe() {
        }

        /**
         * 判定一节。
         *
         * @param key      命令键
         * @param exitCode 退出码
         * @param output   输出
         * @return 命令结果
         */
        static RunCommandOutcome classify(DiscoveryCommandKey key, int exitCode, String output) {
            return DiscoveryOutcomeMapper.classify(key, section(key, exitCode, output), null);
        }
    }
}
