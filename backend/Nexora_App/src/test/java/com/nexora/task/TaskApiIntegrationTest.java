package com.nexora.task;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectCode;
import com.nexora.project.domain.model.ProjectName;
import com.nexora.project.domain.repository.ProjectRepository;
import java.math.BigDecimal;
import java.util.List;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/**
 * M08 任务接口的<strong>端到端集成测试</strong>（走 HTTP + 真实登录会话 + 真实库）。
 *
 * <p>覆盖 {@code 09-test-plan.md} §3.4 的<strong>四类必测</strong>，外加 O-25 的
 * 治理者回归与附件写入可查：
 *
 * <ol>
 *   <li><strong>写入可查</strong>（用例 131–133）：写 → <em>独立的读请求</em> →
 *       逐字段一致。写接口返回 2xx <strong>不等于</strong>数据落库了；</li>
 *   <li><strong>跨租户隔离</strong>（用例 138–140）：租户 2 查不到租户 1 的任务，
 *       返回 <strong>404 而不是空列表</strong>——空列表会泄露「这个 id 存在」；</li>
 *   <li><strong>敏感值不外泄</strong>（用例 144–145）：任务描述正文不出现在变更记录里；</li>
 *   <li><strong>状态机跳步被拒且数据未变</strong>（用例 149）：只断言 409 是不够的，
 *       必须<strong>回读数据未变</strong>——8 步顺序写反时接口仍返回 409，但数据已经脏了。</li>
 * </ol>
 *
 * <p><strong>O-25 的回归</strong>：{@code governor = true} 与 {@code allowedActions}
 * 非空必须同时成立——只断言其中一个会漏掉「后端放行、界面挡住」这条缺陷。
 *
 * <p>身份用真实登录接口建立（{@link AuthenticatedApiIntegrationTest}），角色取
 * {@code TENANT_OWNER}（数据范围 {@code ALL}，即治理者）。刻意<strong>不</strong>直接调
 * 服务层：O-17 / O-18 / O-23 / O-24 的共同教训是「逻辑对不对」有测试覆盖，
 * 「接线通不通」没有。
 */
class TaskApiIntegrationTest extends AuthenticatedApiIntegrationTest {

    private static final long TENANT_ID = 9_600_801L;
    private static final long ORGANIZATION_ID = 7_700_801L;
    private static final long OTHER_TENANT_ID = 9_600_802L;

    @Autowired
    private ProjectRepository projectRepository;

    /** 直接插 M19 的 {@code platform.storage_object}（见 {@link #签发一个已核实的键()}）。 */
    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    private long projectId;

    /**
     * 建一个项目（M06 的可见性以它为准）。
     */
    @BeforeEach
    void 建项目() {
        Project project = Project.create(
                TENANT_ID,
                ORGANIZATION_ID,
                new ProjectCode("TAPI"),
                new ProjectName("任务接口集成测试项目"),
                null,
                null,
                null,
                null,
                "integration-test");
        projectId = projectRepository.save(project).id();
    }

    /**
     * 发起创建任务请求，失败时把响应体带进断言消息（否则只能看到 403）。
     *
     * @param body 请求体
     * @return 结果
     * @throws Exception 请求失败
     */
    private MvcResult 创建任务(String body) throws Exception {
        MvcResult result = perform(post("/api/v1/tasks")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andReturn();
        if (result.getResponse().getStatus() != 201) {
            throw new AssertionError("创建任务失败：状态=" + result.getResponse().getStatus()
                    + "，响应=" + result.getResponse().getContentAsString());
        }
        return result;
    }

    /**
     * 建一个任务并返回其标识。
     *
     * @param title       标题
     * @param taskType    类型，可为 {@code null}
     * @param description 描述，可为 {@code null}
     * @return 任务标识
     * @throws Exception 请求失败
     */
    private long 建任务(String title, String taskType, String description) throws Exception {
        String body =
                """
                {"projectId":%d,"title":"%s","taskType":%s,"description":%s,
                 "dueDate":"2026-09-30","estimatedHours":8.5}
                """
                        .formatted(
                                projectId,
                                title,
                                taskType == null ? "null" : "\"" + taskType + "\"",
                                description == null ? "null" : "\"" + description + "\"");

        MvcResult result = 创建任务(body);
        Number id = JsonPath.read(result.getResponse().getContentAsString(), "$.data.id");
        return id.longValue();
    }

    @Test
    @DisplayName("⚠️ 预估工时上限 10000 走 API 必须 201（回归：曾因列宽 numeric(6,2) 报 500）")
    void 预估工时上限可通过接口写入() throws Exception {
        // 这条用例与 TaskPersistenceIntegrationTest#预估工时上限可落库 成对：
        // 那边钉「库层存得进」，这边钉「用户看到的是 201 而不是 500」。
        // 修复前：领域层放行 10000 → 插入时 numeric field overflow → 500。
        建立已登录会话(TENANT_ID, "TENANT_OWNER");

        String body =
                """
                {"projectId":%d,"title":"预估一万小时","taskType":"TASK",
                 "dueDate":"2026-09-30","estimatedHours":10000}
                """
                        .formatted(projectId);

        MvcResult created = 创建任务(body);
        long taskId = ((Number) JsonPath.read(created.getResponse().getContentAsString(), "$.data.id"))
                .longValue();

        MvcResult detail = perform(get("/api/v1/tasks/" + taskId)
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID)))
                .andExpect(status().isOk())
                .andReturn();

        // 不直接断言 JSON 数字类型：Jayway 会把 10000.00 读成 Double，
        // 用 BigDecimal 比较可以同时容纳 10000 与 10000.00。
        Object estimatedHours =
                JsonPath.read(detail.getResponse().getContentAsString(), "$.data.estimatedHours");
        assertThat(new BigDecimal(String.valueOf(estimatedHours)))
                .as("上限值必须原样读回")
                .isEqualByComparingTo("10000");
    }

    @Test
    @DisplayName("写入可查：创建 → 详情 → PATCH → 详情（version +1）→ start → 详情")
    void 写入可查() throws Exception {
        建立已登录会话(TENANT_ID, "TENANT_OWNER");

        String createBody =
                """
                {"projectId":%d,"title":"登录页在 Safari 上白屏","taskType":"BUG",
                 "description":"复现步骤：打开登录页","dueDate":"2026-09-30","estimatedHours":8.5}
                """
                        .formatted(projectId);

        MvcResult created = 创建任务(createBody);
        String createdJson = created.getResponse().getContentAsString();

        // O-25：治理者必须同时拿到 governor 与非空的 allowedActions
        assertThat((Boolean) JsonPath.read(createdJson, "$.data.governor"))
                .as("治理者（数据范围 ALL）在详情里必须被标记")
                .isTrue();
        assertThat((List<?>) JsonPath.read(createdJson, "$.data.allowedActions"))
                .as("O-25 的正面验证：治理者的 allowedActions 不得为空")
                .isNotEmpty();
        assertThat((String) JsonPath.read(createdJson, "$.data.status")).isEqualTo("TODO");

        long taskId = ((Number) JsonPath.read(createdJson, "$.data.id")).longValue();

        // 独立的读请求：逐字段一致
        perform(get("/api/v1/tasks/" + taskId)
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("登录页在 Safari 上白屏"))
                .andExpect(jsonPath("$.data.taskType").value("BUG"))
                .andExpect(jsonPath("$.data.dueDate").value("2026-09-30"))
                .andExpect(jsonPath("$.data.estimatedHours").value(8.5))
                .andExpect(jsonPath("$.data.version").value(0));

        // PATCH：改标题 → version +1
        perform(patch("/api/v1/tasks/" + taskId)
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version":0,"title":"登录页在 Safari 与 Firefox 上白屏"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("登录页在 Safari 与 Firefox 上白屏"))
                .andExpect(jsonPath("$.data.version").value(1));

        perform(get("/api/v1/tasks/" + taskId)
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("登录页在 Safari 与 Firefox 上白屏"))
                .andExpect(jsonPath("$.data.version").value(1));

        // 状态流转：TODO → IN_PROGRESS，version +1
        perform(post("/api/v1/tasks/" + taskId + "/start")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version":1}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.data.version").value(2))
                .andExpect(jsonPath("$.data.allowedActions").isNotEmpty());

        perform(get("/api/v1/tasks/" + taskId)
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.data.version").value(2));
    }

    @Test
    @DisplayName("跨租户隔离：租户 2 查租户 1 的任务返回 404（不是空列表）")
    void 跨租户隔离() throws Exception {
        建立已登录会话(TENANT_ID, "TENANT_OWNER");
        long taskId = 建任务("租户 1 的任务", "TASK", null);

        String otherToken = 建立额外会话(OTHER_TENANT_ID, "TENANT_OWNER");

        performAs(otherToken, get("/api/v1/tasks/" + taskId)
                        .header("X-Tenant-Id", String.valueOf(OTHER_TENANT_ID)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));

        // 跨租户改任务同样 404（与「不存在」刻意不区分，契约 §2.3）
        performAs(otherToken, patch("/api/v1/tasks/" + taskId)
                        .header("X-Tenant-Id", String.valueOf(OTHER_TENANT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version":0,"title":"越权改名"}
                                """))
                .andExpect(status().isNotFound());

        // 跨租户读子资源也必须是 404（子资源接口遵守同一条，用例 141）
        performAs(otherToken, get("/api/v1/tasks/" + taskId + "/comments")
                        .header("X-Tenant-Id", String.valueOf(OTHER_TENANT_ID)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("状态机跳步被拒：TODO → complete 返回 409，且回读数据未变")
    void 状态机跳步被拒且数据未变() throws Exception {
        建立已登录会话(TENANT_ID, "TENANT_OWNER");
        long taskId = 建任务("跳步宿主", "TASK", null);

        perform(post("/api/v1/tasks/" + taskId + "/complete")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version":0}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TASK_STATUS_TRANSITION_INVALID"))
                // O-27 的教训：消息必须含「当前状态」与「允许的动作」
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("TODO")));

        // ★ 最强断言：数据未被修改（先校验状态、再产生副作用的直接验证）
        perform(get("/api/v1/tasks/" + taskId)
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("TODO"))
                .andExpect(jsonPath("$.data.version").value(0));
    }

    @Test
    @DisplayName("敏感值不外泄：任务描述正文不出现在变更记录里")
    void 描述正文不进变更记录() throws Exception {
        建立已登录会话(TENANT_ID, "TENANT_OWNER");
        String marker = "SENSITIVE-DESC-MARKER";
        long taskId = 建任务("敏感值宿主", "TASK", "初始描述 " + marker);

        // 先改标题（正向对照：标题变更确实会进变更记录）
        perform(patch("/api/v1/tasks/" + taskId)
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version":0,"title":"改过的标题"}
                                """))
                .andExpect(status().isOk());

        // 再改描述（负向：正文不得进变更记录）
        perform(patch("/api/v1/tasks/" + taskId)
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version":1,"description":"改过的描述 SENSITIVE-DESC-MARKER"}
                                """))
                .andExpect(status().isOk());

        MvcResult logs = perform(get("/api/v1/tasks/" + taskId + "/change-logs")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records").isNotEmpty())
                .andReturn();

        String json = logs.getResponse().getContentAsString();
        assertThat(json)
                .as("任务描述正文属于内容禁令（02-domain-model.md §7.3），不得出现在变更记录里")
                .doesNotContain(marker);
        assertThat(json).as("标题变更应当进变更记录").contains("title");
    }

    @Test
    @DisplayName("附件写入可查：POST 登记 → GET 列表能查到（M07 的 O-30 教训）")
    void 附件写入可查() throws Exception {
        建立已登录会话(TENANT_ID, "TENANT_OWNER");
        long taskId = 建任务("附件宿主", "TASK", null);

        // ⚠️⚠️ 2026-10-09：登记前**必须**先有一个「M19 为本租户签发过的键」——
        //    否则 requireIssued 会 400（Nexora_Storage/01-module-design D3）。
        //    这里直接插一行 storage_object（集成测试里 provider 未配置，
        //    走不了 POST /storage/uploads），并把状态置成 READY ——
        //    于是「登记时查快照」那条路径会把附件直接置为 READY。
        String storageKey = 签发一个已核实的键();

        // ⚠️ 刻意**不传 uploadStatus**：READY 由 M19 的核实结果驱动，
        //    客户端传 READY 现在是 400（自证清白的口子已关）。
        perform(post("/api/v1/tasks/" + taskId + "/attachments")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fileName":"safari-blank.png","fileSize":204800,
                                 "contentType":"image/png",
                                 "storageKey":"%s"}
                                """.formatted(storageKey)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.fileName").value("safari-blank.png"))
                .andExpect(jsonPath("$.data.uploadStatus").value("READY"))
                // ⚠️ O-47：三模块统一返回 storageKey —— 没有它前端换不到下载地址
                .andExpect(jsonPath("$.data.storageKey").value(storageKey))
                .andExpect(jsonPath("$.data.downloadable").value(true));

        perform(get("/api/v1/tasks/" + taskId + "/attachments")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].fileName").value("safari-blank.png"))
                // ⚠️ 列表里也要有：详情页的附件区块读的就是这个接口
                .andExpect(jsonPath("$.data[0].storageKey").value(storageKey))
                .andExpect(jsonPath("$.data[0].fileSize").value(204800));
    }

    /**
     * 直接插一行 M19 的 {@code platform.storage_object}，模拟「已签发且已核实」。
     *
     * <p>⚠️ 为什么走原生 SQL：集成测试里 {@code nexora.storage.enabled} 是 false
     * （本机没有配置对象存储端点），于是 {@code POST /storage/uploads} 会 503 ——
     * 那样就永远签不出键。**这是「测试环境的能力缺口」，不是被测代码的问题。**
     *
     * <p>⚠️ 先 DELETE 再 INSERT：本类可能在同一个库上跑多次，
     * 而 {@code uk_storage_object_key} 是租户内唯一的。
     *
     * @return 键（形状 {@code t{tenantId}/{yyyy}/{MM}/{26 位 ULID}}）
     */
    private String 签发一个已核实的键() {
        String key = "t" + TENANT_ID + "/2026/10/01J8Z9K2M4N6P8Q0R2S4T6V8W0";
        jdbcTemplate.update(
                "DELETE FROM platform.storage_object WHERE tenant_id = ? AND object_key = ?",
                TENANT_ID, key);
        jdbcTemplate.update(
                "INSERT INTO platform.storage_object"
                        + " (tenant_id, object_key, status, declared_size, size, content_type,"
                        + "  etag, upload_id, created_by, created_at, verified_at, deleted_at,"
                        + "  expires_at, version)"
                        + " VALUES (?, ?, 'READY', 204800, 204800, 'image/png',"
                        + "  '\"etag\"', NULL, 'integration-test', now(), now(), NULL, NULL, 0)",
                TENANT_ID, key);
        return key;
    }

    @Test
    @DisplayName("高危操作漏传 confirmed 返回 428 且数据未变（用例 178）")
    void 高危操作漏传二次确认() throws Exception {
        建立已登录会话(TENANT_ID, "TENANT_OWNER");
        long taskId = 建任务("高危宿主", "TASK", null);

        perform(post("/api/v1/tasks/" + taskId + "/cancel")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version":0,"reason":"不再需要"}
                                """))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));

        // ★ 用例 178 的另一半：二次确认缺失时**数据不得被改动**。
        //   只断言 428 会漏掉「先改了数据再抛 428」这种顺序写反的缺陷。
        perform(get("/api/v1/tasks/" + taskId)
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("TODO"))
                .andExpect(jsonPath("$.data.version").value(0));
    }

    @Test
    @DisplayName("O-31：改类型 / 移动任务漏传 confirmed 一律 428，不是 500 也不是 400")
    void 高危操作漏传二次确认_改类型与移动() throws Exception {
        建立已登录会话(TENANT_ID, "TENANT_OWNER");
        long taskId = 建任务("O-31 宿主", "TASK", null);

        // 改类型：请求体不带 confirmed。应用层收到 null 后必须走「未确认」分支。
        // 修复前这里会因为 Boolean 自动拆箱抛 NPE → 500。
        perform(post("/api/v1/tasks/" + taskId + "/type")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version":0,"taskType":"BUG"}
                                """))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));

        // 移动任务：同上。parentId = null 表示移到根（合法输入）。
        perform(put("/api/v1/tasks/" + taskId + "/parent")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version":0,"parentId":null}
                                """))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));

        // 两次高危操作都不得留下副作用：类型与层级都没变，版本号仍是 0
        perform(get("/api/v1/tasks/" + taskId)
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.taskType").value("TASK"))
                .andExpect(jsonPath("$.data.version").value(0));
    }

    @Test
    @DisplayName("租户成员默认可读不可写：GET 200、POST 403")
    void 租户成员只读() throws Exception {
        建立已登录会话(TENANT_ID, "TENANT_OWNER");
        long taskId = 建任务("只读宿主", "TASK", null);

        String memberToken = 建立额外会话(TENANT_ID, "TENANT_MEMBER");

        performAs(memberToken, get("/api/v1/tasks/" + taskId)
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID)))
                .andExpect(status().isOk());

        performAs(memberToken, post("/api/v1/tasks")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"projectId":%d,"title":"成员不该能建"}
                                """.formatted(projectId)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("O-16：乐观锁冲突的失败响应带回最新版本号与状态（走完整异常链路）")
    void 版本冲突响应带回最新状态() throws Exception {
        建立已登录会话(TENANT_ID, "TENANT_OWNER");
        long taskId = 建任务("O-16 宿主", "TASK", null);

        // 先把真实版本推进到 1：改一次标题
        perform(patch("/api/v1/tasks/" + taskId)
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version":0,"title":"改过一次"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(1));

        // ★ 本用例的验收点：带过期版本 0 再改 → 409，且响应 data 里**有**
        //   服务端最新的 version 与 status。
        //   这条走的是 Result → NexoraException → GlobalExceptionHandler 全链路——
        //   只测 Result 单测测不出「异常没把 data 传下去」这类接线缺陷
        perform(patch("/api/v1/tasks/" + taskId)
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version":0,"title":"用过期版本改"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TASK_VERSION_CONFLICT"))
                // 前端据此就地更新版本号重试，不必整页重载
                .andExpect(jsonPath("$.data.version").value(1))
                .andExpect(jsonPath("$.data.status").value("TODO"));

        // 数据未被改动：失败的写不得留下副作用
        perform(get("/api/v1/tasks/" + taskId)
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("改过一次"))
                .andExpect(jsonPath("$.data.version").value(1));
    }

    @Test
    @DisplayName("O-16：不带 data 的失败响应里 data 字段应当缺席（不是 null）")
    void 无数据的失败响应不含data字段() throws Exception {
        建立已登录会话(TENANT_ID, "TENANT_OWNER");

        // 不存在的任务 → 404，这类失败没有现场可带。
        // 后端用 NON_NULL 让字段直接缺席：{ "data": null } 与字段缺席在前端
        // 都读成 undefined，区分不出来就不该制造这种区分
        MvcResult result = perform(get("/api/v1/tasks/99999999")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertThat(body)
                .as("失败响应没有现场可带时，data 字段必须缺席；实际响应=%s", body)
                .doesNotContain("\"data\"");
    }

    @Test
    @DisplayName("O-34：删评论后返回占位行，回复的父不丢、total 含占位（契约 §6.1）")
    void 评论软删除后返回占位行() throws Exception {
        建立已登录会话(TENANT_ID, "TENANT_OWNER");
        long taskId = 建任务("评论占位宿主", "TASK", null);

        // 顶层评论 + 它的回复 + 另一条顶层评论 = 3 行
        long rootId = 建评论(taskId, "顶层评论", null);
        long replyId = 建评论(taskId, "对顶层的回复", rootId);
        建评论(taskId, "另一条顶层评论", null);

        // 前置断言：删除前是 3 行、回复挂在父下
        // （先钉住基线，否则「占位行出现了」可能只是别处漏行导致的错觉）
        MvcResult before = perform(get("/api/v1/tasks/" + taskId + "/comments")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(3))
                .andReturn();
        assertThat(before.getResponse().getContentAsString())
                .as("删除前：回复必须挂在父评论的 replies 下")
                .contains("\"id\":" + replyId);

        // 删除顶层评论
        perform(delete("/api/v1/tasks/" + taskId + "/comments/" + rootId)
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID)))
                .andExpect(status().isNoContent());

        // ★ 核心断言：已删评论仍以占位行出现，且它的回复仍有父
        MvcResult after = perform(get("/api/v1/tasks/" + taskId + "/comments")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID)))
                .andExpect(status().isOk())
                // 占位行计入 total（契约 §6.1：「total 含被删除的评论」）
                .andExpect(jsonPath("$.data.total").value(3))
                .andReturn();

        String json = after.getResponse().getContentAsString();
        assertThat(json)
                .as("被删评论必须作为占位行出现（content 为 null），实际=%s", json)
                .contains("\"id\":" + rootId)
                .contains("\"content\":null");
        assertThat(json)
                .as("回复必须仍挂在占位行之下——这是 O-34 要防的「上下文断裂」")
                .contains("\"parentCommentId\":" + rootId);

        // ★ 精确的结构化断言。这里刻意**不**用「整段 JSON 不含 deletedAt:null」——
        //   未删除的评论本来就有 deletedAt:null，那种断言是错的（第一版就是这么写错的）。
        //   要断言的是「占位行有 deletedAt、未删的行没有」这一对关系。
        //   列表顺序 = 仓储的 COALESCE(parent_id, id) ASC，故 [0] 是占位行、[1] 是另一条顶层
        assertThat(JsonPath.<String>read(json, "$.data.items[0].deletedAt"))
                .as("占位行的 deletedAt 必须非空（前端据它渲染「该评论已删除」）")
                .isNotNull();
        assertThat(JsonPath.<String>read(json, "$.data.items[1].deletedAt"))
                .as("未删除的顶层评论 deletedAt 必须为空")
                .isNull();

        // 详情里的 commentCount 同样含占位行
        perform(get("/api/v1/tasks/" + taskId)
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.commentCount").value(3));
    }

    /**
     * 建一条评论并返回其标识。
     *
     * @param taskId         任务标识
     * @param content        正文
     * @param parentCommentId 父评论标识，顶层传 {@code null}
     * @return 评论标识
     * @throws Exception 请求失败
     */
    private long 建评论(long taskId, String content, Long parentCommentId) throws Exception {
        MvcResult result = perform(post("/api/v1/tasks/" + taskId + "/comments")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"content":"%s","parentCommentId":%s}
                                """
                                .formatted(content,
                                        parentCommentId == null
                                                ? "null" : parentCommentId.toString())))
                .andReturn();
        if (result.getResponse().getStatus() != 201) {
            throw new AssertionError("建评论失败：状态=" + result.getResponse().getStatus()
                    + "，响应=" + result.getResponse().getContentAsString());
        }
        Number id = JsonPath.read(result.getResponse().getContentAsString(), "$.data.id");
        return id.longValue();
    }
}
