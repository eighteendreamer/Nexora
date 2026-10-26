package com.nexora.testcase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectCode;
import com.nexora.project.domain.model.ProjectName;
import com.nexora.project.domain.repository.ProjectRepository;
import com.nexora.testcase.domain.event.TestCaseStatusChangedEvent;
import com.nexora.testcase.domain.event.TestCaseStepsReplacedEvent;
import com.nexora.testcase.domain.event.TestCaseUpdatedEvent;
import com.nexora.testcase.domain.event.TestCaseVersionCreatedEvent;
import com.nexora.testcase.domain.model.TestProject;
import com.nexora.testcase.domain.repository.TestProjectRepository;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MvcResult;

/**
 * M09 <strong>领域事件的集成测试</strong>（`09-test-plan.md`「集成：」清单块承诺的
 * {@code TestCaseEventIntegrationTest}，用例 <b>151–158 / 183–186</b>）。
 *
 * <h2>⚠️ 为什么补这一个类</h2>
 * <p>实测（2026-10-26）：`Nexora_TestCase/09-test-plan.md` 的「集成：」清单块**逐字承诺**了 5 个集成测试类，
 * 其中 {@code TestCaseEventIntegrationTest} / {@code TestCaseCrossModuleIntegrationTest}
 * **此前都不存在**（登记在 {@code OPEN-DECISIONS.md} 的 <b>O-63</b>）。
 * ⚠️ 同批补的两个（`TaskEventIntegrationTest` / `TaskDegradationIntegrationTest`）
 * **各自都抓出了一个真缺陷** —— 所以这类「承诺过却没人写」的测试**值得逐条补齐**。
 *
 * <h2>覆盖的三类</h2>
 * <ol>
 *   <li><b>153 / 152</b>：`PATCH` 改 `precondition` → 发 <b>2</b> 个（`Updated` + `VersionCreated`）；
 *       只改 `title` → 发 <b>1</b> 个 `Updated`、**不发** `VersionCreated`；</li>
 *   <li><b>155</b>：整体替换步骤且内容不同 → 发 <b>2</b> 个（`StepsReplaced` + `VersionCreated`）；</li>
 *   <li><b>158</b>：`DRAFT → ACTIVE` → <b>恰好 1 个</b> `TestCaseStatusChangedEvent`；</li>
 *   <li><b>183–186</b>：<b>反射断言</b>事件的形状与禁令（不逐个点名，新增事件也会被覆盖）。</li>
 * </ol>
 *
 * <h2>⚠️⚠️ 三条禁令（`06-event-contract.md` 的「载荷不得含正文」）</h2>
 * <p>用例 184/185 的机械检查：
 * <ul>
 *   <li><b>184</b>：事件载荷<b>不含领域类型</b>（无 `com.nexora.testcase.domain.model..`）；</li>
 *   <li><b>185</b>：字段名 ∉ {@code {description, precondition, expectedResult, snapshot, stepsContent, content}}
 *       —— ⚠️ 新值可能含测试账号密码（`TestCaseWriteSupport` 的注释逐字写了这条）；</li>
 *   <li><b>186</b>：每个事件都有 {@code occurredAt}（订阅方做幂等键要用）。</li>
 * </ul>
 * <p>⚠️ 这些是**反射断言**：不逐个点名事件类 ⇒ **将来新增的事件也会被覆盖**。
 *
 * <h2>⚠️ 为什么用 {@code @RecordApplicationEvents}</h2>
 * <p>与 `TaskEventIntegrationTest` 同一手法：它在**发布边**记录，不受 AFTER_COMMIT 时机影响。
 * ⚠️ 但它**也记录 Spring 自身的事件**（如 `PrepareTestInstanceEvent`）⇒ 必须**按包名过滤**。
 */
@RecordApplicationEvents
class TestCaseEventIntegrationTest extends AuthenticatedApiIntegrationTest {

    private static final long TENANT_ID = 9_900_401L;

    private static final long ORGANIZATION_ID = 77_000_401L;

    /** 事件载荷**禁出现的字段名**（用例 185，`06-event-contract.md` 禁令 1）。 */
    private static final Set<String> FORBIDDEN_FIELDS = Set.of(
            "description", "precondition", "expectedResult", "snapshot", "stepsContent", "content");

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private TestProjectRepository testProjectRepository;

    /** M06 项目标识（由 `save` 返回，自增）。 */
    private long m06ProjectId;

    private long testProjectId;

    /**
     * 建 M06 项目 + 测试项目 + 会话。
     *
     * @throws Exception 登录失败
     */
    @BeforeEach
    void 准备() throws Exception {
        m06ProjectId = projectRepository.save(Project.create(
                TENANT_ID, ORGANIZATION_ID,
                new ProjectCode("TEVT"), new ProjectName("用例事件集成测试项目"),
                null, null, null, null, "integration-test")).id();
        testProjectId = testProjectRepository.insert(TestProject.create(
                TENANT_ID, m06ProjectId, "事件测试项目", null, "tester", Instant.now())).id();
        建立已登录会话(TENANT_ID, "TENANT_OWNER");
    }

    // ── 一、更新事件的「发几个」────────────────────────────────────────

    @Test
    @DisplayName("⚠️ 152 只改 title → 发 **1 个** Updated、**不发** VersionCreated")
    void 只改标题只发更新事件(ApplicationEvents events) throws Exception {
        long caseId = 建用例("只改标题");
        events.clear();

        patch用例(caseId, "{\"title\":\"只改标题-新\"}");

        assertThat(events.stream(TestCaseUpdatedEvent.class).toList())
                .as("改了 title ⇒ 恰好 1 个 TestCaseUpdatedEvent")
                .hasSize(1);
        assertThat(events.stream(TestCaseVersionCreatedEvent.class).toList())
                .as("⚠️ 只改 title **不生成版本**（契约 §5.1：版本在改「正文类」字段时才建）")
                .isEmpty();
    }

    @Test
    @DisplayName("⚠️ 153 改 precondition → 发 **2 个**（Updated + VersionCreated）")
    void 改前置条件发两个事件(ApplicationEvents events) throws Exception {
        long caseId = 建用例("改前置条件");
        events.clear();

        patch用例(caseId, "{\"precondition\":\"先登录\"}");

        assertThat(events.stream(TestCaseUpdatedEvent.class).toList())
                .as("改了 precondition ⇒ 1 个 TestCaseUpdatedEvent")
                .hasSize(1);
        assertThat(events.stream(TestCaseVersionCreatedEvent.class).toList())
                .as("⚠️ 改正文类字段 ⇒ **还要**发 1 个 TestCaseVersionCreatedEvent（共 2 个）")
                .hasSize(1);
    }

    @Test
    @DisplayName("⚠️ 151 PATCH 内容**完全不变** → **不发** TestCaseUpdatedEvent（M09 已实现该判定）")
    void 内容不变不发更新事件(ApplicationEvents events) throws Exception {
        long caseId = 建用例("内容不变");
        events.clear();

        patch用例(caseId, "{\"title\":\"内容不变\"}");

        assertThat(events.stream(TestCaseUpdatedEvent.class).toList())
                .as("⚠️ 内容未变 ⇒ 零个（`TestCaseWriteSupport.updatedEvent` 已有 `changeSet.isEmpty()` 判定）"
                        + "—— 与 M08 那个「无条件发」的缺陷正好相反")
                .isEmpty();
    }

    // ── 二、步骤替换事件 ──────────────────────────────────────────────

    @Test
    @DisplayName("⚠️ 155 整体替换步骤且内容不同 → 发 **2 个**（StepsReplaced + VersionCreated）")
    void 替换步骤发两个事件(ApplicationEvents events) throws Exception {
        long caseId = 建用例("替换步骤");
        // 先给一个不同的步骤，再替换（保证「内容不同」）
        替换步骤(caseId, "[{\"action\":\"第一步\",\"expectedResult\":\"进入首页\"}]");
        events.clear();

        替换步骤(caseId, "[{\"action\":\"第一步\",\"expectedResult\":\"进入首页\"},{\"action\":\"第二步\",\"expectedResult\":\"出现列表\"}]");

        assertThat(events.stream(TestCaseStepsReplacedEvent.class).toList())
                .as("步骤内容变了 ⇒ 1 个 StepsReplaced")
                .hasSize(1);
        assertThat(events.stream(TestCaseVersionCreatedEvent.class).toList())
                .as("⚠️ 步骤变了 ⇒ **还要**发 1 个 VersionCreated（共 2 个）")
                .hasSize(1);
    }

    // ── 三、流转事件 ──────────────────────────────────────────────────

    @Test
    @DisplayName("⚠️ 158 `DRAFT → ACTIVE` → **恰好 1 个** StatusChanged（不另发 Archived）")
    void 流转发恰好一个事件(ApplicationEvents events) throws Exception {
        long caseId = 建用例("流转事件");
        替换步骤(caseId, "[{\"action\":\"step\",\"expectedResult\":\"ok\"}]");
        events.clear();

        // DRAFT → ACTIVE
        String detail = perform(get("/api/v1/test-cases/" + caseId))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        int version = ((Number) JsonPath.read(detail, "$.data.version")).intValue();
        perform(post("/api/v1/test-cases/" + caseId + "/activate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":" + version + "}"))
                .andExpect(status().isOk());

        assertThat(events.stream(TestCaseStatusChangedEvent.class).toList())
                .as("★ DRAFT→ACTIVE 恰好 1 个 StatusChanged（契约 §3.2.1）")
                .hasSize(1);
    }

    // ── 四、事件形状与三条禁令（反射断言，用例 183–186）────────────────

    @Test
    @DisplayName("⚠️ 183–186 事件形状与禁令：public / 无领域类型 / 无正文 / 有 occurredAt（**反射断言**）")
    void 事件形状与禁令(ApplicationEvents events) throws Exception {
        // ⚠️ **把「各类事件」都触发一遍**，否则反射断言只覆盖到已发生的那几种
        //    （2026-10-26 实测踩到：最初只建用例 + 替换步骤 ⇒ `Updated` 事件不在样本里，
        //     **往它的载荷里注入违禁字段也抓不到**）。
        long shapeCaseId = 建用例("事件形状");
        // ⚠️ **先给步骤**：（DRAFT→ACTIVE）要求用例有步骤，否则 400
        替换步骤(shapeCaseId, "[{\"action\":\"s\",\"expectedResult\":\"ok\"}]");
        patch用例(shapeCaseId, "{\"precondition\":\"触发 Updated + VersionCreated\"}");
        替换步骤(建用例("事件形状2"), "[{\"action\":\"s\",\"expectedResult\":\"ok\"}]");
        // 再触发一次流转（StatusChanged）
        String detail = perform(get("/api/v1/test-cases/" + shapeCaseId))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        int ver = ((Number) JsonPath.read(detail, "$.data.version")).intValue();
        perform(post("/api/v1/test-cases/" + shapeCaseId + "/activate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":" + ver + "}"))
                .andExpect(status().isOk());

        // ⚠️ **只收 M09 的领域事件**（`@RecordApplicationEvents` 也收 Spring 自身的事件）
        List<Object> all = events.stream(Object.class)
                .filter(e -> e.getClass().getPackageName()
                        .equals("com.nexora.testcase.domain.event"))
                .toList();
        assertThat(all)
                .as("一个 M09 领域事件都没发出来 —— 后面的反射断言会变成空对空")
                .isNotEmpty();

        for (Object event : all) {
            Class<?> type = event.getClass();
            // 183：都是 public
            assertThat(Modifier.isPublic(type.getModifiers()))
                    .as("183：事件类必须 public —— " + type.getSimpleName())
                    .isTrue();
            assertThat(type.isRecord())
                    .as("事件应当是 record：" + type.getSimpleName())
                    .isTrue();

            List<String> components = Arrays.stream(type.getRecordComponents())
                    .map(RecordComponent::getName)
                    .toList();

            // 186：都有 occurredAt，且非空
            assertThat(components)
                    .as("186：" + type.getSimpleName() + " 缺 occurredAt（订阅方做幂等键要用）")
                    .contains("occurredAt");
            try {
                assertThat(type.getMethod("occurredAt").invoke(event))
                        .as(type.getSimpleName() + ".occurredAt 不能为 null")
                        .isInstanceOf(Instant.class);
            } catch (ReflectiveOperationException ex) {
                throw new AssertionError(type.getSimpleName() + " 的 occurredAt 访问器调用失败", ex);
            }

            // 184：载荷不含领域类型
            for (RecordComponent component : type.getRecordComponents()) {
                assertThat(component.getType().getName())
                        .as("184：" + type.getSimpleName() + "." + component.getName()
                                + " 的类型是领域类型 —— 事件载荷不得依赖领域模型（订阅方读不到它）")
                        .doesNotStartWith("com.nexora.testcase.domain.model");
            }

            // 185：字段名不得含正文类字段
            Set<String> offending = components.stream()
                    .filter(FORBIDDEN_FIELDS::contains)
                    .collect(Collectors.toSet());
            assertThat(offending)
                    .as("185：" + type.getSimpleName() + " 的载荷含**正文类**字段 —— "
                            + "新值可能含测试账号密码（`06-event-contract.md` 禁令 1）")
                    .isEmpty();
        }
    }

    // ── 辅助 ─────────────────────────────────────────────────────────

    /**
     * 建一个用例（走 HTTP），返回用例标识。
     *
     * @param title 标题
     * @return 用例标识
     * @throws Exception 请求失败
     */
    private long 建用例(String title) throws Exception {
        MvcResult result = perform(post("/api/v1/test-projects/" + testProjectId + "/test-cases")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"" + title + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.data")).longValue();
    }

    /**
     * PATCH 用例（`version` 自动从详情读）。
     *
     * @param caseId 用例标识
     * @param body   除 version 外的字段
     * @throws Exception 请求失败
     */
    private void patch用例(long caseId, String body) throws Exception {
        int version = 读版本(caseId);
        String merged = body.substring(0, body.length() - 1) + ",\"version\":" + version + "}";
        perform(patch("/api/v1/test-cases/" + caseId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(merged))
                .andExpect(status().isOk());
    }

    /**
     * 整体替换步骤。
     *
     * @param caseId 用例标识
     * @param steps  步骤数组的 JSON
     * @throws Exception 请求失败
     */
    private void 替换步骤(long caseId, String steps) throws Exception {
        int version = 读版本(caseId);
        perform(put("/api/v1/test-cases/" + caseId + "/steps")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"steps\":" + steps + ",\"version\":" + version + "}"))
                .andExpect(status().isOk());
    }

    /**
     * 读用例当前版本号。
     *
     * @param caseId 用例标识
     * @return 版本号
     * @throws Exception 请求失败
     */
    private int 读版本(long caseId) throws Exception {
        String detail = perform(get("/api/v1/test-cases/" + caseId))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(detail, "$.data.version")).intValue();
    }
}