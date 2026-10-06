package com.nexora.resource;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.core.tenant.TenantContext;
import com.nexora.resource.domain.model.ApplicationKey;
import com.nexora.resource.domain.model.ResourceApplication;
import com.nexora.resource.domain.repository.ResourceApplicationRepository;
import com.nexora.server.domain.model.HostAddress;
import com.nexora.server.domain.model.Server;
import com.nexora.server.domain.model.ServerEnvironment;
import com.nexora.server.domain.model.ServerName;
import com.nexora.server.domain.model.SshPort;
import com.nexora.server.domain.model.SshUser;
import com.nexora.server.domain.repository.ServerRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

/**
 * M11 API 层集成测试（<strong>真实登录 + 真实权限拦截</strong>）。
 *
 * <h2>⚠️⚠️ 本类覆盖的是「契约承诺的<u>状态码</u>」，而那是单测测不到的</h2>
 * <p>{@code 04-api-contract.md} §四 逐条承诺了错误码与 HTTP 状态码
 * （428 需确认 / 409 乐观锁 / 404 不存在 / 403 权限 / 502 上游失败），
 * 而<strong>它们全都要经过真实的拦截器与异常处理器</strong>才成立 ——
 * 单测直接调 Service 会**绕过**这两层。
 *
 * <p>⚠️ 本模块的收尾审计发现过一类静默缺陷：
 * 「契约写了某端点而实现没有」「409 的 {@code data} 不带 {@code version}」——
 * <strong>本类正是那类缺陷的落点</strong>。
 *
 * <h2>⚠️ 本类的重点是「门在哪里」而不是「门后面能不能连上」</h2>
 * <p>真正的发现与容器操作需要一台真实的 SSH 服务器，
 * 而那是 {@code 09-test-plan.md} §3.7 的范围。
 * <p>但<strong>权限门、二次确认门、乐观锁门、存在性门都在传输之前</strong> ——
 * 因此可以用「越过门之后落到下一个错误」来证明<strong>门确实被越过了</strong>：
 * <ul>
 *   <li>{@link #删除容器未确认时返回428} —— 用一个<strong>不存在</strong>的容器 id，
 *       仍然得到 428：这证明「确认检查」<strong>排在「查容器」之前</strong>，
 *       而不只是「某个地方返回了 428」；</li>
 *   <li>{@link #删除不存在的容器带确认时返回404} —— 补上确认后落到 404，
 *       两件事合起来才是完整的证明。</li>
 * </ul>
 *
 * <h2>⚠️ 权限断言用低权限角色，不给「全权限账号」</h2>
 * <p>{@code TENANT_MEMBER} 只持有 {@code resource:view}
 * （{@code IamPermissionCatalog} 刻意<strong>只给 view 而不给 "resource:" 前缀</strong>）——
 * 因此它能读、<strong>不能</strong>触发发现 / 操作容器 / 清理 / 关联。
 * 给全权限会让拦截形同虚设。
 */
class ResourceApiIntegrationTest extends AuthenticatedApiIntegrationTest {

    /** 租户 A。 */
    private static final long TENANT_A = 9_921_001L;

    /** 一个必定不存在的标识（用来验证「不存在」这一类）。 */
    private static final long MISSING_ID = 999_999_999L;

    @Autowired
    private ServerRepository serverRepository;

    @Autowired
    private ResourceApplicationRepository applicationRepository;

    @BeforeEach
    void 设置租户上下文() {
        TenantContext.set(String.valueOf(TENANT_A));
    }

    @AfterEach
    void 清理租户上下文() {
        TenantContext.clear();
    }

    // ────────────────────────────────────────────────────────────
    // 鉴权与权限
    // ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("未登录访问资源清单返回 401")
    void 未登录返回401() throws Exception {
        mockMvc.perform(get("/api/v1/resources/containers")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/resources/applications")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("TENANT_MEMBER 能读资源（两个列表都是 200）")
    void 普通成员能读资源() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_MEMBER");

        perform(get("/api/v1/resources/containers")).andExpect(status().isOk());
        perform(get("/api/v1/resources/applications")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("⚠️ TENANT_MEMBER 只有 view：触发发现 / 操作容器 / 清理 / 关联全部 403")
    void 普通成员不能做写操作() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_MEMBER");

        // ⚠️ 刻意**只给 resource:view**，不给 "resource:" 前缀 ——
        //    给前缀等于让普通成员默认获得「停掉生产容器」的能力
        perform(post("/api/v1/servers/1/discovery-runs"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        perform(post("/api/v1/resource-containers/1/stop")).andExpect(status().isForbidden());
        perform(post("/api/v1/resource-containers/1/start")).andExpect(status().isForbidden());
        perform(post("/api/v1/resource-containers/1/restart")).andExpect(status().isForbidden());
        perform(delete("/api/v1/resource-containers/1?confirmed=true"))
                .andExpect(status().isForbidden());
        perform(post("/api/v1/servers/1/clean?confirmed=true")).andExpect(status().isForbidden());

        perform(put("/api/v1/resource-applications/1/project")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"projectId\":1,\"version\":0}"))
                .andExpect(status().isForbidden());

        // ⚠️ 日志与详情是**独立权限点** —— 它们从被管的机器上取原始数据
        //    （日志可能含密码、inspect 的 Config.Env 经常有密码）
        perform(get("/api/v1/resource-containers/1/logs")).andExpect(status().isForbidden());
        perform(get("/api/v1/resource-containers/1/inspect")).andExpect(status().isForbidden());
    }

    // ────────────────────────────────────────────────────────────
    // 二次确认（428）—— 契约 §五
    // ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("⚠️⚠️ 删除容器未确认时返回 428，且**用不存在的 id 也得到 428**")
    void 删除容器未确认时返回428() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");

        // ⚠️ 这个 id **不存在** —— 而它仍然返回 428 而不是 404。
        //    这证明「确认检查」排在「查容器」之前（OperationService.remove 里
        //    requireConfirmed 在 requireContainer 之前）。
        //    只断言「某个请求返回 428」区分不出「策略拦住了」与「根本没走到那一步」。
        perform(delete("/api/v1/resource-containers/" + MISSING_ID))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));
    }

    @Test
    @DisplayName("⚠️ 428 用的是**平台统一码**，不是模块自造的前缀")
    void 二次确认用的是平台错误码() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");

        // M10 在这一处踩过：新造了 SERVER_CONFIRMATION_REQUIRED，
        // 而平台早有 CONFIRMATION_REQUIRED —— 同一个 428 两个 code
        // 会让前端为同一件事写两套分支（硬约束 ②）
        perform(post("/api/v1/resource-containers/" + MISSING_ID + "/rebuild"))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));

        perform(post("/api/v1/servers/" + MISSING_ID + "/clean"))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));
    }

    @Test
    @DisplayName("删除不存在的容器、带确认时返回 404（越过确认门后落到存在性门）")
    void 删除不存在的容器带确认时返回404() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");

        perform(delete("/api/v1/resource-containers/" + MISSING_ID + "?confirmed=true"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    // ────────────────────────────────────────────────────────────
    // 乐观锁（409）—— 契约 §3.5
    // ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("⚠️ 关联项目时版本不对返回 409，且 data 里带 {version}")
    void 关联时版本冲突返回409并带版本() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");
        long applicationId = newApplication();

        perform(put("/api/v1/resource-applications/" + applicationId + "/project")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"projectId\":1,\"version\":999}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESOURCE_VERSION_CONFLICT"))
                // ⚠️ 契约 §四承诺「data 带 {version}」——
                //    初版实现**不带**（因为构造冲突异常的那一处是死代码），
                //    前端因此只能整页重载、无法就地重试。
                .andExpect(jsonPath("$.data.version").value(0));
    }

    @Test
    @DisplayName("⚠️ 取消关联时**缺少** version 返回 400（与「版本过期」的 409 是两件事）")
    void 取消关联缺版本返回400() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");
        long applicationId = newApplication();

        // ⚠️ 这里**刻意断言 400 而不是 409** —— 它与 M10 **不一致**，而且已登记：
        //    · M11：`@RequestParam Long version`（必填）+ `ConfirmLinkRequest.version`
        //      带 `@NotNull` → 缺参数是**请求不完整** → **400**
        //    · M10：`@RequestParam(required = false) Long version` → 缺参数落到
        //      `requireVersion(null, …)` → **409**（「缺少版本号，乐观锁需要它」）
        //
        //    两者都自洽，但**同一个语义给出两个状态码**，前端要为同一件事写两套分支。
        //    ⚠️ 未改任何一边：M11 的 400 更贴合 REST（请求不完整 ≠ 状态冲突），
        //    且 `ConfirmLinkRequest` 的 javadoc 明确写着这个取舍。
        //    **已记入 `04-api-contract.md` §八 与 `ROADMAP.md`（TD-9）。**
        perform(delete("/api/v1/resource-applications/" + applicationId + "/project"))
                .andExpect(status().isBadRequest());
    }

    // ────────────────────────────────────────────────────────────
    // 存在性（404）
    // ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("不存在的服务器返回 404 RESOURCE_SERVER_NOT_FOUND（由 M10 的门面给出）")
    void 不存在的服务器返回404() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");

        perform(get("/api/v1/servers/" + MISSING_ID + "/resources"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_SERVER_NOT_FOUND"));
        perform(get("/api/v1/servers/" + MISSING_ID + "/processes"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_SERVER_NOT_FOUND"));
        perform(get("/api/v1/servers/" + MISSING_ID + "/discovery-runs"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("不存在的发现轮次返回 404 RESOURCE_DISCOVERY_NOT_FOUND")
    void 不存在的轮次返回404() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");

        perform(get("/api/v1/discovery-runs/" + MISSING_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_DISCOVERY_NOT_FOUND"));
    }

    @Test
    @DisplayName("⚠️ 不存在的路径返回 404 而不是 500（兜底 handler 不得吞掉它）")
    void 不存在的路径返回404而不是500() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");

        // M10 在这一处踩过：@ExceptionHandler(Exception.class) 会把
        // NoResourceFoundException 也变成 500 —— 前端会把「URL 拼错」
        // 提示成「服务器错误」，而爬虫会持续制造假 5xx 告警
        perform(get("/api/v1/resource-does-not-exist"))
                .andExpect(status().isNotFound());
    }

    // ────────────────────────────────────────────────────────────
    // 跨租户（**不报错，只是空**）
    // ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("另一个租户看不到本租户的服务器（404 而不是 403 —— 存在性不外泄）")
    void 跨租户看不到服务器() throws Exception {
        // ⚠️ 必须先建立**本租户**的会话 —— `建立额外会话` 只临时切换令牌，
        //    结束后恢复「之前的」令牌（此处若没有本租户会话，恢复的是 null → 401）。
        //    初稿漏了这一行，得到 401 而不是 200。
        建立已登录会话(TENANT_A, "TENANT_OWNER");
        long serverId = newServer();
        String otherTenantToken = 建立额外会话(TENANT_A + 1, "TENANT_OWNER");

        perform(get("/api/v1/servers/" + serverId + "/resources")).andExpect(status().isOk());

        // ⚠️ 用另一个租户的会话查同一台服务器 —— 得到 404。
        //    若返回 403，就等于告诉对方「这个 id 存在」（存在性外泄）
        performAs(otherTenantToken, get("/api/v1/servers/" + serverId + "/resources"))
                .andExpect(status().isNotFound());
    }

    // ────────────────────────────────────────────────────────────
    // 夹具
    // ────────────────────────────────────────────────────────────

    /**
     * 造一台服务器（**M10 的对象**）。
     *
     * <p>⚠️ M11 的表有指向 {@code infra.server (tenant_id, id)} 的复合外键，
     * 而「服务器」的定义属于 M10 —— 因此用 M10 的仓储而不是手拼 SQL。
     *
     * @return 服务器标识
     */
    private long newServer() {
        Server server = new Server(
                TENANT_A, new ServerName("it-api-01"), new HostAddress("10.0.0.11"),
                new SshPort(22), new SshUser("deploy"), ServerEnvironment.DEV, null);
        return serverRepository.insert(server).id();
    }

    /**
     * 造一个「未关联」的应用（乐观锁用例要用它）。
     *
     * @return 应用标识
     */
    private long newApplication() {
        long serverId = newServer();
        ResourceApplication application = applicationRepository.insert(new ResourceApplication(
                TENANT_A, serverId, ApplicationKey.ofCompose("dify"), "dify", "it-api"));
        return application.id();
    }
}
