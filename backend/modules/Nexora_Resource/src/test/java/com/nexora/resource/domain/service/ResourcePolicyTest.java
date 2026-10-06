package com.nexora.resource.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.resource.domain.model.ApplicationKey;
import com.nexora.resource.domain.model.DiscoveryChangeType;
import com.nexora.resource.domain.model.ResourceType;
import com.nexora.resource.domain.service.DiscoveryDiffPolicy.Change;
import com.nexora.resource.domain.service.DiscoveryDiffPolicy.DiffableResource;
import com.nexora.resource.domain.service.ResourceResolvePolicy.Confidence;
import com.nexora.resource.domain.service.ResourceResolvePolicy.ProjectBrief;
import com.nexora.resource.domain.service.ResourceResolvePolicy.ResolveSuggestion;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 领域策略的单测（{@code 09-test-plan.md} 用例 81–115）。
 *
 * <h2>⚠️ 为什么这两个策略值得逐条断言</h2>
 * <table border="1">
 *   <caption>写错后的后果</caption>
 *   <tr><th>策略</th><th>写错的后果</th></tr>
 *   <tr><td>{@link ResourceResolvePolicy}</td>
 *       <td>建议指向错的项目 —— 而用户<strong>会相信它</strong>（「项目 A 的部署页里出现了项目 B 的容器」）</td></tr>
 *   <tr><td>{@link DiscoveryDiffPolicy}</td>
 *       <td>把相对时间算进判定 → <strong>每次发现都满屏假变化</strong> → 用户不再信任这个功能</td></tr>
 * </table>
 */
class ResourcePolicyTest {

    /** 一个基准项目。 */
    private static final ProjectBrief DIFY = new ProjectBrief(7L, "dify", "Dify 平台");

    @Nested
    @DisplayName("ResourceResolvePolicy：规则 1–5 逐条")
    class ResolveRulesTest {

        @Test
        @DisplayName("规则 1：应用名 == 项目 code（精确）→ HIGH")
        void 规则1() {
            Optional<ResolveSuggestion> suggestion = ResourceResolvePolicy.suggest(
                    ApplicationKey.ofCompose("dify"), List.of(), List.of(DIFY));

            assertThat(suggestion).isPresent();
            assertThat(suggestion.orElseThrow().suggestedProjectId()).isEqualTo(7L);
            assertThat(suggestion.orElseThrow().confidence()).isEqualTo(Confidence.HIGH);
            assertThat(suggestion.orElseThrow().reason()).contains("项目编码");
        }

        @Test
        @DisplayName("规则 2：应用名 == 项目 name（精确）→ HIGH")
        void 规则2() {
            // ⚠️⚠️ 本用例揭示了**规则 2 的适用面很窄**：
            //    应用名来自 Docker（容器名 / Compose 项目名），因此它**必须是合法的 Docker 名**
            //    （不含空格、不含中文）。
            //    而项目的 **name** 是给人看的（「Dify 平台」含空格）——
            //    因此规则 2 **只在「项目名本身恰好是一个合法 Docker 名」时才可能命中**。
            //
            //    实测：把 `Dify 平台` 当容器名传进来会**在 ApplicationKey 的构造器就被拒**
            //    （`DockerName` 白名单），根本走不到规则 2。
            //
            //    本用例因此用一个 **Docker 合法**的项目名（code 与 name 不同）。
            ProjectBrief project = new ProjectBrief(9L, "proj-001", "myapp");

            Optional<ResolveSuggestion> suggestion = ResourceResolvePolicy.suggest(
                    ApplicationKey.ofContainer("myapp"), List.of(), List.of(project));

            assertThat(suggestion).isPresent();
            assertThat(suggestion.orElseThrow().suggestedProjectId()).isEqualTo(9L);
            assertThat(suggestion.orElseThrow().confidence()).isEqualTo(Confidence.HIGH);
            assertThat(suggestion.orElseThrow().reason()).contains("项目名称");
        }

        @Test
        @DisplayName("规则 3：规范化后相同 → MEDIUM（且 reason 说明是规范化）")
        void 规则3() {
            Optional<ResolveSuggestion> suggestion = ResourceResolvePolicy.suggest(
                    ApplicationKey.ofCompose("Di-fy"), List.of(), List.of(DIFY));

            assertThat(suggestion).isPresent();
            assertThat(suggestion.orElseThrow().confidence()).isEqualTo(Confidence.MEDIUM);
            assertThat(suggestion.orElseThrow().reason()).contains("规范化");
        }

        @Test
        @DisplayName("规则 4：域名的**第一个标签**与项目 code 相同 → MEDIUM")
        void 规则4() {
            // ⚠️ app.example.com 的第一个标签是 **app**（不是 example）
            Optional<ResolveSuggestion> suggestion = ResourceResolvePolicy.suggest(
                    ApplicationKey.ofCompose("something-else"),
                    List.of("dify.example.com"),
                    List.of(DIFY));

            assertThat(suggestion).isPresent();
            assertThat(suggestion.orElseThrow().suggestedProjectId()).isEqualTo(7L);
            assertThat(suggestion.orElseThrow().confidence()).isEqualTo(Confidence.MEDIUM);
        }

        @Test
        @DisplayName("规则 5：推不出来 → **不产出建议**（而不是产出一条 projectId = null 的）")
        void 规则5() {
            Optional<ResolveSuggestion> suggestion = ResourceResolvePolicy.suggest(
                    ApplicationKey.ofCompose("totally-unrelated"),
                    List.of("nothing.example.com"),
                    List.of(DIFY));

            assertThat(suggestion)
                    .as("空建议比错建议好 —— 用户会把「没有建议」当成「系统认为没有」")
                    .isEmpty();
        }

        @Test
        @DisplayName("⚠️ 规则的**顺序**有意义：同时命中规则 1 与 2 时返回规则 1")
        void 规则顺序() {
            // 项目 A 的 code = "x"，项目 B 的 name = "x"
            ProjectBrief projectA = new ProjectBrief(1L, "x", "甲");
            ProjectBrief projectB = new ProjectBrief(2L, "y", "x");

            Optional<ResolveSuggestion> suggestion = ResourceResolvePolicy.suggest(
                    ApplicationKey.ofCompose("x"), List.of(), List.of(projectA, projectB));

            assertThat(suggestion.orElseThrow().suggestedProjectId())
                    .as("规则 1（匹配 code）先于规则 2（匹配 name）")
                    .isEqualTo(1L);
        }

        @Test
        @DisplayName("⚠️ 规范化**只用于规则 3**：规则 1 的「完全相同」不能被规范化渗透")
        void 规范化不渗透到精确匹配() {
            // 应用名 "dify" 与项目 code "di-fy" —— 规范化后相同，但**不是**精确相同
            ProjectBrief project = new ProjectBrief(3L, "di-fy", "别的");
            Optional<ResolveSuggestion> suggestion = ResourceResolvePolicy.suggest(
                    ApplicationKey.ofCompose("dify"), List.of(), List.of(project));

            assertThat(suggestion).isPresent();
            assertThat(suggestion.orElseThrow().confidence())
                    .as("应当走规则 3（MEDIUM），而不是规则 1（HIGH）—— 否则「完全相同」这个理由是假的")
                    .isEqualTo(Confidence.MEDIUM);
        }

        @Test
        @DisplayName("候选项目为空 → 无建议（**不是抛错**）")
        void 候选为空() {
            assertThat(ResourceResolvePolicy.suggest(
                    ApplicationKey.ofCompose("dify"), List.of(), List.of())).isEmpty();
        }
    }

    @Nested
    @DisplayName("ResourceResolvePolicy.firstLabel：通配符与正则不参与匹配")
    class FirstLabelTest {

        @Test
        @DisplayName("普通域名取第一个标签")
        void 普通域名() {
            assertThat(ResourceResolvePolicy.firstLabel("app.example.com")).isEqualTo("app");
            assertThat(ResourceResolvePolicy.firstLabel("dify")).isEqualTo("dify");
            assertThat(ResourceResolvePolicy.firstLabel("APP.example.com")).isEqualTo("app");
        }

        @Test
        @DisplayName("⚠️ 通配符 / 正则 / catch-all 返回 null —— 它们的第一个标签没有信息量")
        void 通配符与正则() {
            assertThat(ResourceResolvePolicy.firstLabel("*.example.com")).isNull();
            assertThat(ResourceResolvePolicy.firstLabel("~^www\\d+\\.")).isNull();
            assertThat(ResourceResolvePolicy.firstLabel("_")).isNull();
            assertThat(ResourceResolvePolicy.firstLabel(null)).isNull();
        }
    }

    @Nested
    @DisplayName("DiscoveryDiffPolicy")
    class DiffTest {

        /**
         * 造一个快照。
         *
         * @param key    自然键
         * @param name   展示名
         * @param state  关键字段：状态
         * @param status **人读措辞**（`Up 2 days`）—— 它<strong>不是</strong>关键字段
         * @return 快照
         */
        private DiffableResource container(String key, String name, String state, String status) {
            return new DiffableResource(key, name, Map.of("state", state, "imageRef", "app:1"));
        }

        @Test
        @DisplayName("ADDED / REMOVED 按自然键判定")
        void 增删() {
            Map<String, DiffableResource> before = Map.of("a", container("a", "web-0", "exited", "x"));
            Map<String, DiffableResource> after = Map.of("b", container("b", "web-1", "running", "y"));

            List<Change> changes = DiscoveryDiffPolicy.diff(ResourceType.CONTAINER, before, after);

            assertThat(changes).extracting(Change::changeType)
                    .containsExactlyInAnyOrder(
                            DiscoveryChangeType.ADDED, DiscoveryChangeType.REMOVED);
        }

        @Test
        @DisplayName("关键字段变了 → CHANGED，且带 from/to")
        void 关键字段变化() {
            Map<String, DiffableResource> before = Map.of("a", container("a", "web-1", "exited", "x"));
            Map<String, DiffableResource> after = Map.of("a", container("a", "web-1", "running", "y"));

            List<Change> changes = DiscoveryDiffPolicy.diff(ResourceType.CONTAINER, before, after);

            assertThat(changes).hasSize(1);
            Change change = changes.get(0);
            assertThat(change.changeType()).isEqualTo(DiscoveryChangeType.CHANGED);
            assertThat(change.changedFields()).containsKey("state");
            assertThat(change.changedFields().get("state").from()).isEqualTo("exited");
            assertThat(change.changedFields().get("state").to()).isEqualTo("running");
        }

        @Test
        @DisplayName("⚠️⚠️ 无变化时**不产出** CHANGED（关键字段相同即视为没变）")
        void 无变化不产出() {
            Map<String, DiffableResource> before = Map.of("a", container("a", "web-1", "running", "x"));
            Map<String, DiffableResource> after = Map.of("a", container("a", "web-1", "running", "y"));

            assertThat(DiscoveryDiffPolicy.diff(ResourceType.CONTAINER, before, after))
                    .as("⚠️ 两次快照的人读措辞不同（x / y），但它们**不在关键字段里**")
                    .isEmpty();
        }

        @Test
        @DisplayName("⚠️⚠️ 容器**重建**（名字相同、id 不同）→ REMOVED + ADDED，**不是** CHANGED")
        void 重建是增删不是变更() {
            // 旧容器 id=a、新容器 id=b，**名字都是 web-1**
            Map<String, DiffableResource> before = Map.of("a", container("a", "web-1", "running", "x"));
            Map<String, DiffableResource> after = Map.of("b", container("b", "web-1", "running", "y"));

            List<Change> changes = DiscoveryDiffPolicy.diff(ResourceType.CONTAINER, before, after);

            assertThat(changes).extracting(Change::changeType)
                    .as("用名字做自然键会把重建看成「没变」—— 而用户最关心的恰恰是它被重建了")
                    .containsExactlyInAnyOrder(
                            DiscoveryChangeType.ADDED, DiscoveryChangeType.REMOVED);
            assertThat(changes).noneMatch(change -> change.changeType() == DiscoveryChangeType.CHANGED);
        }

        @Test
        @DisplayName("首次发现（上轮为空）→ 全部是 ADDED")
        void 首次发现() {
            Map<String, DiffableResource> after = Map.of(
                    "a", container("a", "web-1", "running", "x"),
                    "b", container("b", "web-2", "exited", "y"));

            List<Change> changes = DiscoveryDiffPolicy.diff(ResourceType.CONTAINER, Map.of(), after);

            assertThat(changes).hasSize(2);
            assertThat(changes).allMatch(change -> change.changeType() == DiscoveryChangeType.ADDED);
        }

        @Test
        @DisplayName("本轮为空（容器全没了）→ 全部是 REMOVED")
        void 本轮为空() {
            Map<String, DiffableResource> before = Map.of("a", container("a", "web-1", "running", "x"));

            List<Change> changes = DiscoveryDiffPolicy.diff(
                    ResourceType.CONTAINER, before, Map.of());

            assertThat(changes).hasSize(1);
            assertThat(changes.get(0).changeType()).isEqualTo(DiscoveryChangeType.REMOVED);
        }

        @Test
        @DisplayName("⚠️ 只比较「本轮出现的」字段 —— 上轮有、本轮不再采集的字段不产生假变化")
        void 不再采集的字段不产生假变化() {
            DiffableResource oldOne = new DiffableResource(
                    "a", "web-1", Map.of("state", "running", "legacy", "old"));
            DiffableResource newOne = new DiffableResource(
                    "a", "web-1", Map.of("state", "running"));

            assertThat(DiscoveryDiffPolicy.diff(
                    ResourceType.CONTAINER, Map.of("a", oldOne), Map.of("a", newOne)))
                    .as("`legacy` 不再被采集 → 不应当产生「legacy 被删了」的假变化")
                    .isEmpty();
        }
    }
}
