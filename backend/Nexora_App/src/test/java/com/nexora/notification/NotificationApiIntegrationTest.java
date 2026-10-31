package com.nexora.notification;

import com.jayway.jsonpath.JsonPath;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.core.security.secret.SecretCipher;
import com.nexora.core.tenant.TenantContext;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.NotificationPreference;
import com.nexora.notification.domain.model.NotificationProvider;
import com.nexora.notification.domain.model.NotificationTemplate;
import com.nexora.notification.domain.model.PreferenceCategory;
import com.nexora.notification.domain.model.ProviderConfig;
import com.nexora.notification.domain.model.TemplateCode;
import com.nexora.notification.domain.repository.NotificationPreferenceRepository;
import com.nexora.notification.domain.repository.NotificationProviderRepository;
import com.nexora.notification.domain.repository.NotificationTemplateRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

/**
 * M20 API 层集成测试（{@code 09-test-plan.md} §4.4 用例 119–140）。
 *
 * <h2>⚠️⚠️ 本类覆盖的是「契约承诺的<u>状态码</u>」，而那是单测测不到的</h2>
 * <p>{@code 04-api-contract.md} §四 逐条承诺了错误码与 HTTP 状态码
 * （401 / 403 / 404 / 409 / 428），而它们<strong>全都要经过真实的拦截器与异常处理器</strong>
 * 才成立 —— 单测直接调 Service 会<strong>绕过</strong>这两层（{@code MEMORY.md} 2.15）。
 *
 * <h2>⚠️ 权限断言用低权限角色，不给「全权限账号」</h2>
 * <p>{@code TENANT_MEMBER} 只持有 {@code notification:preference}
 * （{@code IamPermissionCatalog} 刻意<strong>只给全等而不给 "notification:" 前缀</strong>）——
 * 因此它能改自己的偏好、<strong>不能</strong>读模板清单 / 发通知 / 改配置。
 * 给全权限会让拦截形同虚设。
 *
 * <h2>⚠️⚠️ 实测证明：授权检查<u>早于</u>参数解析</h2>
 * <p>用例 139：{@code TENANT_MEMBER} 调「建 Provider」<strong>不带</strong> {@code confirmed}
 * 时得到 {@code 403}（而不是 {@code 428}）—— 这证明权限门排在二次确认门<strong>之前</strong>
 * （{@code MEMORY.md} 2.19）。若哪天变成 428，说明拦截顺序被改了。
 *
 * <h2>⚠️ 收件箱的 5 个端点没有权限点</h2>
 * <p>它们是<strong>登录用户的固有能力</strong>（{@code 04} §1.1）——
 * 因此 {@code TENANT_MEMBER} 也能调通，且「不存在的 id」得到的是 {@code 404}
 * 而不是 {@code 403}。这正是「收件箱没有权限点」这条设计的<strong>可观测证据</strong>。
 *
 * <h2>⚠️ 本类<u>不做</u>的两件事（如实登记，不冒充已覆盖）</h2>
 * <ul>
 *   <li><strong>用例 136（Webhook 目标落在私网 → 400）</strong>：
 *       {@code NOTIFICATION_WEBHOOK_TARGET_BLOCKED} 目前<strong>没有抛出点</strong> ——
 *       第 2 道闸（解析后校验 IP）在发送适配器里，而
 *       <strong>SMTP / Webhook 适配器尚未实现</strong>（{@code domain/port} 只有端口接口）。
 *       该用例要等适配器落地后补。</li>
 *   <li><strong>用例 140（端点 3/4 用 POST 而非 PATCH）</strong>：
 *       已由 {@code RouteRegistrationTest} 在模块内断言路由方法，不在本类重复。</li>
 * </ul>
 */
@DisplayName("M20 API 层集成测试（09-test-plan §4.4 用例 119–140）")
class NotificationApiIntegrationTest extends AuthenticatedApiIntegrationTest {

    /** 测试租户。 */
    private static final long TENANT = 9_921_101L;

    /** 一个必定不存在的标识（验证「不存在」这一类）。 */
    private static final long MISSING_ID = 999_999_999L;

    /** 收件人（⚠️ 刻意**不是**当前登录用户 —— 用于验证收件箱的跨用户防线）。 */
    private static final long RECIPIENT = 7_700_001L;

    private static final Instant AT = Instant.parse("2026-10-10T04:00:00Z");

    private static final TemplateCode CODE = new TemplateCode("task.assigned");

    @Autowired
    private NotificationTemplateRepository templateRepository;

    @Autowired
    private NotificationProviderRepository providerRepository;

    @Autowired
    private NotificationPreferenceRepository preferenceRepository;

    /** ⚠️ 断言「库里存的是密文」要用它解密回来（只断言「不像明文」挡不住哈希/随机串）。 */
    @Autowired
    private SecretCipher secretCipher;

    @BeforeEach
    void 设置租户上下文() {
        TenantContext.set(String.valueOf(TENANT));
    }

    @AfterEach
    void 清理租户上下文() {
        TenantContext.clear();
    }

    // ═════════════════════════════════════════════════════════════
    // §4.4 鉴权与权限（用例 119–125、139）
    // ═════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("§4.4 鉴权与权限（用例 119–125、139）")
    class 鉴权与权限 {

        @Test
        @DisplayName("用例 119：未登录访问任意端点返回 401")
        void 未登录返回401() throws Exception {
            mockMvc.perform(get("/api/v1/notifications")).andExpect(status().isUnauthorized());
            mockMvc.perform(get("/api/v1/notification-templates"))
                    .andExpect(status().isUnauthorized());
            mockMvc.perform(get("/api/v1/notification-workflows"))
                    .andExpect(status().isUnauthorized());
            mockMvc.perform(get("/api/v1/notification-providers"))
                    .andExpect(status().isUnauthorized());
            mockMvc.perform(get("/api/v1/notification-preferences"))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("⚠️ 用例 120–124：TENANT_MEMBER 缺少 view / send / template:manage / provider:manage 时全部 403")
        void 普通成员写操作全部403() throws Exception {
            建立已登录会话(TENANT, "TENANT_MEMBER");

            // ⚠️ 只给 notification:preference，**不给 "notification:" 前缀** ——
            //    给前缀会让普通成员默认获得「改投递目标」的能力（IamPermissionCatalog 有守卫）
            perform(get("/api/v1/notification-templates"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
            perform(get("/api/v1/notification-workflows")).andExpect(status().isForbidden());
            perform(get("/api/v1/notification-providers")).andExpect(status().isForbidden());

            perform(post("/api/v1/notifications/send")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"recipientUserId":1,"templateCode":"task.assigned"}
                                    """))
                    .andExpect(status().isForbidden());

            perform(post("/api/v1/notification-templates")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"code":"task.assigned","title":"t","body":"b"}
                                    """))
                    .andExpect(status().isForbidden());

            perform(put("/api/v1/notification-workflows/task.assigned")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"templateCode":"task.assigned","channels":["IN_APP"]}
                                    """))
                    .andExpect(status().isForbidden());

            perform(post("/api/v1/notification-providers")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"channel":"EMAIL","code":"smtp-1","confirmed":true}
                                    """))
                    .andExpect(status().isForbidden());

            perform(patch("/api/v1/notification-providers/1")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"channel":"EMAIL","confirmed":true,"version":0}
                                    """))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("⚠️⚠️ 用例 139：缺 provider:manage 时是 403 而不是 428（授权早于参数解析）")
        void 授权检查早于二次确认() throws Exception {
            建立已登录会话(TENANT, "TENANT_MEMBER");

            // ⚠️ 刻意**不带 confirmed**：若拦截器排在参数解析之后，这里会先撞上
            //    「缺二次确认」得到 428 —— 那意味着**无权的人能探测到「这个端点需要确认」**。
            //    得到 403 才证明权限门在最前面（MEMORY.md 2.19）。
            perform(post("/api/v1/notification-providers")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"channel":"EMAIL","code":"smtp-1"}
                                    """))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }

        @Test
        @DisplayName("⚠️ 用例 125：收件箱端点<u>不需要</u>权限点 —— TENANT_MEMBER 也能调通")
        void 收件箱不需要权限点() throws Exception {
            建立已登录会话(TENANT, "TENANT_MEMBER");

            // ⚠️ 与上面 403 的用例形成对照：同样是 TENANT_MEMBER，这里全部可用
            perform(get("/api/v1/notifications")).andExpect(status().isOk());
            perform(get("/api/v1/notifications/unread-count"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.unread").value(0));
            perform(post("/api/v1/notifications/read-all")).andExpect(status().isOk());

            // ⚠️ 不存在的 id 是 **404 而不是 403** ——
            //    若这里变成 403，说明有人给收件箱加了权限点（那是设计错误）
            perform(get("/api/v1/notifications/" + MISSING_ID))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOTIFICATION_NOT_FOUND"));
            perform(post("/api/v1/notifications/" + MISSING_ID + "/read"))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("偏好端点 TENANT_MEMBER 可用（它恰好持有 notification:preference）")
        void 普通成员能改自己的偏好() throws Exception {
            建立已登录会话(TENANT, "TENANT_MEMBER");

            perform(get("/api/v1/notification-preferences"))
                    .andExpect(status().isOk())
                    // ⚠️ 必须回显「默认值」—— 否则界面只能猜「没列出来的组合是开还是关」
                    .andExpect(jsonPath("$.data.defaultEnabled").value(true));

            perform(put("/api/v1/notification-preferences")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"items":[{"channel":"EMAIL","category":"task","enabled":false}]}
                                    """))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("⚠️⚠️ 偏好是**整体替换**：写一次读回来；再写一次，**上一次的不见了**")
        void 偏好整体替换后读回来() throws Exception {
            建立已登录会话(TENANT, "TENANT_MEMBER");

            perform(put("/api/v1/notification-preferences")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"items":[{"channel":"EMAIL","category":"task","enabled":false},
                                              {"channel":"SMS","category":"task","enabled":false}]}
                                    """))
                    .andExpect(status().isOk());

            perform(get("/api/v1/notification-preferences"))
                    .andExpect(jsonPath("$.data.items.length()").value(2))
                    .andExpect(jsonPath("$.data.items[0].enabled").value(false));

            // ⚠️⚠️ 第二次**只发一条** → 上一次的另一条**必须消失**
            //    「整体替换」的语义就是「这份清单**就是**全部」。
            //    ⚠️ 若实现成「合并」，用户就**永远无法把某个组合改回默认** ——
            //    而界面上看起来「我取消勾选了」，实际那条 `enabled=false` 还在。
            perform(put("/api/v1/notification-preferences")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"items":[{"channel":"EMAIL","category":"task","enabled":true}]}
                                    """))
                    .andExpect(status().isOk());

            perform(get("/api/v1/notification-preferences"))
                    .andExpect(jsonPath("$.data.items.length()").value(1))
                    .andExpect(jsonPath("$.data.items[0].channel").value("EMAIL"))
                    .andExpect(jsonPath("$.data.items[0].enabled").value(true));
        }
    }

    // ═════════════════════════════════════════════════════════════
    // §4.4 存在性与路径（用例 126、127）
    // ═════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("§4.4 存在性与路径（用例 126、127）")
    class 存在性与路径 {

        @Test
        @DisplayName("用例 126：不存在的 id 返回 404（各资源一致）")
        void 不存在的id返回404() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");

            perform(get("/api/v1/notifications/" + MISSING_ID))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOTIFICATION_NOT_FOUND"));

            perform(patch("/api/v1/notification-templates/" + MISSING_ID)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"title":"t","body":"b","version":0}
                                    """))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOTIFICATION_TEMPLATE_NOT_FOUND"));

            // ⚠️ Provider 是 404 而**不是** 400 —— 与「渠道不支持」是两个码
            //    （2026-10-09 实现时补的 NOTIFICATION_PROVIDER_NOT_FOUND）
            perform(patch("/api/v1/notification-providers/" + MISSING_ID)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"channel":"EMAIL","confirmed":true,"version":0}
                                    """))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOTIFICATION_PROVIDER_NOT_FOUND"));
        }

        @Test
        @DisplayName("⚠️ 用例 127：不存在的路径返回 404 而不是 500（兜底 handler）")
        void 不存在的路径返回404() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");

            perform(get("/api/v1/notification-nonexistent-endpoint"))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("⚠️⚠️ 路径变量类型不匹配返回 400 而不是 500（本测试发现的平台缺口）")
        void 路径变量类型不匹配返回400() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");

            // ⚠️ 端点 3（发送）是 POST，而 `GET /notifications/{id}` 存在 ——
            //    因此 `GET /notifications/send` 会**匹配到 `/{id}`**，
            //    而 "send" 解析 `long id` 失败。
            // ⚠️ 修前它落到 `@ExceptionHandler(Exception.class)` 兜底成 **500** ——
            //    「id 写成了非数字」被报成「服务器内部错误」，会污染 5xx 告警。
            //    → 已在 Core 的 GlobalExceptionHandler 补 `MethodArgumentTypeMismatchException` → 400。
            perform(get("/api/v1/notifications/send"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
        }
    }

    // ═════════════════════════════════════════════════════════════
    // §4.4 模板与工作流的业务错误（用例 128–131、137）
    // ═════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("§4.4 模板与工作流（用例 128–131、137）")
    class 模板与工作流 {

        @Test
        @DisplayName("用例 128：模板码重复返回 409 NOTIFICATION_TEMPLATE_CODE_DUPLICATE")
        void 模板码重复返回409() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");
            建模板(CODE, "任务已分配", "「${taskName}」已分配给你");

            perform(post("/api/v1/notification-templates")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"code":"task.assigned","title":"另一个","body":"正文"}
                                    """))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("NOTIFICATION_TEMPLATE_CODE_DUPLICATE"));
        }

        @Test
        @DisplayName("用例 129：模板已停用仍用于发送返回 409 NOTIFICATION_TEMPLATE_DISABLED")
        void 模板停用后发送返回409() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");
            建已停用模板();

            perform(post("/api/v1/notifications/send")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"recipientUserId":%d,"templateCode":"task.assigned","channels":["IN_APP"]}
                                    """.formatted(RECIPIENT)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("NOTIFICATION_TEMPLATE_DISABLED"));
        }

        @Test
        @DisplayName("⚠️⚠️ 用例 129（新）：PATCH `enabled=false` 停用 → 再发送 → 409 TEMPLATE_DISABLED")
        void 停用后发送被拒() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");
            long id = 建模板(CODE, "任务已分配", "正文");

            // ⚠️⚠️ 在补上请求体的 `enabled` 之前，**没有任何入口能设它**
            //    （`OPEN-DECISIONS` O-51）—— 于是 `NOTIFICATION_TEMPLATE_DISABLED`
            //    这个错误码在生产里**不可达**，而 `disable()` 零调用点。
            perform(patch("/api/v1/notification-templates/" + id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"title":"任务已分配","body":"正文","enabled":false,"version":0}
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.enabled").value(false))
                    // ⚠️ 版本 +1（`updateWithVersion` 回填）—— 下一次改动要用它
                    .andExpect(jsonPath("$.data.version").value(1));

            // ⚠️ 这条断言是「接线真的生效」的**唯一可观察证据** ——
            //    没有它，「`enabled` 字段被忽略」与「接线成功」看起来完全一样
            perform(post("/api/v1/notifications/send")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"recipientUserId":%d,"templateCode":"task.assigned","channels":["IN_APP"]}
                                    """.formatted(RECIPIENT)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("NOTIFICATION_TEMPLATE_DISABLED"));
        }

        @Test
        @DisplayName("⚠️ 不传 `enabled` = **不改**（PATCH 语义）；传 true 可重新启用")
        void 不传enabled时不改动() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");
            long id = 建模板(CODE, "任务已分配", "正文");

            perform(patch("/api/v1/notification-templates/" + id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"title":"任务已分配","body":"正文","enabled":false,"version":0}
                                    """))
                    .andExpect(status().isOk());

            // ⚠️ 只改标题、**不传 `enabled`** → 必须保持停用
            //    （「不传 = 不改」是 PATCH 语义；若实现成「不传 = 启用」，
            //     管理员改一次标题就会**静默地把模板重新启用**）
            perform(patch("/api/v1/notification-templates/" + id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"title":"新标题","body":"正文","version":1}
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.enabled").value(false));

            // 显式传 true → 重新启用
            perform(patch("/api/v1/notification-templates/" + id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"title":"新标题","body":"正文","enabled":true,"version":2}
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.enabled").value(true));
        }

        @Test
        @DisplayName("用例 130：变量缺失返回 400 NOTIFICATION_VARIABLE_MISSING")
        void 变量缺失返回400() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");
            建模板(CODE, "任务已分配", "「${taskName}」已分配给你");

            // ⚠️ 渲染器**不报错**（保留未声明的占位符），因此这条靠**编排层**拦住 ——
            //    否则用户会收到「「${taskName}」已分配给你」
            perform(post("/api/v1/notifications/send")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"recipientUserId":%d,"templateCode":"task.assigned","channels":["IN_APP"]}
                                    """.formatted(RECIPIENT)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("NOTIFICATION_VARIABLE_MISSING"));
        }

        @Test
        @DisplayName("用例 131：渲染后正文 > 4000 返回 400 NOTIFICATION_BODY_TOO_LONG")
        void 正文超长返回400() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");
            // ⚠️ 模板正文上限 8000、而**渲染后**的正文上限 4000 ——
            //    这里造一个 5000 字的模板：它建得出来，但发不出去
            String longBody = "x".repeat(5_000);
            建模板(CODE, "任务已分配", longBody);

            perform(post("/api/v1/notifications/send")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"recipientUserId":%d,"templateCode":"task.assigned","channels":["IN_APP"]}
                                    """.formatted(RECIPIENT)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("NOTIFICATION_BODY_TOO_LONG"));
        }

        @Test
        @DisplayName("用例 137：乐观锁冲突返回 409 NOTIFICATION_VERSION_CONFLICT")
        void 乐观锁冲突返回409() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");
            long id = 建模板(CODE, "任务已分配", "正文");

            // ⚠️ 用一个**过期的** version（真实版本是 0）—— 模拟「两个管理员同时改」
            perform(patch("/api/v1/notification-templates/" + id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"title":"新标题","body":"新正文","version":99}
                                    """))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("NOTIFICATION_VERSION_CONFLICT"));
        }

        @Test
        @DisplayName("⚠️ 工作流按事件码 upsert：新建成功、重复建（带 version）被拒")
        void 工作流upsert() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");
            建模板(CODE, "任务已分配", "正文");

            perform(put("/api/v1/notification-workflows/task.assigned")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"templateCode":"task.assigned","channels":["IN_APP"]}
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.eventCode").value("task.assigned"))
                    .andExpect(jsonPath("$.data.channels[0]").value("IN_APP"));

            // ⚠️ 已存在时**必须**带 version —— 不带会被拒（「新建时不要传 version」的反面）
            perform(put("/api/v1/notification-workflows/task.assigned")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"templateCode":"task.assigned","channels":["IN_APP"]}
                                    """))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("NOTIFICATION_CONTENT_INVALID"));
        }
    }

    // ═════════════════════════════════════════════════════════════
    // §4.4 渠道与 Provider（用例 132–135、138）
    // ═════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("§4.4 渠道与 Provider（用例 132–135、138）")
    class 渠道与Provider {

        @Test
        @DisplayName("用例 132：渠道不在四个之内返回 400 NOTIFICATION_CHANNEL_UNSUPPORTED")
        void 渠道非法返回400() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");
            建模板(CODE, "任务已分配", "正文");

            perform(post("/api/v1/notifications/send")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"recipientUserId":%d,"templateCode":"task.assigned","channels":["BOGUS"]}
                                    """.formatted(RECIPIENT)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("NOTIFICATION_CHANNEL_UNSUPPORTED"));
        }

        @Test
        @DisplayName("用例 133：该渠道无启用的 Provider 返回 409 NOTIFICATION_PROVIDER_NOT_CONFIGURED")
        void 渠道无Provider返回409() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");
            建模板(CODE, "任务已分配", "正文");

            // ⚠️ EMAIL 需要一个启用的 Provider，而本租户没配 —— 应当**在读阶段**就失败
            //    （不留下「通知落了库、但没有投递行」的半成品）
            perform(post("/api/v1/notifications/send")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"recipientUserId":%d,"templateCode":"task.assigned","channels":["EMAIL"]}
                                    """.formatted(RECIPIENT)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("NOTIFICATION_PROVIDER_NOT_CONFIGURED"));
        }

        @Test
        @DisplayName("用例 134：请求体里出现凭据字段返回 400 NOTIFICATION_PROVIDER_CREDENTIAL_REJECTED")
        void 凭据字段被拒() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");

            // ⚠️ 凭据**只能**放在请求体的 `secret` 字段（O-49 起加密存库），
            //    不能混进 `config` —— config 会原样回显给读接口
            perform(post("/api/v1/notification-providers")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"channel":"EMAIL","code":"smtp-1","config":{"password":"hunter2"},
                                     "confirmed":true}
                                    """))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("NOTIFICATION_PROVIDER_CREDENTIAL_REJECTED"));
        }

        @Test
        @DisplayName("用例 135：Webhook 缺合法目标返回 400 NOTIFICATION_WEBHOOK_URL_INVALID")
        void webhook缺目标返回400() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");

            // ① 完全没配 url
            perform(post("/api/v1/notification-providers")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"channel":"WEBHOOK","code":"hook-1","config":{},"confirmed":true}
                                    """))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("NOTIFICATION_WEBHOOK_URL_INVALID"));

            // ② 配了 http（非 https）
            perform(post("/api/v1/notification-providers")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"channel":"WEBHOOK","code":"hook-2",
                                     "config":{"url":"http://example.com/hook"},"confirmed":true}
                                    """))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("NOTIFICATION_WEBHOOK_URL_INVALID"));

            // ③ 配了带用户名密码的 https（凭据不应出现在 URL 里）
            perform(post("/api/v1/notification-providers")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"channel":"WEBHOOK","code":"hook-3",
                                     "config":{"url":"https://user:pw@example.com/hook"},"confirmed":true}
                                    """))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("NOTIFICATION_WEBHOOK_URL_INVALID"));
        }

        @Test
        @DisplayName("⚠️⚠️ PATCH 不带 `secret` → **保留原凭据**（不是清空）")
        void 编辑provider不清掉凭据() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");
            long id = 建Provider(NotificationChannel.EMAIL, "smtp-1");

            // 只改配置、**不带 secret**（响应里不回显它，因此前端拿不到它的值）
            perform(patch("/api/v1/notification-providers/" + id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"channel":"EMAIL","config":{"host":"new-host"},"confirmed":true,
                                     "version":0}
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.hasSecret").value(true));

            // ⚠️⚠️ 这条断言防的是「编辑一次 Provider 就静默清掉凭据」——
            //    清了之后它不再「可用」（`findUsableByChannel` 要求 encrypted_secret 非空）
            //    → 投递开始失败，而**没有人动过凭据**。
            //    ⚠️ 断言按**编码**取这一条：查「整个渠道有没有可用的」会被
            //    同租户其他用例留下的 Provider 满足（假绿）
            assertThat(
                            providerRepository
                                    .findByCode(TENANT, NotificationChannel.EMAIL, "smtp-1")
                                    .orElseThrow()
                                    .hasSecret())
                    .as("编辑配置不该让 Provider 的凭据消失")
                    .isTrue();
        }

        @Test
        @DisplayName("⚠️⚠️ O-49：写进去的凭据是<u>密文</u> —— 库里没有明文，响应里没有密文")
        void 凭据落库是密文() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");
            String plaintext = "hunter2-SMTP-password";

            perform(post("/api/v1/notification-providers")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"channel":"EMAIL","code":"smtp-secret","config":{"host":"h"},
                                     "secret":"%s","confirmed":true}
                                    """.formatted(plaintext)))
                    .andExpect(status().isOk())
                    // ⚠️ 响应只回「有没有」，不回密文、更不回明文
                    .andExpect(jsonPath("$.data.hasSecret").value(true))
                    .andExpect(jsonPath("$.data.secret").doesNotExist())
                    .andExpect(jsonPath("$.data.credentialRef").doesNotExist());

            // ⚠️ 用仓储读**密文列**（`findSecret` 的 SQL 就是 `SELECT encrypted_secret`）——
            //    它和「投递时真正拿到的那个值」是同一个来源，不是另写一条 SQL 自证
            NotificationProvider created =
                    providerRepository
                            .findByCode(TENANT, NotificationChannel.EMAIL, "smtp-secret")
                            .orElseThrow();
            String stored = providerRepository.findSecret(TENANT, created.id()).ciphertext();

            // ⚠️ 判据一：明文一个字都不能出现在库里（这是「加密了」最直接的证据）
            assertThat(stored).as("密文列里不能有明文").doesNotContain(plaintext);
            // ⚠️ 判据二：形态带版本前缀，将来轮换主密钥时才知道用哪把解
            assertThat(stored).matches("^v[0-9]+:.+");
            // ⚠️ 判据三：真的能解回原文 —— 只断言「不像明文」会被
            //    「存了个哈希 / 存了个随机串」蒙过去，那会让投递永远认证失败
            assertThat(secretCipher.decrypt(stored)).isEqualTo(plaintext);
        }

        @Test
        @DisplayName("⚠️ 空串 `secret` = 清空凭据（不是「不改」）")
        void 空串清空凭据() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");
            long id = 建Provider(NotificationChannel.EMAIL, "smtp-1");

            perform(patch("/api/v1/notification-providers/" + id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"channel":"EMAIL","config":{"host":"h"},"secret":"",
                                     "confirmed":true,"version":0}
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.hasSecret").value(false));

            // ⚠️ 与「不带 secret」（保留）是**两种**语义，界面上分别是
            //    「留空不改」与「清除凭据」，混起来会让运维以为清了其实没清。
            //    ⚠️ 断言按**编码**取这一条，而不是「整个渠道没有可用的」——
            //    后者会把同租户其他用例留下的 Provider 算进来（假红）
            assertThat(
                            providerRepository
                                    .findByCode(TENANT, NotificationChannel.EMAIL, "smtp-1")
                                    .orElseThrow()
                                    .hasSecret())
                    .as("空串 secret 必须真的清掉凭据")
                    .isFalse();
        }

        @Test
        @DisplayName("⚠️⚠️ 用例 138：建/改 Provider 缺 confirmed 返回 428 CONFIRMATION_REQUIRED")
        void 缺二次确认返回428() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");

            perform(post("/api/v1/notification-providers")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"channel":"EMAIL","code":"smtp-1","config":{"host":"h"}}
                                    """))
                    .andExpect(status().isPreconditionRequired())
                    .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));

            // ⚠️ confirmed=false 与「缺字段」都算未确认（前者是显式否认，后者是遗忘）
            perform(post("/api/v1/notification-providers")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"channel":"EMAIL","code":"smtp-1","config":{"host":"h"},
                                     "confirmed":false}
                                    """))
                    .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));
        }
    }

    // ═════════════════════════════════════════════════════════════
    // §4.4 正向冒烟 + 收件箱的跨用户防线
    // ═════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("§4.4 正向路径与收件箱隔离")
    class 正向与隔离 {

        @Test
        @DisplayName("完整链路：建模板 → 建工作流 → 发通知 → 返回 PENDING")
        void 完整链路() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");

            perform(post("/api/v1/notification-templates")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"code":"task.assigned","title":"任务已分配",
                                     "body":"「${taskName}」已分配给你"}
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.variables[0]").value("taskName"));

            perform(put("/api/v1/notification-workflows/task.assigned")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"templateCode":"task.assigned","channels":["IN_APP"]}
                                    """))
                    .andExpect(status().isOk());

            // ⚠️ channels 省略 → 按工作流反查（本模块对契约缺口的读法）
            perform(post("/api/v1/notifications/send")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"recipientUserId":%d,"templateCode":"task.assigned",
                                     "variables":{"taskName":"登录优化"}}
                                    """.formatted(RECIPIENT)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.title").value("任务已分配"))
                    .andExpect(jsonPath("$.data.body").value("「登录优化」已分配给你"))
                    .andExpect(jsonPath("$.data.status").value("PENDING"))
                    .andExpect(jsonPath("$.data.suppressedCount").value(0));
        }

        @Test
        @DisplayName("渠道有可用 Provider 时发送成功（EMAIL 解析到已配的 Provider）")
        void 有Provider时发送成功() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");
            建模板(CODE, "任务已分配", "正文");
            建Provider(NotificationChannel.EMAIL, "smtp-1");

            // ⚠️ 这条覆盖 resolveProviderCode 的**成功**分支 ——
            //    上面 409 的用例只覆盖了「没配」的分支
            perform(post("/api/v1/notifications/send")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"recipientUserId":%d,"templateCode":"task.assigned","channels":["EMAIL"]}
                                    """.formatted(RECIPIENT)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.status").value("PENDING"))
                    .andExpect(jsonPath("$.data.suppressedCount").value(0));
        }

        @Test
        @DisplayName("⚠️⚠️ 收件箱的跨用户防线：发给<u>别人</u>的通知，自己的收件箱看不到")
        void 收件箱不泄露别人的通知() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");
            建模板(CODE, "任务已分配", "正文");

            // 发给 RECIPIENT（**不是**当前登录用户）
            perform(post("/api/v1/notifications/send")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"recipientUserId":%d,"templateCode":"task.assigned","channels":["IN_APP"]}
                                    """.formatted(RECIPIENT)))
                    .andExpect(status().isOk());

            // ⚠️ 自己的收件箱必须是空的 —— 这证明仓储里那 4 行 `recipient_user_id = ?`
            //    真的在生效（少了它，任何人能读全租户的通知，而**不会报错**）
            perform(get("/api/v1/notifications"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(0))
                    .andExpect(jsonPath("$.data.records").isEmpty());

            perform(get("/api/v1/notifications/unread-count"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.unread").value(0));
        }

        @Test
        @DisplayName("⚠️⚠️ 标记一条已读：写一行 → **读回来**（未读数 −1 且 readAt 非空）")
        void 标记已读后读回来() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");
            建模板(CODE, "任务已分配", "正文");

            // ⚠️ 发给**自己**（RECIPIENT 是别人 —— 发给他的我看不到）
            long first = 发一条(currentUserId);
            long second = 发一条(currentUserId);

            perform(get("/api/v1/notifications/unread-count"))
                    .andExpect(jsonPath("$.data.unread").value(2));

            perform(post("/api/v1/notifications/" + first + "/read")).andExpect(status().isOk());

            // ⚠️⚠️ 「写一行再读回来」—— 只断言 200 证明不了**写对了哪一行**：
            //    一个把 `readAt` 写到**所有行**的实现同样会 200。
            perform(get("/api/v1/notifications/unread-count"))
                    .andExpect(jsonPath("$.data.unread").value(1));
            perform(get("/api/v1/notifications/" + first))
                    .andExpect(jsonPath("$.data.readAt").isNotEmpty());
            // ⚠️ 另一条**必须仍是未读** —— 否则「标记一条」被实现成了「全部已读」
            perform(get("/api/v1/notifications/" + second))
                    .andExpect(jsonPath("$.data.readAt").isEmpty());

            // ⚠️ 幂等：重复标记不报错，且**不再减**（后端幂等，前端不是 —— 见 InboxBell 的测试）
            perform(post("/api/v1/notifications/" + first + "/read")).andExpect(status().isOk());
            perform(get("/api/v1/notifications/unread-count"))
                    .andExpect(jsonPath("$.data.unread").value(1));
        }

        @Test
        @DisplayName("⚠️⚠️ 全部已读：未读数归零，且**每一条**的 readAt 都非空")
        void 全部已读后未读数归零() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");
            建模板(CODE, "任务已分配", "正文");

            发一条(currentUserId);
            发一条(currentUserId);
            perform(get("/api/v1/notifications/unread-count"))
                    .andExpect(jsonPath("$.data.unread").value(2));

            perform(post("/api/v1/notifications/read-all")).andExpect(status().isOk());

            perform(get("/api/v1/notifications/unread-count"))
                    .andExpect(jsonPath("$.data.unread").value(0));
            // ⚠️ 列表里也必须是「全部已读」—— 只改未读计数会留下一个自相矛盾的界面
            perform(get("/api/v1/notifications"))
                    .andExpect(jsonPath("$.data.records[0].readAt").isNotEmpty())
                    .andExpect(jsonPath("$.data.records[1].readAt").isNotEmpty());
        }

        @Test
        @DisplayName("⚠️ 渠道全被偏好拦掉时：状态直接 DELIVERED（PENDING → DELIVERED 是合法路径）")
        void 全部渠道被拦时直接DELIVERED() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");
            建模板(CODE, "任务已分配", "正文");

            // ⚠️⚠️ 偏好是**收件人的**，不是发送者的 —— 编排层按
            //    `request.recipientUserId()` 查偏好。因此这里必须给 **RECIPIENT** 设，
            //    而不是走 `PUT /notification-preferences`（那设的是**当前登录用户**的）。
            //    ⚠️ 这条本身就是一个设计验证：「我关掉了邮件」只影响**我自己**收到的通知。
            preferenceRepository.replaceAll(
                    TENANT,
                    RECIPIENT,
                    List.of(
                            new NotificationPreference(
                                    TENANT,
                                    RECIPIENT,
                                    NotificationChannel.IN_APP,
                                    new PreferenceCategory("task"),
                                    false,
                                    "it",
                                    AT)));

            // ⚠️ 显式发 channels=IN_APP，但收件人把 IN_APP 关掉 → **一行 `SUPPRESSED`**
            //    （O-50：被拦的渠道也留一行，「为什么没发」才查得到），
            //    而它**不参与状态判定** → §3.1/§3.4：无人接收是**事实**，
            //    因此 PENDING → DELIVERED 合法
            perform(post("/api/v1/notifications/send")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"recipientUserId":%d,"templateCode":"task.assigned","channels":["IN_APP"]}
                                    """.formatted(RECIPIENT)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.status").value("DELIVERED"))
                    .andExpect(jsonPath("$.data.suppressedCount").value(1));
        }
    }

    // ═════════════════════════════════════════════════════════════
    // 夹具
    // ═════════════════════════════════════════════════════════════

    /**
     * 建一个启用的模板，直接走仓储（不需要 template:manage 权限的用例也能用）。
     *
     * @param code  模板码
     * @param title 标题
     * @param body  正文
     * @return 模板标识
     */
    /**
     * 发一条通知并取回它的 id。
     *
     * @param recipient 收件人用户 id
     * @return 通知标识
     * @throws Exception 请求失败
     */
    private long 发一条(long recipient) throws Exception {
        String body =
                perform(
                                post("/api/v1/notifications/send")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                """
                                                {"recipientUserId":%d,"templateCode":"task.assigned","channels":["IN_APP"]}
                                                """
                                                        .formatted(recipient)))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        // ⚠️ JsonPath 把 JSON 数字解析成 **Integer**（放得下时）——
        //    直接赋给 long 会 ClassCastException。必须显式取 Number 再 longValue()。
        return ((Number) JsonPath.read(body, "$.data.id")).longValue();
    }

    private long 建模板(TemplateCode code, String title, String body) {
        return templateRepository.insert(new NotificationTemplate(TENANT, code, title, body, "it", AT)).id();
    }

    /**
     * 建一个**已停用**的模板（用例 129 要用它）。
     *
     * <p>⚠️ 本模块**没有**「停用模板」的端点（{@code 04} §2.3 只有 3 个端点）——
     * 因此只能走仓储 + {@code disable}。
     *
     * @return 模板标识
     */
    private long 建已停用模板() {
        NotificationTemplate template =
                templateRepository.insert(new NotificationTemplate(TENANT, CODE, "任务已分配", "正文", "it", AT));
        template.disable("it", AT);
        templateRepository.updateWithVersion(template);
        return template.id();
    }

    /**
     * 建一个启用的 Provider（<strong>带凭据密文</strong>）。
     *
     * <p>⚠️ O-49 起「可用」的判据是 {@code encrypted_secret} 非空（不再是
     * {@code credential_ref} 那个键名）。密文形态必须满足库层
     * {@code ck_notification_provider_secret_shape}（{@code ^v[0-9]+:}）。
     *
     * @param channel 渠道
     * @param code    编码
     * @return Provider 标识
     */
    private long 建Provider(NotificationChannel channel, String code) {
        NotificationProvider provider =
                providerRepository.insert(
                        new NotificationProvider(
                                TENANT, channel, code, new ProviderConfig(Map.of("host", "h"), null),
                                "it", AT));
        providerRepository.updateSecret(TENANT, provider.id(), "v1:integration-test");
        return provider.id();
    }
}
