package com.nexora.plugin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nexora.AuthenticatedApiIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/**
 * M23 的 Web 层集成测试（{@code 09} 用例 2316–2325）。
 *
 * <h2>⚠️ 校验用的「实现类」是真的类，但它<b>不实现</b>任何扩展点</h2>
 * <p>本模块只检查「类在 classpath 上」（{@code 01} D2305 的已知局限）——
 * 所以这里拿 {@code PluginQueryService} 当实现类能通过校验。
 * ⚠️ 这条用例同时**固定了这个局限**：将来若改成「必须实现扩展点」，它会红，
 * 逼人回来更新 `01` D2305 与 `09` §八 #4。
 */
@DisplayName("M23 Web 层：428 / 201 / 400 / 404 / 409 / 权限")
class PluginApiIntegrationTest extends AuthenticatedApiIntegrationTest {

    /** 一个真实的、在 classpath 上的类（⚠️ 见类注释）。 */
    private static final String LOADABLE_CLASS =
            "com.nexora.plugin.application.PluginQueryService";

    /** 一个不存在的类。 */
    private static final String MISSING_CLASS = "com.nexora.nowhere.Missing";

    @BeforeEach
    void setUp() throws Exception {
        建立已登录会话(9_230_101L, "TENANT_OWNER");
    }

    @Test
    @DisplayName("2316 登记缺 confirmed → 428")
    void 登记缺确认428() throws Exception {
        perform(post("/api/v1/plugins")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("p-" + stamp(), LOADABLE_CLASS)))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));
    }

    @Test
    @DisplayName("⚠️ 2317 登记 → 201，且默认未校验、不可用")
    void 登记成功但不可用() throws Exception {
        perform(post("/api/v1/plugins")
                .contentType(MediaType.APPLICATION_JSON)
                .content(confirmed(body("p-" + stamp(), LOADABLE_CLASS))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.enabled").value(false))
                .andExpect(jsonPath("$.data.validatedAt").doesNotExist())
                .andExpect(jsonPath("$.data.declaredPermissions[0]").value("billing:payment"));
    }

    @Test
    @DisplayName("⚠️ 2318 apiVersion=2 → 400 PLUGIN_API_VERSION_UNSUPPORTED")
    void 不支持的契约版本() throws Exception {
        String payload = confirmed(body("p-" + stamp(), LOADABLE_CLASS))
                .replace("\"apiVersion\":\"1\"", "\"apiVersion\":\"2\"");
        perform(post("/api/v1/plugins")
                .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PLUGIN_API_VERSION_UNSUPPORTED"));
    }

    @Test
    @DisplayName("⚠️ 2319 扩展点不存在 → 404")
    void 扩展点不存在404() throws Exception {
        String payload = confirmed(body("p-" + stamp(), LOADABLE_CLASS))
                .replace("payment.provider", "nope.provider");
        perform(post("/api/v1/plugins")
                .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PLUGIN_EXTENSION_POINT_NOT_FOUND"));
    }

    @Test
    @DisplayName("⚠️ 2320 实现类不存在 → validate 返回 200 + passed=false（校验是动作，不是错误）")
    void 实现类不存在() throws Exception {
        long id = register(MISSING_CLASS);
        perform(post("/api/v1/plugins/" + id + "/validate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.passed").value(false))
                .andExpect(jsonPath("$.data.message").value(
                        org.hamcrest.Matchers.containsString("classpath")));
    }

    @Test
    @DisplayName("2321 校验通过 → passed=true，且库里 validatedAt 非空")
    void 校验通过() throws Exception {
        long id = register(LOADABLE_CLASS);
        perform(post("/api/v1/plugins/" + id + "/validate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.passed").value(true));
        perform(get("/api/v1/plugins/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.validatedAt").isNotEmpty());
    }

    @Test
    @DisplayName("⚠️ 2322 未校验就 enable → 428 PLUGIN_NOT_VALIDATED")
    void 未校验不能启用() throws Exception {
        long id = register(LOADABLE_CLASS);
        perform(post("/api/v1/plugins/" + id + "/enable")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"lockVersion\":0,\"confirmed\":true}"))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("PLUGIN_NOT_VALIDATED"));
    }

    @Test
    @DisplayName("2323 校验后 enable → 200 enabled=true")
    void 校验后可启用() throws Exception {
        long id = register(LOADABLE_CLASS);
        perform(post("/api/v1/plugins/" + id + "/validate")).andExpect(status().isOk());
        long current = lockVersionOf(id);
        perform(post("/api/v1/plugins/" + id + "/enable")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"lockVersion\":" + current + ",\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(true));
    }

    @Test
    @DisplayName("⚠️ 2324 被<b>启用的</b>插件依赖 → 409；被<b>停用的</b>依赖 → 允许（正反各一）")
    void 依赖检查正反两面() throws Exception {
        String base = "base-" + stamp();
        long baseId = registerWithId(base, LOADABLE_CLASS);
        validateThenEnable(baseId);

        // 反面：依赖方**启用** → 停用 base 被拒
        String dependent = "dep-" + stamp();
        long dependentId = registerWithId(dependent, LOADABLE_CLASS, base);
        validateThenEnable(dependentId);
        changeState(baseId, "disable")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PLUGIN_ILLEGAL_STATE"));

        // 正面：把依赖方停用之后，base 就可以停用
        changeState(dependentId, "disable").andExpect(status().isOk());
        changeState(baseId, "disable")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(false));
    }

    @Test
    @DisplayName("⚠️ 2325 PATCH 改实现类 → 校验结果作废 + 自动停用")
    void 改登记会作废校验() throws Exception {
        long id = register(LOADABLE_CLASS);
        validateThenEnable(id);
        long current = lockVersionOf(id);
        perform(patch("/api/v1/plugins/" + id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"implementationClass\":\"" + LOADABLE_CLASS + "\","
                        + "\"lockVersion\":" + current + ",\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(false))
                .andExpect(jsonPath("$.data.validatedAt").doesNotExist());
    }

    @Test
    @DisplayName("⚠️ 2326b 成员（只有 plugin:view）登记 → 403；看列表 → 200")
    void 成员无权登记() throws Exception {
        String memberToken = 建立额外会话(9_230_101L, "TENANT_MEMBER");
        performAs(memberToken, post("/api/v1/plugins")
                .contentType(MediaType.APPLICATION_JSON)
                .content(confirmed(body("p-" + stamp(), LOADABLE_CLASS))))
                .andExpect(status().isForbidden());
        performAs(memberToken, get("/api/v1/plugins/extension-points"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(7));
    }

    // ── 夹具 ────────────────────────────────────────────────────────────

    private static String stamp() {
        return String.valueOf(System.nanoTime());
    }

    private static String body(String pluginId, String implementationClass) {
        return body(pluginId, implementationClass, null);
    }

    private static String body(String pluginId, String implementationClass, String dependency) {
        String dependencies = dependency == null ? "[]" : "[\"" + dependency + "\"]";
        return """
                {"pluginId":"%s","name":"冒烟插件","version":"1.0.0","author":"nexora",
                 "apiVersion":"1","extensionPoint":"payment.provider",
                 "implementationClass":"%s","dependencies":%s,
                 "permissions":["billing:payment"]}
                """.formatted(pluginId, implementationClass, dependencies);
    }

    private static String confirmed(String payload) {
        return payload.trim().replaceAll("\\}$", ",\"confirmed\":true}");
    }

    private long register(String implementationClass) throws Exception {
        return registerWithId("p-" + stamp(), implementationClass);
    }

    private long registerWithId(String pluginId, String implementationClass) throws Exception {
        return registerWithId(pluginId, implementationClass, null);
    }

    private long registerWithId(String pluginId, String implementationClass, String dependency)
            throws Exception {
        return idOf(perform(post("/api/v1/plugins")
                .contentType(MediaType.APPLICATION_JSON)
                .content(confirmed(body(pluginId, implementationClass, dependency))))
                .andExpect(status().isCreated()));
    }

    /** 校验通过并启用（⚠️ 每次变更前**读一次** lockVersion —— 手算版本号是最容易错的地方）。 */
    private void validateThenEnable(long id) throws Exception {
        perform(post("/api/v1/plugins/" + id + "/validate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.passed").value(true));
        changeState(id, "enable").andExpect(status().isOk());
    }

    /**
     * 启停（读当前 lockVersion 再发）。
     *
     * @param id     标识
     * @param action {@code enable} / {@code disable}
     * @return 结果（供调用方继续断言状态码）
     */
    private ResultActions changeState(long id, String action) throws Exception {
        long current = lockVersionOf(id);
        return perform(post("/api/v1/plugins/" + id + "/" + action)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"lockVersion\":" + current + ",\"confirmed\":true}"));
    }

    private long lockVersionOf(long id) throws Exception {
        String payload = perform(get("/api/v1/plugins/" + id))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        Number version = JsonPath.read(payload, "$.data.lockVersion");
        return version.longValue();
    }

    private static long idOf(ResultActions actions) throws Exception {
        String payload = actions.andReturn().getResponse().getContentAsString();
        Number id = JsonPath.read(payload, "$.data.id");
        return id.longValue();
    }
}
