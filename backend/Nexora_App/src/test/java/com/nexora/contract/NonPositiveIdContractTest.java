package com.nexora.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.AuthenticatedApiIntegrationTest;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/**
 * 非正数标识的契约：<b>必须是 4xx，不能是 500</b>。
 *
 * <h2>⚠️⚠️ 它防的是什么</h2>
 * <p>{@code projectId <= 0} 这类**客户端**入参错误，会一路穿到 M06 的跨模块门面
 * （{@code ProjectQueryFacadeImpl} 的 {@code FacadeSupport.requirePositive}），
 * 那里抛的是 {@code PROJECT_API_DEPENDENCY_MISSING} → 映射 **500**。
 *
 * <p>500 的语义是「**服务端**出故障」。把它用在这里有两个后果：
 * <ol>
 *   <li>调用方（前端/运维）会去查服务端日志与告警，而真正的原因只是 URL 里的 id 写错了；</li>
 *   <li>它污染了「500 一定是我们自己的 bug」这条判据 —— 这条判据一旦不可信，
 *       真正的服务端故障就会被当成「又一个入参问题」放过去。</li>
 * </ol>
 *
 * <p>⚠️ 门面的 500 **本身是对的**：跨模块调用方传 {@code projectId = 0} 说明**它的代码有 bug**，
 * 那确实是服务端问题。错的是「HTTP 边界没有先拦住用户输入」—— 所以修在边界
 * （路径参数上加 {@code @Positive}），**不动门面的错误码与状态码**。
 *
 * <h2>⚠️ 为什么用「不是 5xx」而不是「等于 400」</h2>
 * <p>不同端点对「不存在/非法」的既有约定不完全一致（404 还是 400 取决于资源是否存在）。
 * 本类只钉<b>唯一确定</b>的那条：<b>不许 500</b>。具体的 4xx 由各端点自己的契约决定。
 */
@DisplayName("非正数标识：必须是 4xx，不能是 500")
class NonPositiveIdContractTest extends AuthenticatedApiIntegrationTest {

    private static final long TENANT_ID = 9_600_950L;

    /** 被测端点（路径里的 id 全部填 0）。 */
    private static final Map<String, String> ENDPOINTS = new LinkedHashMap<>();

    static {
        ENDPOINTS.put("项目详情", "/api/v1/projects/0");
        ENDPOINTS.put("项目成员", "/api/v1/projects/0/members");
        ENDPOINTS.put("项目任务列表", "/api/v1/projects/0/tasks");
        ENDPOINTS.put("项目需求列表", "/api/v1/projects/0/requirements");
        ENDPOINTS.put("项目需求树", "/api/v1/projects/0/requirements/tree");
        ENDPOINTS.put("项目缺陷列表", "/api/v1/projects/0/issues");
        ENDPOINTS.put("项目任务树", "/api/v1/projects/0/tasks/tree");
        ENDPOINTS.put("项目看板", "/api/v1/projects/0/tasks/board");
        ENDPOINTS.put("任务详情", "/api/v1/tasks/0");
        ENDPOINTS.put("需求详情", "/api/v1/requirements/0");
        ENDPOINTS.put("工时列表", "/api/v1/tasks/0/work-logs");
        ENDPOINTS.put("流水线详情", "/api/v1/ci/pipelines/0");
    }

    @BeforeEach
    void 建立会话() throws Exception {
        建立已登录会话(TENANT_ID, "TENANT_OWNER");
    }

    @Test
    @DisplayName("路径 id = 0：任何端点都不得回 500")
    void 非正数标识不得回500() throws Exception {
        Map<String, Integer> 结果 = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : ENDPOINTS.entrySet()) {
            MvcResult result = perform(get(entry.getValue())
                            .header("X-Tenant-Id", String.valueOf(TENANT_ID)))
                    .andReturn();
            结果.put(entry.getKey() + " " + entry.getValue(), result.getResponse().getStatus());
        }

        assertThat(结果.values())
                .as("⚠️ 500 = 把客户端入参错误报成服务端故障（详情：%s）", 结果)
                .allSatisfy(status -> assertThat(status).isLessThan(500));
    }

    @Test
    @DisplayName("两个曾回 500 的端点：现在是 400 + VALIDATION_ERROR（修在 HTTP 边界）")
    void 曾回500的两个端点改为400() throws Exception {
        // ⚠️ 这两个端点是**实测**出来的（2026-10-21）：它们经 M06 门面的
        //    `FacadeSupport.requirePositive` 报 `PROJECT_API_DEPENDENCY_MISSING`(500)，
        //    而同一模块的其它端点（详情/成员）先查存在性 → 404。
        for (String url : new String[] {"/api/v1/projects/0/tasks", "/api/v1/projects/0/requirements"}) {
            perform(get(url).header("X-Tenant-Id", String.valueOf(TENANT_ID)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
    }

    @Test
    @DisplayName("正数但不存在的项目：仍是 404（@Positive 不能把「找不到」也变成 400）")
    void 正数但不存在仍是404() throws Exception {
        // ⚠️ 这条是上一条的**反面**：`@Positive` 只该拦「语法非法」（0 / 负数），
        //    不该把「id 合法但没这个项目」也判成 400 —— 那会让前端无法区分
        //    「我传错了」与「它被删了」。
        perform(get("/api/v1/projects/999999999/tasks")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID)))
                .andExpect(status().isNotFound());
    }
}
