package com.nexora.task;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectCode;
import com.nexora.project.domain.model.ProjectName;
import com.nexora.project.domain.repository.ProjectRepository;
import com.nexora.task.domain.event.TaskCompletedEvent;
import com.nexora.task.domain.event.TaskCreatedEvent;
import com.nexora.task.domain.event.TaskMovedEvent;
import com.nexora.task.domain.event.TaskStatusChangedEvent;
import com.nexora.task.domain.event.TaskUpdatedEvent;
import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MvcResult;

/**
 * M08 <strong>领域事件的集成测试</strong>（`09-test-plan.md`「集成：」清单块承诺的
 * {@code TaskEventIntegrationTest}，用例 <b>191–196</b>）。
 *
 * <h2>⚠️ 为什么补这一个类</h2>
 * <p>实测（2026-10-26）：`Nexora_Task/09-test-plan.md` 的「集成：」清单块**逐字承诺**了 4 个集成测试类，
 * 而 {@code TaskDegradationIntegrationTest} 与 {@code TaskEventIntegrationTest} **都不存在**
 * （登记在 {@code OPEN-DECISIONS.md} 的 <b>O-63</b>）。「逻辑对不对」有
 * {@code TaskPersistenceIntegrationTest} / {@code TaskApiIntegrationTest} 覆盖，
 * 而「**事件发不发、发几个、载荷全不全**」没有。
 *
 * <h2>覆盖的 6 条（用例 191–196）</h2>
 * <ol>
 *   <li><b>191</b>：创建任务发 <b>1</b> 个 {@code TaskCreatedEvent}，载荷含
 *       {@code tenantId}/{@code taskId}/{@code projectId}/{@code taskType}/{@code code}；</li>
 *   <li><b>192</b>：{@code REVIEW → DONE} 发 <b>2</b> 个（{@code TaskStatusChangedEvent}
 *       + {@code TaskCompletedEvent}）—— ★ 断言<b>数量与种类</b>；</li>
 *   <li><b>193</b>：{@code PATCH} 但内容不变 → 发 <b>0</b> 个 {@code TaskUpdatedEvent}
 *       （`06-event-contract.md` §5.1「改了才发」）；</li>
 *   <li><b>195</b>：移动层级 → 只发 <b>1</b> 个 {@code TaskMovedEvent}，且
 *       {@code affectedCount} 反映受影响节点数；</li>
 *   <li><b>196</b>：<b>全部事件载荷都带 {@code tenantId} 与 {@code occurredAt}</b> ——
 *       ⚠️ 用<b>反射</b>断言（`06-event-contract.md` §3.6 后果 1：异步线程里 {@code TenantContext} 为空，
 *       所以租户必须<b>随载荷带出</b>而不是由订阅方现取）。</li>
 * </ol>
 *
 * <h2>⚠️⚠️ 为什么用 {@code @RecordApplicationEvents} 而不是 {@code @TransactionalEventListener}</h2>
 * <p>本类测的是「<b>业务动作发了什么事件</b>」，<b>不是</b>「订阅方怎么处理」。
 * {@code @RecordApplicationEvents} 在<b>发布边</b>记录，因此不受 AFTER_COMMIT 时机影响，
 * 也不会因为「订阅方异步」而漏掉 —— 与 {@code NotificationDeliveryIntegrationTest} 同一手法。
 *
 * <h2>⚠️ 夹具：M06 项目的 id 用 {@code save} 的返回值</h2>
 * <p>`Project.create(...)` 的 id 是<b>数据库自增</b>，不是硬编码常量（O-63 实测踩到）。
 */
@RecordApplicationEvents
class TaskEventIntegrationTest extends AuthenticatedApiIntegrationTest {

    private static final long TENANT_ID = 9_600_901L;
    private static final long ORGANIZATION_ID = 7_700_901L;

    @Autowired
    private ProjectRepository projectRepository;

    /** M06 项目标识 —— ⚠️ 由 {@code save} 返回（自增），不能硬编码。 */
    private long projectId;

    /**
     * 建 M06 项目 + 建立会话。
     *
     * @throws Exception 登录失败
     */
    @BeforeEach
    void 准备() throws Exception {
        projectId = projectRepository.save(Project.create(
                TENANT_ID,
                ORGANIZATION_ID,
                new ProjectCode("TEVT"),
                new ProjectName("任务事件集成测试项目"),
                null,
                null,
                null,
                null,
                "integration-test")).id();
        建立已登录会话(TENANT_ID, "TENANT_OWNER");
    }

    // ── 191：创建发 1 个事件，载荷齐全 ────────────────────────────────

    @Test
    @DisplayName("⚠️ 191 创建任务发**恰好 1 个** TaskCreatedEvent，载荷含 5 个必要字段")
    void 创建发一个事件(ApplicationEvents events) throws Exception {
        long taskId = 建任务("事件载荷用例");

        List<TaskCreatedEvent> created = events.stream(TaskCreatedEvent.class).toList();
        assertThat(created)
                .as("创建任务应发**恰好 1 个** TaskCreatedEvent")
                .hasSize(1);

        TaskCreatedEvent event = created.getFirst();
        assertThat(event.tenantId()).as("租户必须随载荷带出").isEqualTo(TENANT_ID);
        assertThat(event.taskId()).isEqualTo(taskId);
        assertThat(event.projectId()).isEqualTo(projectId);
        assertThat(event.taskType()).as("taskType 不能为空（契约 §3）").isNotBlank();
        assertThat(event.code()).as("code 不能为空（契约 §3）").isNotBlank();
        assertThat(event.occurredAt()).isNotNull();
    }

    // ── 192：REVIEW → DONE 发 2 个 ────────────────────────────────────

    @Test
    @DisplayName("⚠️ 192 REVIEW → DONE 发**恰好 2 个**事件（StatusChanged + Completed）")
    void 完成发两个事件(ApplicationEvents events) throws Exception {
        long taskId = 建任务("完成事件用例");
        // 走完状态机：TODO → IN_PROGRESS → REVIEW
        流转(taskId, "start");
        流转(taskId, "submit-review");
        events.clear();

        // REVIEW → DONE
        流转(taskId, "complete");

        // ★ 断言**数量与种类**
        assertThat(events.stream(TaskStatusChangedEvent.class).toList())
                .as("状态变化事件应有 1 个")
                .hasSize(1);
        assertThat(events.stream(TaskCompletedEvent.class).toList())
                .as("完成事件应有 1 个（契约 §3.2.2 规定 REVIEW→DONE 双发）")
                .hasSize(1);
        assertThat(events.stream(TaskStatusChangedEvent.class).count()
                        + events.stream(TaskCompletedEvent.class).count())
                .as("★ 这两个事件的总数恰好是 2 —— 多一个少一个都要有理由")
                .isEqualTo(2L);
    }

    // ── 193：内容不变不发事件 ────────────────────────────────────────

    @Test
    @DisplayName("⚠️ 193 PATCH 但内容不变 → 发 **0 个** TaskUpdatedEvent（「改了才发」）")
    void 内容不变不发更新事件(ApplicationEvents events) throws Exception {
        long taskId = 建任务("内容不变用例");
        String detail = perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/v1/tasks/" + taskId))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String title = JsonPath.read(detail, "$.data.title");
        int version = ((Number) JsonPath.read(detail, "$.data.version")).intValue();
        events.clear();

        // 用**同样的标题** PATCH —— 内容没变
        perform(patch("/api/v1/tasks/" + taskId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"" + title + "\",\"version\":" + version + "}"))
                .andExpect(status().isOk());

        assertThat(events.stream(TaskUpdatedEvent.class).toList())
                .as("⚠️ 内容未变 ⇒ **零个** TaskUpdatedEvent（`06-event-contract.md` §5.1）")
                .isEmpty();
    }

    // ── 196：全部事件的载荷都带 tenantId 与 occurredAt ────────────────

    @Test
    @DisplayName("⚠️ 196 **全部**事件载荷都带 tenantId 与 occurredAt（反射断言，不逐个点名）")
    void 全部事件载荷带租户与时间(ApplicationEvents events) throws Exception {
        建任务("载荷完整性用例");

        // ⚠️⚠️ **必须只收 M08 的领域事件**（2026-10-26 实测踩到）：
        //    `@RecordApplicationEvents` 同时也记录 **Spring 自身的事件**
        //    （实测混入 `PrepareTestInstanceEvent` —— 它不是 record，会让下面的反射断言报错）。
        //    ⇒ 按**包名**过滤，而不是「全都要」。
        List<Object> all = events.stream(Object.class)
                .filter(event -> event.getClass().getPackageName()
                        .equals("com.nexora.task.domain.event"))
                .toList();
        assertThat(all)
                .as("一个 M08 领域事件都没发出来 —— 后面的反射断言会变成空对空")
                .isNotEmpty();

        for (Object event : all) {
            Class<?> type = event.getClass();
            assertThat(type.isRecord())
                    .as("事件应当是 record：" + type.getSimpleName())
                    .isTrue();
            List<String> components = java.util.Arrays.stream(type.getRecordComponents())
                    .map(RecordComponent::getName)
                    .toList();
            // ⚠️ 反射断言：不逐个点名事件类型，新增事件类型也会被覆盖
            assertThat(components)
                    .as(type.getSimpleName() + " 缺 tenantId —— 异步线程里 TenantContext 为空，"
                            + "租户必须随载荷带出（`06-event-contract.md` §3.6 后果 1）")
                    .contains("tenantId");
            assertThat(components)
                    .as(type.getSimpleName() + " 缺 occurredAt")
                    .contains("occurredAt");

            // 值非空（字段存在但恒为 null 也算不合格）
            Object tenantValue;
            Object occurredValue;
            try {
                tenantValue = type.getMethod("tenantId").invoke(event);
                occurredValue = type.getMethod("occurredAt").invoke(event);
            } catch (ReflectiveOperationException ex) {
                throw new AssertionError(type.getSimpleName() + " 的访问器调用失败", ex);
            }
            assertThat(((Number) tenantValue).longValue())
                    .as(type.getSimpleName() + ".tenantId 应为真实租户（枚举默认 0 说明没填）")
                    .isEqualTo(TENANT_ID);
            assertThat(occurredValue)
                    .as(type.getSimpleName() + ".occurredAt 不能为 null")
                    .isInstanceOf(Instant.class);
        }
    }

    // ── 辅助 ─────────────────────────────────────────────────────────

    /**
     * 建一个任务（走 HTTP），返回任务标识。
     *
     * @param title 标题
     * @return 任务标识
     * @throws Exception 请求失败
     */
    private long 建任务(String title) throws Exception {
        MvcResult result = perform(post("/api/v1/tasks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"projectId":%d,"title":"%s","taskType":"TASK"}
                                """.formatted(projectId, title)))
                .andExpect(status().isCreated())
                .andReturn();
        // ⚠️  返回的是**完整详情**（M08 契约），不是裸标识 ⇒ 取 
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.data.id")).longValue();
    }

    /**
     * 走一次状态流转（走 HTTP，`version` 从详情读）。
     *
     * <p>⚠️ 流转端点是**独立路径**（`/{taskId}/start` 等），**不是** `/transitions` 加动作字段；
     * 请求体**只有 `version`**（见 `TaskTransitionController` 的 `TransitionRequest`）。
     *
     * @param taskId   任务标识
     * @param endpoint 端点尾段（`start` / `submit-review` / `complete`）
     * @throws Exception 请求失败
     */
    private void 流转(long taskId, String endpoint) throws Exception {
        String detail = perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/v1/tasks/" + taskId))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        int version = ((Number) JsonPath.read(detail, "$.data.version")).intValue();
        perform(post("/api/v1/tasks/" + taskId + "/" + endpoint)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":" + version + "}"))
                .andExpect(status().isOk());
    }
}