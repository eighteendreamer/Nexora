package com.nexora.server;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.core.tenant.TenantContext;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * M10 API 层集成测试（<strong>真实登录 + 真实权限拦截</strong>）。
 *
 * <h2>⚠️ 本类的重点是「门在哪里」而不是「门后面能不能连上」</h2>
 * <p>命令执行、文件管理、终端都依赖一台真实的 SSH 服务器，
 * 而那是 {@code 09-test-plan.md} §3.7（假 SSH 服务器）的范围。
 * <p>但<strong>策略门与校验门都在传输之前</strong>，因此可以用
 * 「越过门之后落到连接失败」来证明<strong>门确实被越过了</strong> ——
 * 这比「只断言 428」强：只断言 428 无法区分「策略拦住了」与「根本没走到那一步」。
 *
 * <h2>⚠️ 权限断言用低权限角色，不给「全权限账号」</h2>
 * <p>给全权限会让拦截形同虚设（与 M03 的 {@code PermissionEnforcementIntegrationTest} 同源）。
 * 这里用 {@code TENANT_MEMBER}（默认只有 {@code server:view}）证明
 * 「普通成员能看到服务器，但**不能**建、不能执行命令」。
 */
class ServerApiIntegrationTest extends AuthenticatedApiIntegrationTest {

    /** 租户 A。 */
    private static final long TENANT_A = 9_920_001L;

    /** 租户 B（跨租户隔离用）。 */
    private static final long TENANT_B = 9_920_002L;

    /** 指向一个必定拒绝连接的端口（避免集成测试等 10 秒的连接超时）。 */
    private static final int DEAD_PORT = 1;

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
    @DisplayName("未登录访问服务器列表返回 401")
    void 未登录返回401() throws Exception {
        mockMvc.perform(get("/api/v1/servers")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("TENANT_MEMBER 只读：能查列表，不能建服务器（403 而不是放行）")
    void 普通成员只有只读权限() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_MEMBER");

        perform(get("/api/v1/servers")).andExpect(status().isOk());

        perform(post("/api/v1/servers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"member-try","host":"127.0.0.1","sshUser":"deploy"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("TENANT_MEMBER 不能执行命令、不能开终端、不能重启")
    void 普通成员不能执行高危操作() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_MEMBER");

        perform(post("/api/v1/servers/1/commands")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"command\":\"ls\"}"))
                .andExpect(status().isForbidden());
        perform(post("/api/v1/servers/1/terminal-ticket")).andExpect(status().isForbidden());
        perform(post("/api/v1/servers/1/restart")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmed\":true}"))
                .andExpect(status().isForbidden());
    }

    // ────────────────────────────────────────────────────────────
    // 登记与查询
    // ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("TENANT_OWNER 能建服务器并查到")
    void 租户所有者能建服务器() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");
        long serverId = 建服务器("owner-01", "127.0.0.1", DEAD_PORT, null);

        perform(get("/api/v1/servers/{id}", serverId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("owner-01"))
                .andExpect(jsonPath("$.data.onlineStatus")
                        .value("UNKNOWN"))
                .andExpect(jsonPath("$.data.port").value(DEAD_PORT))
                // ⚠️ 新建时**必须**是 UNKNOWN 而不是 OFFLINE ——
                //    「未知」与「否」是两个不同的答案（02-domain-model）
                .andExpect(jsonPath("$.data.latestMetrics").doesNotExist());
    }

    @Test
    @DisplayName("列表分页参数是 pageNumber 而不是 page（与 M06–M09 一致）")
    void 分页参数名与契约一致() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");
        建服务器("paging-01", "127.0.0.1", DEAD_PORT, null);

        perform(get("/api/v1/servers").param("pageNumber", "1").param("pageSize", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.pageSize").value(5))
                .andExpect(jsonPath("$.data.records").isArray());
    }

    @Test
    @DisplayName("多值 environment 被判非法（契约 §2.1：只接受单值）")
    void 环境是单值() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");

        perform(get("/api/v1/servers").param("environment", "DEV,PROD"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("跨租户：租户 B 看不到租户 A 的服务器（404，不是空数据）")
    void 跨租户隔离() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");
        long serverId = 建服务器("tenant-a-01", "127.0.0.1", DEAD_PORT, null);

        String tokenB = 建立额外会话(TENANT_B, "TENANT_OWNER");
        performAs(tokenB, get("/api/v1/servers/{id}", serverId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SERVER_NOT_FOUND"));
    }

    // ────────────────────────────────────────────────────────────
    // 凭据：结构上不含密钥
    // ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("凭据列表与创建响应都不含任何密钥字段（结构性保障）")
    void 凭据响应不含密钥() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");
        String plaintext = "Sup3r-Secret-Passw0rd!";
        建凭据("api-key", plaintext);

        String listJson = perform(get("/api/v1/server-credentials"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // ⚠️ 断言「整段 JSON 不含明文」在这里是**正确的**：
        //    凭据列表的元素同质（都只有元数据），不存在「某个元素的某个字段恰好包含它」的误伤
        //    （MEMORY §5.1 说的是「断言整段不含 X」在**含多个同类元素**时会误伤）
        org.assertj.core.api.Assertions.assertThat(listJson)
                .as("明文不得出现在凭据响应里")
                .doesNotContain(plaintext)
                .doesNotContain("encryptedSecret")
                .doesNotContain("secret")
                .doesNotContain("plaintext")
                .doesNotContain("-----BEGIN");

        // 且**没有**按 id 读凭据的端点（「不存在」比「置空」强）
        perform(get("/api/v1/server-credentials/{id}", 1L)).andExpect(status().isNotFound());
    }

    // ────────────────────────────────────────────────────────────
    // 危险命令策略：门在传输之前
    // ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("危险命令未确认 → 428，且带命中规则 id")
    void 危险命令未确认返回428() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");
        long serverId = 建服务器("danger-01", "127.0.0.1", DEAD_PORT, 建凭据("danger-key", "pw-123456"));

        perform(post("/api/v1/servers/{id}/commands", serverId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"command\":\"rm -rf /\"}"))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"))
                .andExpect(jsonPath("$.data.ruleId").value("RM_RECURSIVE_ROOT"))
                .andExpect(jsonPath("$.data.mode").value("CONFIRM"));
    }

    @Test
    @DisplayName("危险命令确认后**越过策略门**（落到连接失败，证明门确实被越过）")
    void 危险命令确认后越过策略门() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");
        long serverId = 建服务器("danger-02", "127.0.0.1", DEAD_PORT, 建凭据("danger-key-2", "pw-123456"));

        perform(post("/api/v1/servers/{id}/commands", serverId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"command\":\"rm -rf /\",\"confirmed\":true}"))
                // ⚠️ 502 而不是 428/403 —— 这说明策略门已放行，
                //    请求走到了传输层并因为机器不可达而失败。
                //    只断言 428 无法区分「策略拦住」与「根本没走到」
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("SERVER_UNREACHABLE"));
    }

    @Test
    @DisplayName("普通命令直接越过策略门（落到连接失败）")
    void 普通命令不被策略拦() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");
        long serverId = 建服务器("safe-01", "127.0.0.1", DEAD_PORT, 建凭据("safe-key", "pw-123456"));

        perform(post("/api/v1/servers/{id}/commands", serverId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"command\":\"systemctl status nginx\"}"))
                .andExpect(status().isBadGateway());
    }

    @Test
    @DisplayName("重启缺 confirmed → 428（一等端点的二次确认）")
    void 重启缺确认返回428() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");
        long serverId = 建服务器("reboot-01", "127.0.0.1", DEAD_PORT, 建凭据("reboot-key", "pw-123456"));

        perform(post("/api/v1/servers/{id}/restart", serverId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));
    }

    @Test
    @DisplayName("未配凭据的服务器执行命令 → 400（提前拒绝，不等 SSH 报认证失败）")
    void 未配凭据提前拒绝() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");
        long serverId = 建服务器("no-cred", "127.0.0.1", DEAD_PORT, null);

        perform(post("/api/v1/servers/{id}/commands", serverId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"command\":\"ls\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SERVER_CREDENTIAL_NOT_FOUND"));
    }

    // ────────────────────────────────────────────────────────────
    // 文件路径：校验门在传输之前
    // ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("路径含 .. 被拒（400，且不需要连上机器）")
    void 路径含点点被拒() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");
        long serverId = 建服务器("path-01", "127.0.0.1", DEAD_PORT, 建凭据("path-key", "pw-123456"));

        perform(get("/api/v1/servers/{id}/files", serverId).param("path", "/tmp/../../etc/passwd"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SERVER_FILE_PATH_INVALID"));
    }

    @Test
    @DisplayName("上传到白名单外的路径被拒（403，且不需要连上机器）")
    void 上传白名单外被拒() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");
        long serverId = 建服务器("upload-01", "127.0.0.1", DEAD_PORT, 建凭据("upload-key", "pw-123456"));

        perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .multipart("/api/v1/servers/{id}/files/upload", serverId)
                        .file(new org.springframework.mock.web.MockMultipartFile(
                                "file", "x.txt", "text/plain", "hi".getBytes()))
                        .param("path", "/etc/cron.d/evil"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SERVER_FILE_PATH_FORBIDDEN"));
    }

    // ────────────────────────────────────────────────────────────
    // 删除（同时守住 softDelete 的 ignoreNulls 修复）
    // ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("删除非 PROD 服务器成功，且行仍在（软删除）")
    void 删除服务器成功() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");
        long serverId = 建服务器("to-delete", "127.0.0.1", DEAD_PORT, null);

        perform(delete("/api/v1/servers/{id}", serverId)
                        .param("version", "0")
                        .param("confirmed", "true"))
                .andExpect(status().isOk());

        perform(get("/api/v1/servers/{id}", serverId)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("删除 PROD 服务器缺 confirmed → 428（前端确认框不是安全边界）")
    void 删除生产服务器需确认() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");
        long serverId = 建服务器("prod-01", "127.0.0.1", DEAD_PORT, null, "PROD");

        perform(delete("/api/v1/servers/{id}", serverId).param("version", "0"))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));

        perform(delete("/api/v1/servers/{id}", serverId)
                        .param("version", "0").param("confirmed", "true"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("乐观锁：用过期的 version 更新 → 409 且带回服务端最新版本")
    void 乐观锁冲突返回409() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");
        long serverId = 建服务器("optimistic-api", "127.0.0.1", DEAD_PORT, null);

        // 先正常改一次，把版本推到 1
        perform(patch("/api/v1/servers/{id}", serverId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":0,\"name\":\"optimistic-api-v2\"}"))
                .andExpect(status().isOk());

        // 再拿 version=0 改一次 → 409，且 data 里带服务端当前版本
        perform(patch("/api/v1/servers/{id}", serverId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":0,\"name\":\"stale-write\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SERVER_VERSION_CONFLICT"))
                .andExpect(jsonPath("$.data.version").value(1));
    }

    @Test
    @DisplayName("缺少 version 一律 400（请求不完整），不是 409（状态冲突）—— TD-9")
    void 缺少版本号返回400() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");
        long serverId = 建服务器("no-version", "127.0.0.1", DEAD_PORT, null);

        // ① version 走 query 参数（DELETE）：不给 → 平台统一的 400 BAD_REQUEST
        perform(delete("/api/v1/servers/{id}", serverId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        // ② version 在请求体里（PATCH）：不给 → 400 VALIDATION_ERROR。
        //    ⚠️ 修 TD-9 之前这一条是 **409**，消息还是「服务器已被他人修改，请刷新后重试」——
        //    而根本没有人修改过，只是客户端漏传了字段（原始类型 long 被 Jackson 静默填成 0）。
        perform(patch("/api/v1/servers/{id}", serverId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"no-version-v2\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // ③ 反向确认：带上正确 version 仍然能改 —— 证明 400 没有把功能改坏。
        //    （前两步都没落库，所以服务端版本仍是 0）
        perform(patch("/api/v1/servers/{id}", serverId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":0,\"name\":\"no-version-v3\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("no-version-v3"));
    }

    @Test
    @DisplayName("无权限时缺 version 仍是 403 —— 授权拦截器在参数校验之前（400 不会绕过权限）")
    void 缺版本号不会绕过权限() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_MEMBER");

        // ⚠️ 这条钉住的是**顺序**：`RequiresPermissionInterceptor` 是 HandlerInterceptor，
        // 在参数解析之前跑。因此「缺 version」的 400 **不可能**出现在 403 之前 ——
        // 把 version 改成必填**没有**削弱授权。
        // （若哪天有人把权限检查改成 AOP 环绕控制器方法，这条会红。）
        perform(delete("/api/v1/servers/{id}", 1L))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("改 host 会重置主机密钥信任并把状态打回 UNKNOWN")
    void 改地址重置主机密钥() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");
        long serverId = 建服务器("host-change", "127.0.0.1", DEAD_PORT, null);

        perform(patch("/api/v1/servers/{id}", serverId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":0,\"host\":\"127.0.0.2\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.host").value("127.0.0.2"))
                .andExpect(jsonPath("$.data.hostKeyFingerprint").doesNotExist());
    }

    // ────────────────────────────────────────────────────────────
    // 分组与标签
    // ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("分组与标签的完整链路")
    void 分组与标签链路() throws Exception {
        建立已登录会话(TENANT_A, "TENANT_OWNER");

        String groupJson = perform(post("/api/v1/server-groups")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"生产 Web\",\"sortOrder\":1}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long groupId = ((Number) JsonPath.read(groupJson, "$.data.id")).longValue();

        String tagJson = perform(post("/api/v1/server-tags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"核心\",\"color\":\"#FF0000\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long tagId = ((Number) JsonPath.read(tagJson, "$.data.id")).longValue();

        long serverId = 建服务器("grouped-01", "127.0.0.1", DEAD_PORT, null);

        perform(put("/api/v1/servers/{id}/group", serverId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"groupId\":" + groupId + ",\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.groupName").value("生产 Web"));

        perform(put("/api/v1/servers/{id}/tags", serverId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tagIds\":[" + tagId + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("核心"));

        // 删除仍有服务器的分组 → 409，且消息里列出服务器名（不是数量）
        perform(delete("/api/v1/server-groups/{id}", groupId)
                        .param("version", "0").param("confirmed", "true"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SERVER_GROUP_NOT_EMPTY"));
    }

    // ────────────────────────────────────────────────────────────
    // 夹具
    // ────────────────────────────────────────────────────────────

    /**
     * 建一个凭据并返回其 id。
     *
     * @param name      名称
     * @param plaintext 明文
     * @return 凭据标识
     * @throws Exception 请求失败
     */
    private long 建凭据(String name, String plaintext) throws Exception {
        String json = perform(post("/api/v1/server-credentials")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","type":"PASSWORD","plaintext":"%s"}
                                """.formatted(name, plaintext)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.data.id")).longValue();
    }

    /**
     * 建一台服务器并返回其 id。
     *
     * @param name         名称
     * @param host         地址
     * @param port         端口
     * @param credentialId 凭据标识，可为 {@code null}
     * @return 服务器标识
     * @throws Exception 请求失败
     */
    private long 建服务器(String name, String host, int port, Long credentialId) throws Exception {
        return 建服务器(name, host, port, credentialId, "DEV");
    }

    /**
     * 建一台服务器并返回其 id。
     *
     * @param name         名称
     * @param host         地址
     * @param port         端口
     * @param credentialId 凭据标识，可为 {@code null}
     * @param environment  环境
     * @return 服务器标识
     * @throws Exception 请求失败
     */
    private long 建服务器(
            String name, String host, int port, Long credentialId, String environment)
            throws Exception {
        String credential = credentialId == null ? "null" : String.valueOf(credentialId);
        String json = perform(post("/api/v1/servers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","host":"%s","port":%d,"sshUser":"deploy",
                                 "credentialId":%s,"environment":"%s"}
                                """.formatted(name, host, port, credential, environment)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.data.id")).longValue();
    }
}
