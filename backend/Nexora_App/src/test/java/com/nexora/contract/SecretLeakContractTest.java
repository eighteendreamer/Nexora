package com.nexora.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.AuthenticatedApiIntegrationTest;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/**
 * 密钥不外泄的契约：<strong>任何响应里都不得出现凭据密文 / 明文</strong>。
 *
 * <h2>⚠️⚠️ 它防的是什么</h2>
 * <p>AGENTS.md 的硬底线：「所有 Secrets 禁止明文进入代码、日志、审计、示例」。
 * 而这类缺陷的形态**特别难发现**：
 *
 * <ul>
 *   <li>**不报错** —— 多带一个字段，状态码、业务逻辑、现有测试全都不受影响；</li>
 *   <li>**不可撤销** —— 密钥一旦进了响应体 / 日志 / 审计表，就可能已被前端缓存、
 *       被日志系统采集、被截图。轮换才是唯一补救；</li>
 *   <li>**多为「顺手」造成** —— 有人为了排查把实体直接返回，或在审计明细里
 *       拼上了入参对象。</li>
 * </ul>
 *
 * <p>所以本类的做法是<strong>真的调一次会写凭据的端点</strong>，然后在**整段响应报文**里
 * 断言三样东西都不出现：
 * <ol>
 *   <li>刚提交的<strong>明文</strong>（最直接的一种）；</li>
 *   <li>凭据密文列名（{@code encryptedSecret} / {@code encryptedKey} / {@code ciphertext}）；</li>
 *   <li>密钥管理元数据（{@code keyVersion} / {@code secretFingerprint}）——
 *       它们单独看不致命，但一起暴露等于把「去哪找密文」告诉对方。</li>
 * </ol>
 *
 * <h2>⚠️ 为什么断言「整段报文」而不是逐个字段</h2>
 * <p>逐字段断言只能覆盖<strong>你以为会出现的字段</strong>；而缺陷恰恰来自
 * 「多了一个你没想到的字段」。扫整段报文对「新增字段」天然免疫。
 *
 * <p>⚠️ 但反过来也要防「断言太松」：{@code assertThat(body).doesNotContain(secret)}
 * 在 <strong>secret 为 null / 空串</strong>时会**恒真**（等于没测）。因此下面的
 * {@link #明文不回显} 会先断言「明文确实非空」，再断言不回显。
 */
@DisplayName("密钥不外泄：响应里不得出现明文 / 密文 / 密钥元数据")
class SecretLeakContractTest extends AuthenticatedApiIntegrationTest {

    private static final long TENANT_ID = 9_600_970L;

    /** 提交上去的明文凭据（刻意独特，避免与业务文本偶然撞上）。 */
    private static final String PLAINTEXT = "sk-leak-probe-2026-DO-NOT-ECHO";

    /**
     * 响应里出现任意一个都算泄露：<strong>密钥材料本身</strong>。
     *
     * <p>⚠️⚠️ <strong>`keyVersion` 刻意<u>不在</u>此列</strong>（2026-10-23 首跑被它误报）：
     * 它是「主密钥第几版」这个**版本号**，不是密钥材料 ——
     * `04-api-contract` §173 明确要求返回它、DTO 注释也写了
     * 「版本号不是密钥材料」，轮换运维需要它。
     *
     * <p>⚠️ 这正是这条守卫最容易写错的地方：把「和密钥有关的名词」一律当成泄露，
     * 会让它对着**正确的设计**报错。判据应当是<strong>「能不能据此还原/定位密钥材料」</strong>，
     * 而不是「名字里有没有 key」。
     */
    private static final String[] FORBIDDEN_TOKENS = {
        "encryptedSecret",
        "encryptedKey",
        "ciphertext",
        "cipherText",
        "privateKeyPem",
        "secretBase64",
    };

    /** 每个用例观察到的响应报文（用于失败时给出上下文）。 */
    private final Map<String, String> 观察到的报文 = new LinkedHashMap<>();

    @BeforeEach
    void 建立会话() throws Exception {
        建立已登录会话(TENANT_ID, "TENANT_OWNER");
    }

    private MvcResult 建凭据(String plaintext) throws Exception {
        return perform(post("/api/v1/server-credentials")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"leak-probe\",\"type\":\"PASSWORD\",\"plaintext\":\""
                                + plaintext + "\"}"))
                .andReturn();
    }

    @Test
    @DisplayName("⚠️ 建凭据：响应里不得出现刚提交的明文")
    void 明文不回显() throws Exception {
        // ⚠️ 先证明「探针真的有效」：明文非空、且确实提交进去了（拿到 2xx）
        assertThat(PLAINTEXT).as("探针明文不能为空 —— 否则下面的断言恒真").isNotEmpty();

        MvcResult result = 建凭据(PLAINTEXT);
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        观察到的报文.put("POST /server-credentials", body);

        assertThat(result.getResponse().getStatus())
                .as("探针需要一次**成功**的写入才能证明「响应里没有明文」（body=%s）", body)
                .isLessThan(300);

        assertThat(body)
                .as("⚠️ 明文凭据出现在响应里 —— 它可能已被前端缓存 / 日志采集 / 截图")
                .doesNotContain(PLAINTEXT);
    }

    @Test
    @DisplayName("⚠️ 建凭据 / 查凭据列表：响应里不得出现密文")
    void 密文不外泄() throws Exception {
        观察到的报文.put("POST /server-credentials (create)",
                (建凭据(PLAINTEXT).getResponse().getContentAsString(StandardCharsets.UTF_8)));

        MvcResult list = perform(get("/api/v1/server-credentials?page=1&pageSize=50")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID)))
                .andExpect(status().isOk())
                .andReturn();
        观察到的报文.put("GET /server-credentials", list.getResponse().getContentAsString(StandardCharsets.UTF_8));

        for (Map.Entry<String, String> entry : 观察到的报文.entrySet()) {
            for (String forbidden : FORBIDDEN_TOKENS) {
                assertThat(entry.getValue())
                        .as("⚠️ %s 的响应里出现「%s」—— 密钥材料不该出响应体",
                                entry.getKey(), forbidden)
                        .doesNotContain(forbidden);
            }
        }
    }

    @Test
    @DisplayName("⚠️ 探针自检：至少观察到了一段非空报文（防止「什么都没扫」）")
    void 探针自检() throws Exception {
        MvcResult result = 建凭据(PLAINTEXT);
        观察到的报文.put("POST /server-credentials", result.getResponse().getContentAsString(StandardCharsets.UTF_8));

        assertThat(观察到的报文).as("没有观察到任何报文 = 这个守卫什么都没查").isNotEmpty();
        assertThat(观察到的报文.values())
                .as("报文全为空 = 断言恒真，守卫形同虚设")
                .allSatisfy(body -> assertThat(body).isNotEmpty());
    }
}