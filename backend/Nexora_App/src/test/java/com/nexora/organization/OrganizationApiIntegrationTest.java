package com.nexora.organization;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.core.module.ModuleRegistry;
import com.nexora.core.tenant.TenantContext;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

/**
 * 组织模块 HTTP 接口集成测试。
 *
 * <p>对应设计文档 {@code 09-test-plan.md} §3.3。验证从 Controller 到数据库的
 * 完整链路，以及实施文档 §44/§45 定义的响应契约：统一响应体四字段、
 * TraceId 回传、错误码映射、高危操作二次确认。
 *
 * <p><strong>租户上下文</strong>：本模块所有接口的租户标识取自
 * {@link TenantContext}（生产环境由登录后的租户切换写入），因此每个用例前
 * 显式设置、结束后清理，模拟真实调用链而不是让接口从请求体自报租户。
 *
 * <p><strong>登录态</strong>：企业（组织）管理是<strong>租户所有者</strong>的职责，
 * 用例以内置角色 {@code TENANT_OWNER} 的账号发起请求，其 {@code organization:} 授权
 * 覆盖本模块全部权限点——这反映真实授权，而不是给测试账号临时配「全权限」。
 */
class OrganizationApiIntegrationTest extends AuthenticatedApiIntegrationTest {

    private static final long TENANT_ID = 9_200_001L;

    @Autowired
    private ModuleRegistry moduleRegistry;

    @BeforeEach
    void 建立租户所有者会话() throws Exception {
        TenantContext.set(String.valueOf(TENANT_ID));
        建立已登录会话(TENANT_ID, "TENANT_OWNER");
    }

    @AfterEach
    void 清理租户上下文() {
        TenantContext.clear();
    }

    // ------------------------------------------------------------ 工具

    private static String 唯一编码(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private static long 提取Id(String json) {
        int idx = json.indexOf("\"id\":");
        int start = idx + 5;
        int end = start;
        while (end < json.length() && Character.isDigit(json.charAt(end))) {
            end++;
        }
        return Long.parseLong(json.substring(start, end));
    }

    private static String 提取字符串(String json, String field) {
        int idx = json.indexOf("\"" + field + "\":\"");
        int start = idx + field.length() + 4;
        int end = json.indexOf('"', start);
        return json.substring(start, end);
    }

    private String 创建企业Json(String code) {
        return """
                {"code":"%s","name":"接口测试企业","shortName":"测试","industry":"互联网","scale":"100-500"}
                """.formatted(code);
    }

    private long 创建企业(String code) throws Exception {
        String body = perform(post("/api/v1/organizations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(创建企业Json(code)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return 提取Id(body);
    }

    private long 创建根部门(long organizationId, String code) throws Exception {
        String body = perform(
                        post("/api/v1/organizations/{organizationId}/departments", organizationId)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {"code":"%s","name":"技术中心","sortOrder":10}
                                        """.formatted(code)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return 提取Id(body);
    }

    private long 创建员工(long organizationId, String employeeNo) throws Exception {
        String body = perform(
                        post("/api/v1/organizations/{organizationId}/employees", organizationId)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {"employeeNo":"%s","name":"张三","email":"zhangsan@acme.com"}
                                        """.formatted(employeeNo)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return 提取Id(body);
    }

    // ------------------------------------------------------------ 响应契约

    @Test
    @DisplayName("创建企业应返回统一响应体四字段并回传 TraceId")
    void 创建企业响应契约() throws Exception {
        perform(post("/api/v1/organizations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(创建企业Json(唯一编码("org"))))
                .andExpect(status().isCreated())
                .andExpect(header().exists("X-Trace-Id"))
                .andExpect(jsonPath("$.code").value("SUCCESS"))
                .andExpect(jsonPath("$.message").value("success"))
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andExpect(jsonPath("$.data.code").isNotEmpty())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                // 推导字段不应出现在响应体（§45 只定义四个字段）
                .andExpect(jsonPath("$.success").doesNotExist());
    }

    @Test
    @DisplayName("相同编码重复创建应返回既有企业（幂等）")
    void 创建企业幂等() throws Exception {
        String code = 唯一编码("org");
        long first = 创建企业(code);
        long second = 创建企业(code);

        assertThat(second).isEqualTo(first);
    }

    @Test
    @DisplayName("编码格式非法应返回校验错误")
    void 编码格式非法() throws Exception {
        perform(post("/api/v1/organizations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(创建企业Json("INVALID_CODE")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("查询不存在的企业应返回企业不存在")
    void 企业不存在() throws Exception {
        perform(get("/api/v1/organizations/{id}", 999_999_999L))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ORGANIZATION_NOT_FOUND"));
    }

    @Test
    @DisplayName("企业详情应附带四项统计")
    void 企业详情带统计() throws Exception {
        long organizationId = 创建企业(唯一编码("org"));
        创建根部门(organizationId, 唯一编码("tech"));
        创建员工(organizationId, 唯一编码("E"));

        perform(get("/api/v1/organizations/{id}", organizationId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.departmentCount").value(1))
                .andExpect(jsonPath("$.data.teamCount").value(0))
                .andExpect(jsonPath("$.data.positionCount").value(0))
                // 新员工为 PENDING，不计入在职
                .andExpect(jsonPath("$.data.activeEmployeeCount").value(0));
    }

    @Test
    @DisplayName("企业列表应支持关键字筛选")
    void 企业列表筛选() throws Exception {
        String code = 唯一编码("org");
        创建企业(code);

        perform(get("/api/v1/organizations").param("keyword", code))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].code").value(code));
    }

    // ------------------------------------------------------------ 部门

    @Test
    @DisplayName("部门树应按层级嵌套返回并内联负责人")
    void 部门树嵌套返回() throws Exception {
        long organizationId = 创建企业(唯一编码("org"));
        long rootId = 创建根部门(organizationId, 唯一编码("tech"));
        long employeeId = 创建员工(organizationId, 唯一编码("E"));

        perform(patch("/api/v1/organizations/{organizationId}/departments/{departmentId}",
                        organizationId, rootId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"leaderEmployeeId\":" + employeeId + "}"))
                .andExpect(status().isOk());

        String childBody = perform(
                        post("/api/v1/organizations/{organizationId}/departments", organizationId)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {"parentId":%d,"code":"%s","name":"后端组"}
                                        """.formatted(rootId, 唯一编码("backend"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.level").value(2))
                .andExpect(jsonPath("$.data.parentId").value(rootId))
                .andReturn()
                .getResponse()
                .getContentAsString();

        long childId = 提取Id(childBody);
        // 物化路径必须包含父路径与自身主键：/父/自身/
        assertThat(提取字符串(childBody, "path")).isEqualTo("/" + rootId + "/" + childId + "/");

        perform(get("/api/v1/organizations/{organizationId}/departments/tree",
                        organizationId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(rootId))
                .andExpect(jsonPath("$.data[0].level").value(1))
                .andExpect(jsonPath("$.data[0].parentId").doesNotExist())
                .andExpect(jsonPath("$.data[0].leader.employeeId").value(employeeId))
                .andExpect(jsonPath("$.data[0].leader.name").value("张三"))
                .andExpect(jsonPath("$.data[0].children.length()").value(1))
                .andExpect(jsonPath("$.data[0].children[0].level").value(2));
    }

    @Test
    @DisplayName("部门编码重复应被拒绝")
    void 部门编码重复() throws Exception {
        long organizationId = 创建企业(唯一编码("org"));
        String code = 唯一编码("tech");
        创建根部门(organizationId, code);

        perform(post("/api/v1/organizations/{organizationId}/departments", organizationId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"%s","name":"重复部门"}
                                """.formatted(code)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DEPARTMENT_CODE_DUPLICATED"));
    }

    @Test
    @DisplayName("停用部门未二次确认应被拒绝")
    void 停用部门需二次确认() throws Exception {
        long organizationId = 创建企业(唯一编码("org"));
        long departmentId = 创建根部门(organizationId, 唯一编码("tech"));

        perform(post(
                        "/api/v1/organizations/{organizationId}/departments/{departmentId}/disable",
                        organizationId, departmentId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"部门撤销\",\"confirmed\":false}"))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));
    }

    @Test
    @DisplayName("高危操作缺失确认字段应返回校验错误而非静默当作未确认")
    void 缺失确认字段应校验失败() throws Exception {
        long organizationId = 创建企业(唯一编码("org"));
        long departmentId = 创建根部门(organizationId, 唯一编码("tech"));

        perform(post(
                        "/api/v1/organizations/{organizationId}/departments/{departmentId}/disable",
                        organizationId, departmentId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"部门撤销\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("存在下级部门时停用应被拒绝且不级联")
    void 存在下级不可停用() throws Exception {
        long organizationId = 创建企业(唯一编码("org"));
        long rootId = 创建根部门(organizationId, 唯一编码("tech"));
        perform(post("/api/v1/organizations/{organizationId}/departments", organizationId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"parentId":%d,"code":"%s","name":"后端组"}
                                """.formatted(rootId, 唯一编码("backend"))))
                .andExpect(status().isCreated());

        perform(post(
                        "/api/v1/organizations/{organizationId}/departments/{departmentId}/disable",
                        organizationId, rootId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"部门撤销\",\"confirmed\":true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DEPARTMENT_HAS_CHILDREN"));

        // 未级联：子部门仍为 ACTIVE
        perform(get("/api/v1/organizations/{organizationId}/departments", organizationId)
                        .param("status", "ACTIVE"))
                .andExpect(jsonPath("$.data.length()").value(2));
    }

    @Test
    @DisplayName("仍有在职员工时停用部门应被拒绝")
    void 有在职员工不可停用() throws Exception {
        long organizationId = 创建企业(唯一编码("org"));
        long departmentId = 创建根部门(organizationId, 唯一编码("tech"));
        long employeeId = 创建员工(organizationId, 唯一编码("E"));

        perform(post(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}/onboard",
                        organizationId, employeeId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hiredAt\":\"2026-01-01\"}"))
                .andExpect(status().isOk());

        perform(post(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}/departments",
                        organizationId, employeeId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"departmentId":%d,"isPrimary":true}
                                """.formatted(departmentId)))
                .andExpect(status().isCreated());

        perform(post(
                        "/api/v1/organizations/{organizationId}/departments/{departmentId}/disable",
                        organizationId, departmentId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"部门撤销\",\"confirmed\":true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DEPARTMENT_NOT_EMPTY"));
    }

    @Test
    @DisplayName("把部门移动到自身后代应被拒绝")
    void 部门移动成环被拒() throws Exception {
        long organizationId = 创建企业(唯一编码("org"));
        long rootId = 创建根部门(organizationId, 唯一编码("tech"));
        String childBody = perform(
                        post("/api/v1/organizations/{organizationId}/departments", organizationId)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {"parentId":%d,"code":"%s","name":"后端组"}
                                        """.formatted(rootId, 唯一编码("backend"))))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        long childId = 提取Id(childBody);

        perform(post(
                        "/api/v1/organizations/{organizationId}/departments/{departmentId}/move",
                        organizationId, rootId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"newParentId":%d,"reason":"组织调整","confirmed":true}
                                """.formatted(childId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DEPARTMENT_CYCLE"));
    }

    @Test
    @DisplayName("移动部门后子树路径与层级应被重建")
    void 移动部门重建子树() throws Exception {
        long organizationId = 创建企业(唯一编码("org"));
        long rootId = 创建根部门(organizationId, 唯一编码("tech"));
        long newParentId = 创建根部门(organizationId, 唯一编码("ops"));
        String childBody = perform(
                        post("/api/v1/organizations/{organizationId}/departments", organizationId)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {"parentId":%d,"code":"%s","name":"后端组"}
                                        """.formatted(rootId, 唯一编码("backend"))))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        long childId = 提取Id(childBody);

        perform(post(
                        "/api/v1/organizations/{organizationId}/departments/{departmentId}/move",
                        organizationId, rootId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"newParentId":%d,"reason":"组织调整","confirmed":true}
                                """.formatted(newParentId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.path").value("/" + newParentId + "/" + rootId + "/"))
                .andExpect(jsonPath("$.data.level").value(2));

        perform(get("/api/v1/organizations/{organizationId}/departments/tree",
                        organizationId))
                .andExpect(status().isOk())
                // 根节点只剩 ops
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(newParentId))
                .andExpect(jsonPath("$.data[0].children[0].id").value(rootId))
                .andExpect(jsonPath("$.data[0].children[0].level").value(2))
                .andExpect(jsonPath("$.data[0].children[0].children[0].id").value(childId))
                .andExpect(jsonPath("$.data[0].children[0].children[0].level").value(3));
    }

    // ------------------------------------------------------------ 员工

    @Test
    @DisplayName("工号重复应被拒绝")
    void 工号重复() throws Exception {
        long organizationId = 创建企业(唯一编码("org"));
        String employeeNo = 唯一编码("E");
        创建员工(organizationId, employeeNo);

        perform(post("/api/v1/organizations/{organizationId}/employees", organizationId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"employeeNo":"%s","name":"李四"}
                                """.formatted(employeeNo)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMPLOYEE_NO_DUPLICATED"));
    }

    @Test
    @DisplayName("离职需二次确认，且确认后状态与日期可见")
    void 离职流程() throws Exception {
        long organizationId = 创建企业(唯一编码("org"));
        long employeeId = 创建员工(organizationId, 唯一编码("E"));

        perform(post(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}/onboard",
                        organizationId, employeeId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hiredAt\":\"2026-01-01\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));

        perform(post(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}/resign",
                        organizationId, employeeId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"resignedAt":"2026-09-30","reason":"个人原因","confirmed":false}
                                """))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));

        perform(post(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}/resign",
                        organizationId, employeeId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"resignedAt":"2026-09-30","reason":"个人原因","confirmed":true}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RESIGNED"))
                .andExpect(jsonPath("$.data.resignedAt").value("2026-09-30"));

        // 离职为终态：再次启用应被拒绝
        perform(post(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}/enable",
                        organizationId, employeeId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMPLOYEE_RESIGNED"));
    }

    @Test
    @DisplayName("离职日期早于入职日期应被拒绝")
    void 离职日期非法() throws Exception {
        long organizationId = 创建企业(唯一编码("org"));
        long employeeId = 创建员工(organizationId, 唯一编码("E"));

        perform(post(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}/onboard",
                        organizationId, employeeId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hiredAt\":\"2026-05-01\"}"))
                .andExpect(status().isOk());

        perform(post(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}/resign",
                        organizationId, employeeId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"resignedAt":"2026-04-30","reason":"个人原因","confirmed":true}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EMPLOYEE_RESIGN_DATE_INVALID"));
    }

    @Test
    @DisplayName("员工详情应包含部门列表、主部门标记与岗位名称")
    void 员工详情完整() throws Exception {
        long organizationId = 创建企业(唯一编码("org"));
        long departmentId = 创建根部门(organizationId, 唯一编码("tech"));
        long employeeId = 创建员工(organizationId, 唯一编码("E"));

        String positionBody = perform(
                        post("/api/v1/organizations/{organizationId}/positions", organizationId)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {"code":"%s","name":"高级后端工程师","level":5}
                                        """.formatted(唯一编码("p"))))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        long positionId = 提取Id(positionBody);

        perform(post(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}/onboard",
                        organizationId, employeeId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hiredAt\":\"2026-01-01\"}"))
                .andExpect(status().isOk());

        perform(patch(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}",
                        organizationId, employeeId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"positionId\":" + positionId + "}"))
                .andExpect(status().isOk());

        perform(post(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}/departments",
                        organizationId, employeeId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"departmentId":%d,"isPrimary":true,"joinedAt":"2026-01-01"}
                                """.formatted(departmentId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.primary").value(true))
                .andExpect(jsonPath("$.data.departmentName").value("技术中心"));

        perform(get(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}",
                        organizationId, employeeId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.positionName").value("高级后端工程师"))
                .andExpect(jsonPath("$.data.primaryDepartmentId").value(departmentId))
                .andExpect(jsonPath("$.data.departments.length()").value(1))
                .andExpect(jsonPath("$.data.departments[0].primary").value(true));
    }

    @Test
    @DisplayName("切换主部门时旧主部门标记应被自动清除")
    void 主部门唯一性() throws Exception {
        long organizationId = 创建企业(唯一编码("org"));
        long first = 创建根部门(organizationId, 唯一编码("tech"));
        long second = 创建根部门(organizationId, 唯一编码("sales"));
        long employeeId = 创建员工(organizationId, 唯一编码("E"));

        perform(post(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}/onboard",
                        organizationId, employeeId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hiredAt\":\"2026-01-01\"}"))
                .andExpect(status().isOk());

        perform(post(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}/departments",
                        organizationId, employeeId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"departmentId":%d,"isPrimary":true}
                                """.formatted(first)))
                .andExpect(status().isCreated());
        perform(post(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}/departments",
                        organizationId, employeeId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"departmentId":%d,"isPrimary":false}
                                """.formatted(second)))
                .andExpect(status().isCreated());

        perform(put(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}"
                                + "/departments/{departmentId}/primary",
                        organizationId, employeeId, second))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.primary").value(true));

        String detail = perform(get(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}",
                        organizationId, employeeId))
                .andExpect(jsonPath("$.data.primaryDepartmentId").value(second))
                .andExpect(jsonPath("$.data.departments.length()").value(2))
                .andReturn()
                .getResponse()
                .getContentAsString();
        // 不用 jsonPath("...[?(@.primary==true)].length()")：JsonPath 对不定路径是
        // 逐命中元素应用函数，length() 会退化成「对象的字段数」而不是命中条数。
        // 直接读命中集合，0 条或 2 条都会让下面的断言失败。
        List<Object> primaryDepartments =
                JsonPath.read(detail, "$.data.departments[?(@.primary==true)].departmentId");
        assertThat(primaryDepartments).hasSize(1);
        assertThat(((Number) primaryDepartments.get(0)).longValue()).isEqualTo(second);
    }

    @Test
    @DisplayName("移除员工部门归属后关系应消失")
    void 移除部门归属() throws Exception {
        long organizationId = 创建企业(唯一编码("org"));
        long departmentId = 创建根部门(organizationId, 唯一编码("tech"));
        long employeeId = 创建员工(organizationId, 唯一编码("E"));

        perform(post(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}/onboard",
                        organizationId, employeeId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hiredAt\":\"2026-01-01\"}"))
                .andExpect(status().isOk());
        perform(post(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}/departments",
                        organizationId, employeeId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"departmentId":%d,"isPrimary":true}
                                """.formatted(departmentId)))
                .andExpect(status().isCreated());

        perform(delete(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}"
                                + "/departments/{departmentId}",
                        organizationId, employeeId, departmentId))
                .andExpect(status().isOk());

        perform(get(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}/departments",
                        organizationId, employeeId))
                .andExpect(jsonPath("$.data.length()").value(0));

        // 重复移除应返回关系不存在
        perform(delete(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}"
                                + "/departments/{departmentId}",
                        organizationId, employeeId, departmentId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("EMPLOYEE_DEPARTMENT_NOT_FOUND"));
    }

    @Test
    @DisplayName("员工列表应支持按部门筛选")
    void 员工列表按部门筛选() throws Exception {
        long organizationId = 创建企业(唯一编码("org"));
        long departmentId = 创建根部门(organizationId, 唯一编码("tech"));
        String employeeNo = 唯一编码("E");
        long employeeId = 创建员工(organizationId, employeeNo);

        perform(post(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}/onboard",
                        organizationId, employeeId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hiredAt\":\"2026-01-01\"}"))
                .andExpect(status().isOk());
        perform(post(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}/departments",
                        organizationId, employeeId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"departmentId":%d,"isPrimary":false}
                                """.formatted(departmentId)))
                .andExpect(status().isCreated());

        perform(get("/api/v1/organizations/{organizationId}/employees", organizationId)
                        .param("departmentId", String.valueOf(departmentId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].employeeNo").value(employeeNo));
    }

    // ------------------------------------------------------------ 邀请

    @Test
    @DisplayName("发出邀请只返回一次令牌，列表响应不含令牌")
    void 邀请令牌只返回一次() throws Exception {
        long organizationId = 创建企业(唯一编码("org"));

        String body = perform(
                        post("/api/v1/organizations/{organizationId}/invitations", organizationId)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {"email":"lisi@acme.com","expiresInDays":7}
                                        """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String token = 提取字符串(body, "token");
        assertThat(token).isNotBlank();

        perform(get("/api/v1/organizations/{organizationId}/invitations", organizationId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].token").doesNotExist())
                .andExpect(jsonPath("$.data[0].email").value("lisi@acme.com"));
    }

    @Test
    @DisplayName("接受邀请应把员工置为在职并绑定会话账号（O-57：不再由请求体自报）")
    void 接受邀请() throws Exception {
        long organizationId = 创建企业(唯一编码("org"));
        long employeeId = 创建员工(organizationId, 唯一编码("E"));

        String body = perform(
                        post("/api/v1/organizations/{organizationId}/invitations", organizationId)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {"email":"lisi@acme.com","employeeId":%d,"expiresInDays":7}
                                        """.formatted(employeeId)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String token = 提取字符串(body, "token");

        // 接受邀请接口不在企业前缀下（决策 D28），由令牌确定企业；
        // ⚠️ 无请求体 —— 账号取自会话（O-57）
        perform(post("/api/v1/invitations/{token}/accept", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACCEPTED"));

        perform(get(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}",
                        organizationId, employeeId))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                // 绑定的必须是**当前会话账号**（含当前用户 id），而不是任何自报值
                .andExpect(jsonPath("$.data.userId").value(String.valueOf(currentUserId)));

        // 重复接受应被拒绝
        perform(post("/api/v1/invitations/{token}/accept", token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVITATION_ALREADY_ACCEPTED"));
    }

    @Test
    @DisplayName("接受邀请时请求体里的 userId 被忽略（O-57：不能把员工绑到别人的账号）")
    void 接受邀请不能自报绑定账号() throws Exception {
        long organizationId = 创建企业(唯一编码("org"));
        long employeeId = 创建员工(organizationId, 唯一编码("E"));

        String body = perform(
                        post("/api/v1/organizations/{organizationId}/invitations", organizationId)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {"email":"wangwu@acme.com","employeeId":%d,"expiresInDays":7}
                                        """.formatted(employeeId)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String token = 提取字符串(body, "token");

        // ⚠️ 攻击形态：请求体里塞一个**别人的** userId（999999999）。
        //    修复前这会把员工绑到 999999999 的账号上（越权且无现象）；
        //    现在契约里已没有该字段 —— 它被忽略，绑定仍然只认会话。
        perform(post("/api/v1/invitations/{token}/accept", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"999999999\"}"))
                .andExpect(status().isOk());

        perform(get(
                        "/api/v1/organizations/{organizationId}/employees/{employeeId}",
                        organizationId, employeeId))
                // 绑到会话账号，**不是**请求体里那个
                .andExpect(jsonPath("$.data.userId").value(String.valueOf(currentUserId)));
    }

    @Test
    @DisplayName("未知邀请令牌应返回邀请不存在")
    void 未知邀请令牌() throws Exception {
        perform(post("/api/v1/invitations/{token}/accept", "tok-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVITATION_NOT_FOUND"));
    }

    @Test
    @DisplayName("撤销邀请后不可再接受")
    void 撤销邀请() throws Exception {
        long organizationId = 创建企业(唯一编码("org"));

        String body = perform(
                        post("/api/v1/organizations/{organizationId}/invitations", organizationId)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"email\":\"lisi@acme.com\"}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String token = 提取字符串(body, "token");
        long invitationId = 提取Id(body);

        perform(post(
                        "/api/v1/organizations/{organizationId}/invitations/{invitationId}/revoke",
                        organizationId, invitationId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REVOKED"));

        perform(post("/api/v1/invitations/{token}/accept", token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVITATION_REVOKED"));
    }

    // ------------------------------------------------------------ 双层隔离

    @Test
    @DisplayName("同租户下 A 企业的部门不应出现在 B 企业")
    void 同租户跨企业隔离() throws Exception {
        long orgA = 创建企业(唯一编码("org"));
        long orgB = 创建企业(唯一编码("org"));
        long departmentOfA = 创建根部门(orgA, 唯一编码("tech"));

        // 用 B 企业前缀访问 A 企业的部门：应报不存在而不是返回数据
        perform(patch(
                        "/api/v1/organizations/{organizationId}/departments/{departmentId}",
                        orgB, departmentOfA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"越权改名\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("DEPARTMENT_NOT_FOUND"));

        perform(get("/api/v1/organizations/{organizationId}/departments", orgB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));

        // A 企业自身仍可正常访问
        perform(get("/api/v1/organizations/{organizationId}/departments", orgA))
                .andExpect(jsonPath("$.data.length()").value(1));
    }

    // ------------------------------------------------------------ 模块启停

    @Test
    @DisplayName("模块禁用后写操作被拒、读操作放行")
    void 模块禁用守卫() throws Exception {
        long organizationId = 创建企业(唯一编码("org"));

        // 覆盖模块注册状态，模拟 nexora.modules.organization.enabled=false
        切换模块启用状态(false);
        try {
            perform(get("/api/v1/organizations/{id}", organizationId))
                    .andExpect(status().isOk());

            perform(post("/api/v1/organizations/{organizationId}/departments",
                            organizationId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"code":"%s","name":"禁用期间不应创建"}
                                    """.formatted(唯一编码("blocked"))))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("MODULE_DISABLED"));

            // 接受邀请的接口不在企业前缀下，也必须被守卫覆盖
            perform(post("/api/v1/invitations/{token}/accept", "tok-any"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("MODULE_DISABLED"));
        } finally {
            // 恢复，避免影响同一上下文中的其它用例
            切换模块启用状态(true);
        }
    }

    private void 切换模块启用状态(boolean enabled) {
        moduleRegistry
                .find("organization")
                .ifPresent(module -> moduleRegistry.register(module.withEnabled(enabled)));
    }
}
