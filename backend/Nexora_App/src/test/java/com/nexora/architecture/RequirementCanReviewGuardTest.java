package com.nexora.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * {@code 决策 D99}（`Nexora_Requirement/07-ui-pages.md` §4）的守门人：
 * <b>需求详情响应必须给出 {@code canReview}</b>，且必须由四眼原则的**唯一实现**推导。
 *
 * <h2>⚠️⚠️ 为什么需要它（这是「写下的决定没人执行」的现场）</h2>
 * <p>D99 在 `07-ui-pages.md` 里写得非常明确，且**自己就点明了缺口**：
 * <blockquote>
 * 「这是一个缺口，<b>必须补进 04 文档</b>。理由：四眼原则的判定需要「当前用户的员工 id」
 * 与「创建者的员工 id」，<b>前者前端拿不到</b>。
 * 若不补这个字段，用户会看到可点击的「批准」按钮，点了之后收到 403——
 * 而那是一个<b>看起来像 Bug 的失败</b>。」
 * </blockquote>
 * <p>而实测（2026-10-25）：**后端零实现、契约 `04` 零命中**，前端只能靠一句
 * 「当前接口未返回『我是否可以评审』的标记」的**常驻说明**兜底。
 * ⇒ 又一次「**有待办、无机制**」（与 §54 的 License 缺口同型，见 `MEMORY.md` 1.7）。
 *
 * <h2>⚠️ 为什么用「源码守卫」而不是 HTTP 集成测试</h2>
 * <p>本仓库的 HTTP 集成测试需要一个<b>绑定了员工档案的真实登录会话</b>
 * （`canReview` 依赖 `createdByEmployeeId` 与当前用户的员工 id），
 * 而本模块**目前没有这种夹具**（现有两个集成测试都是持久化层、直接调仓储）。
 * 造那套夹具的成本远大于它守的价值，且**判据仍会退化成「断言某个布尔值」**。
 * <p>而本字段的失效方式是<b>固定的三种</b>，全都能在源码层钉死：
 * <ol>
 *   <li>字段被删（有人重构 DTO 时顺手删掉「没人用」的它）；</li>
 *   <li>字段被保留但**不再由 `RequirementReviewPolicy` 推导**（有人改成恒 `true`）；</li>
 *   <li>前端**重新用「点击后 403」兜底**（`canReview` 白做了）。</li>
 * </ol>
 *
 * <h2>⚠️ 三条断言（各自独立，不互相掩盖）</h2>
 * <ol>
 *   <li>详情响应 DTO 与详情读模型**都含** {@code canReview}；</li>
 *   <li>读模型里的取值**来自 `reviewPolicy.isSelfReview(...)`**（即四眼原则的唯一实现），
 *       且**不是**硬编码常量；</li>
 *   <li>前端**用**了 `requirement.canReview`（防「后端给了、前端没用」）。</li>
 * </ol>
 */
@Tag("architecture")
class RequirementCanReviewGuardTest {

    @Test
    @DisplayName("D99：详情响应与读模型都必须含 canReview")
    void 详情含canReview字段() throws IOException {
        Path root = findRepoRoot();

        String response = read(root.resolve(
                "backend/modules/Nexora_Requirement/src/main/java/com/nexora/requirement"
                        + "/adapter/input/web/dto/RequirementDetailResponse.java"));
        String view = read(root.resolve(
                "backend/modules/Nexora_Requirement/src/main/java/com/nexora/requirement"
                        + "/application/query/RequirementDetailView.java"));

        // ⚠️ 先断言「读到的确实是那两个文件」——否则路径写错时下面两条断言会「空文件恒真」
        assertThat(response).as("详情响应源码读到了吗").contains("record RequirementDetailResponse");
        assertThat(view).as("详情读模型源码读到了吗").contains("record RequirementDetailView");

        assertThat(response).as("D99：详情响应缺 canReview 字段").contains("boolean canReview");
        assertThat(view).as("D99：详情读模型缺 canReview 字段").contains("boolean canReview");
        // 且响应必须真的把它带出去（不是只在 record 头里声明）
        assertThat(response).as("D99：响应没有把 canReview 的值传出去").contains("view.canReview()");
    }

    @Test
    @DisplayName("D99：canReview 必须由四眼原则的唯一实现推导，不能硬编码")
    void canReview由唯一实现推导() throws IOException {
        Path root = findRepoRoot();
        String service = read(root.resolve(
                "backend/modules/Nexora_Requirement/src/main/java/com/nexora/requirement"
                        + "/application/RequirementQueryService.java"));

        assertThat(service).as("查询服务源码读到了吗").contains("class RequirementQueryService");

        // ① 必须调用四眼原则的唯一实现（取反）
        assertThat(service)
                .as("D99：canReview 没有由 RequirementReviewPolicy.isSelfReview(...) 推导 —— "
                        + "另写一遍判定会让四眼原则出现两个实现")
                .contains("reviewPolicy.isSelfReview(");
        // ② 必须注入该策略（而不是自己 new 一个）
        assertThat(service).as("D99：查询服务没有注入 RequirementReviewPolicy").contains("reviewPolicy");

        // ③ 不能硬编码成常量（把「推导」退化成「恒真 / 恒假」）
        assertThat(service)
                .as("D99：canReview 被硬编码成常量 —— 创建者将看到可点的「批准」按钮")
                .doesNotContain("canReview = true")
                .doesNotContain("canReview = false")
                .doesNotContain("canReview = Boolean.TRUE")
                .doesNotContain("canReview = Boolean.FALSE");
    }

    @Test
    @DisplayName("D99：前端必须真的用 canReview 提前禁用（不许退回「点击后 403」）")
    void 前端用canReview提前禁用() throws IOException {
        Path root = findRepoRoot();
        String bar = read(root.resolve(
                "frontend/src/modules/requirement/components/RequirementActionBar.tsx"));

        assertThat(bar).as("动作栏源码读到了吗").contains("export function RequirementActionBar");
        assertThat(bar)
                .as("D99：前端没有用 requirement.canReview —— 后端给了字段却不使用，"
                        + "用户仍会看到可点的「批准」按钮")
                .contains("requirement.canReview");
    }

    /** 从测试文件位置向上找到同时含 `backend/` 与 `frontend/` 的目录（仓库根）。 */
    private static Path findRepoRoot() {
        Path dir = Path.of("").toAbsolutePath();
        for (int depth = 0; depth < 8 && dir != null; depth++) {
            if (Files.isDirectory(dir.resolve("backend"))
                    && Files.isDirectory(dir.resolve("frontend"))) {
                return dir;
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException("找不到仓库根（同时含 backend/ 与 frontend/）");
    }

    /**
     * 读源码并<b>剥掉注释行</b>（`MEMORY.md` 5.1 / `SourceGuardHygieneTest`）。
     *
     * <p>⚠️ <strong>为什么不剥会静默失效</strong>：本类的断言里有**裸标识符**
     * （如 {@code contains("reviewPolicy")}）—— 那个词<b>在 javadoc 里也会出现</b>。
     * 实测：把字段声明删掉（只留注释）后守卫<b>仍全绿</b>。
     * ⇒ 剥注释 + 用「声明形态」双保险。
     *
     * @param path 源码路径
     * @return 剥掉注释行后的内容
     * @throws IOException 读失败
     */
    private static String read(Path path) throws IOException {
        StringBuilder out = new StringBuilder();
        for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
            String trimmed = line.trim();
            if (trimmed.startsWith("*") || trimmed.startsWith("//")
                    || trimmed.startsWith("/*") || trimmed.startsWith("import ")) {
                continue;
            }
            int comment = trimmed.indexOf("//");
            if (comment >= 0) {
                trimmed = trimmed.substring(0, comment);
            }
            out.append(trimmed).append('\n');
        }
        return out.toString();
    }
}