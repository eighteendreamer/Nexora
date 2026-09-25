package com.nexora.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.dev33.satoken.stp.StpUtil;
import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.core.tenant.TenantContext;
import com.nexora.core.tenant.TenantSession;
import com.nexora.iam.infrastructure.TenantContextInterceptor;
import com.nexora.tenant.domain.model.MemberType;
import com.nexora.tenant.domain.model.Tenant;
import com.nexora.tenant.domain.model.TenantCode;
import com.nexora.tenant.domain.model.TenantMember;
import com.nexora.tenant.domain.model.TenantName;
import com.nexora.tenant.domain.repository.TenantMemberRepository;
import com.nexora.tenant.domain.repository.TenantRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 租户从<strong>会话</strong>推导的端到端守卫（{@code docs/OPEN-DECISIONS.md} O-1）。
 *
 * <p><strong>本类为什么必须存在</strong>：O-1 之前租户只存在于请求头里，
 * 服务端每个请求都重新信一次调用方自报的租户。改法（登录时写会话、之后从会话读）
 * 一旦漏接，表现是<strong>前后端行为分叉</strong>——前端以为不再需要带租户头、
 * 后端仍在等头，于是「登录能用、其它接口全 400」，且<strong>不报任何错</strong>。
 * 这与 O-18 是同一类「接线断在接缝上」的故障，只能靠<strong>走 HTTP 的断言</strong>发现。
 *
 * <p>覆盖五件事：
 * <ol>
 *   <li><strong>会话独立成立</strong>：已登录后即使<strong>不带</strong> {@code X-Tenant-Id}，
 *       需要租户的接口也能用（租户来自会话）——本次改动的核心收益；</li>
 *   <li><strong>会话优先于请求头</strong>：带上<strong>别人的</strong>租户头，
 *       拿到的仍是会话里的租户（伪造头不改变身份）——安全性提升；</li>
 *   <li><strong>登录把租户写进会话</strong>：登录成功后 {@link TenantSession} 能读回；</li>
 *   <li><strong>登出清掉会话租户</strong>：避免残留被下次登录或他人沿用；</li>
 *   <li><strong>切换租户跨请求生效</strong>：切换写的是会话，后续请求读到新租户
 *       （这是修复前的静默故障：返回 200 却从未生效）。</li>
 * </ol>
 *
 * <p>刻意<strong>不</strong>手工设置 {@code TenantContext}：那会让断言退化成
 * 「自己给自己发通行证」，正是 O-18 躲过 663 个测试的原因。
 */
class TenantFromSessionIntegrationTest extends AuthenticatedApiIntegrationTest {

    private static final long TENANT_ID = 9_720_001L;
    private static final long OTHER_TENANT_ID = 9_720_002L;

    @Autowired
    private TenantMemberRepository memberRepository;

    @Autowired
    private TenantRepository tenantRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("已登录后不带 X-Tenant-Id，靠会话也能通过租户校验")
    void 会话提供租户后无需请求头() throws Exception {
        String token = 建立已登录会话(TENANT_ID, "TENANT_OWNER");

        // 前置断言：线程上没有租户上下文，租户只能来自会话。
        // 若这里不为空，本用例就失去了意义。
        assertThat(TenantContext.get()).isNull();

        // 刻意不带 X-Tenant-Id：这正是 O-1 之后前端的正常行为（前端不再维护该头）
        mockMvc.perform(get("/api/v1/iam/users")
                        .header("nexora-token", token)
                        .param("page", "1")
                        .param("pageSize", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SUCCESS"));

        // 另一个模块的接口：控制器直接读 TenantContext.requireId()，
        // 证明租户确实由拦截器从会话建立，而不是被 IAM 的控制器顺手补上
        mockMvc.perform(get("/api/v1/system/configs").header("nexora-token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SUCCESS"));
    }

    @Test
    @DisplayName("会话优先于请求头：带别人的租户头，仍以会话中的租户为准")
    void 请求头不能覆盖会话中的租户() throws Exception {
        String token = 建立已登录会话(TENANT_ID, "TENANT_OWNER");

        // 用当前租户建一条数据，作为「我确实在 TENANT_ID 下」的证据
        String username = "sess" + System.nanoTime();
        perform(post("/api/v1/iam/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"%s","displayName":"会话租户测试","password":"%s"}
                                """.formatted(username, TEST_PASSWORD)))
                .andExpect(status().isCreated());

        // 带上「别的租户」的头 + 自己的令牌：若请求头赢了，这里会以 OTHER_TENANT_ID 查询，
        // 查不到刚建的账号（total = 0）；若会话赢了，查得到（total = 1）。
        // O-1 之前是前者——调用方自报租户即可改变服务端认定的身份。
        mockMvc.perform(get("/api/v1/iam/users")
                        .header("nexora-token", token)
                        .header(TenantContextInterceptor.TENANT_HEADER, String.valueOf(OTHER_TENANT_ID))
                        .param("keyword", username)
                        .param("page", "1")
                        .param("pageSize", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));
    }

    @Test
    @DisplayName("登录把租户写进会话：TenantSession 能按账号读回")
    void 登录后会话中存在租户() throws Exception {
        String token = 建立已登录会话(TENANT_ID, "TENANT_OWNER");

        String loginId = String.valueOf(StpUtil.getLoginIdByToken(token));
        assertThat(TenantSession.from(loginId)).isEqualTo(String.valueOf(TENANT_ID));
    }

    @Test
    @DisplayName("登出清掉会话中的租户：不留下可被沿用的残留")
    void 登出后会话中不再有租户() throws Exception {
        String token = 建立已登录会话(TENANT_ID, "TENANT_OWNER");
        String loginId = String.valueOf(StpUtil.getLoginIdByToken(token));
        assertThat(TenantSession.from(loginId)).isEqualTo(String.valueOf(TENANT_ID));

        mockMvc.perform(post("/api/v1/iam/auth/logout")
                        .header("nexora-token", token)
                        .header(TenantContextInterceptor.TENANT_HEADER, String.valueOf(TENANT_ID)))
                .andExpect(status().isOk());

        // 残留租户不报错，只会让下一个使用者（或下次登录未覆盖时）看到上一个租户的数据，
        // 因此这里必须断言它被清掉
        assertThat(TenantSession.from(loginId)).isNull();
    }

    @Test
    @DisplayName("切换租户写入会话：后续请求（不带任何租户头）读到新租户")
    void 切换租户跨请求生效() throws Exception {
        String token = 建立已登录会话(TENANT_ID, "TENANT_OWNER");
        String userId = String.valueOf(StpUtil.getLoginIdByToken(token));

        // 切换的前置条件：目标租户存在，且该账号在其中是生效成员。
        // 两者都直接落仓储（夹具层面）——「如何成为成员」不是本用例要验证的行为。
        long targetTenantId = 落库租户并供应角色("switch-target");
        建立租户成员关系(targetTenantId, userId);

        assertThat(memberRepository.findActiveTenantIdsByUser(userId))
                .as("仓储必须能按 userId 查出刚落的成员关系")
                .contains(targetTenantId);
        assertThat(角色权限点数(targetTenantId, "TENANT_OWNER"))
                .as("目标租户的 TENANT_OWNER 必须已建出且带权限点；"
                        + "为 0 说明内置角色没建出来，后续 403 会指向权限配置而误导排查")
                .isPositive();

        // 切换：只带令牌，不带任何租户头
        mockMvc.perform(post("/api/v1/tenants/switch")
                        .header("nexora-token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tenantId":%d}
                                """.formatted(targetTenantId)))
                .andExpect(status().isOk());

        // 下一个请求（同样不带租户头）：租户必须是切换后的那个。
        // O-1 之前这一步会回到原租户——切换返回 200 却从未生效，是静默故障。
        assertThat(TenantSession.from(userId)).isEqualTo(String.valueOf(targetTenantId));

        // 再从 HTTP 侧确认一次：不带租户头也能以新租户访问。
        //
        // 刻意选 GET /tenants/current 而不是 GET /iam/users：后者要 iam:user:view，
        // 会把本用例变成「这条权限在不在」的断言，而本用例要验的是租户解析。
        // /tenants/current 无 @RequiresPermission，且控制器直接读 TenantContext.requireId()，
        // 返回体就是租户主键——租户从哪来、是哪一个，一次断言全查清。
        mockMvc.perform(get("/api/v1/tenants/current").header("nexora-token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(targetTenantId));
    }

    @Test
    @DisplayName("切换租户拒绝跨租户：目标不在我可访问的租户里时被拒")
    void 切到非所属租户被拒() throws Exception {
        String token = 建立已登录会话(TENANT_ID, "TENANT_OWNER");

        // 建一个该账号**不属于**的租户：租户存在且状态可访问（角色也备齐，
        // 排除「租户本身不可访问」这个无关因素），但**没有成员关系**。
        // 这样被拒的理由只可能是 O-1 的归属校验。
        long foreignTenantId = 落库租户并供应角色("switch-foreign");

        mockMvc.perform(post("/api/v1/tenants/switch")
                        .header("nexora-token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tenantId":%d}
                                """.formatted(foreignTenantId)))
                .andExpect(status().is4xxClientError());

        // 拒绝之后会话里的租户未被改动——否则「切失败但生效」比不切更危险
        String userId = String.valueOf(StpUtil.getLoginIdByToken(token));
        assertThat(TenantSession.from(userId)).isEqualTo(String.valueOf(TENANT_ID));
    }

    // ------------------------------------------------------------ 夹具

    /**
     * 建一个租户并落库，返回它<strong>实际拿到的主键</strong>。
     *
     * <p>主键由数据库序列生成，无法预先指定，因此本类<strong>不写死租户常量</strong>——
     * 写死会依赖「序列恰好产生那个值」这种不成立的前提。
     *
     * <p>直接落仓储而不是走接口：租户接口需要平台级权限，本类要验证的是租户解析，
     * 不是租户创建。
     *
     * <p><strong>本方法只建租户行，不建内置角色</strong>——后者由
     * {@link #供应租户内置角色(long)} 显式完成。原因见该方法的说明。
     *
     * @param tag 用于生成唯一租户编码的后缀
     * @return 落库后的租户主键
     */
    private long 落库租户(String tag) {
        return tenantRepository
                .save(Tenant.create(
                        TenantCode.of("sess-" + tag),
                        TenantName.of("会话租户测试"),
                        null,
                        "test-fixture"))
                .getId();
    }

    /**
     * 建一个<strong>带齐内置角色</strong>的租户。
     *
     * <p>与 {@link #落库租户(String)} 的区别只在「要不要建角色」：
     * 需要在该租户下<b>登录</b>或<b>判定权限</b>时用本方法（登录要按角色码取内置角色，
     * 缺角色会直接抛 {@code IllegalStateException}）；
     * 只做「租户是否存在、是否可访问」的归属校验时用前者即可。
     *
     * @param tag 用于生成唯一租户编码的后缀
     * @return 落库并完成内置角色供给后的租户主键
     */
    private long 落库租户并供应角色(String tag) {
        long tenantId = 落库租户(tag);
        供应租户内置角色(tenantId);
        return tenantId;
    }

    /**
     * 用 SQL 直接为该租户建出内置角色副本。
     *
     * <p><strong>为什么不用 {@code BuiltInRoleProvisioner.ensureForTenant}</strong>：
     * 生产链路上内置角色由 {@code TenantCreatedListener}（M01 事件 → M03 订阅）建立，
     * 而该监听器是 {@code @ApplicationModuleListener}——展开后为
     * {@code @Async + @Transactional(REQUIRES_NEW) + @TransactionalEventListener}。
     * 也就是说它会<strong>在另一个线程里另开一个事务</strong>执行，
     * 因此<strong>读不到本测试事务中尚未提交的租户行</strong>。
     *
     * <p>本类带类级 {@code @Transactional}（用例结束回滚），若此处依赖事件，
     * 角色永远不会被建出来——而缺角色会让后续断言以 <strong>403「缺少权限」</strong>
     * 的形式失败，指向权限配置，把排查引到完全错误的方向上去。
     * 仓库里 {@code TenantCreatedSubscriptionIntegrationTest} 正是为此
     * <strong>刻意不加</strong> {@code @Transactional}（见该类的说明）。
     *
     * <p>因此这里<strong>只取模板的权限点</strong>（{@code tenant_id = 0}），
     * 复制到目标租户名下，等价于 {@code ensureForTenant} 的效果，
     * 但走调用方自己的事务，立刻可见。复制的是<strong>模板本身</strong>而非用户的裁剪，
     * 对本类「只关心角色存在与权限点齐备」的用途是准确的。
     *
     * @param tenantId 目标租户主键
     */
    private void 供应租户内置角色(long tenantId) {
        // 1) 建角色行：id 由序列生成，只复制模板（tenant_id = 0）的 7 个内置角色。
        jdbcTemplate.update(
                "INSERT INTO core.iam_role"
                        + " (tenant_id, code, name, scope, description, built_in, status, version,"
                        + "  created_at, created_by, updated_at, updated_by)"
                        + " SELECT ?, code, name, scope, description, built_in, status, version,"
                        + "        now(), 'test-fixture', now(), 'test-fixture'"
                        + " FROM core.iam_role WHERE tenant_id = 0",
                tenantId);

        // 2) 复制权限点：按 code 把「租户角色 id ← 模板权限点」对上。
        //    id 列是自增主键，**必须显式排除**——不写它，role_id 会被当成 id，
        //    表现为「角色建了、权限一条没有」，且不报错。
        //    这里刻意不用 findAll + replace：findAll 的可见租户是 [本租户, 0]，
        //    会把模板角色一并返回，导致 replace 撞上模板 id（见该类说明中的踩坑记录）。
        jdbcTemplate.update(
                "INSERT INTO core.iam_role_permission"
                        + " (tenant_id, role_id, permission_code, created_at, created_by)"
                        + " SELECT t.tenant_id, t.id, rp.permission_code, now(), 'test-fixture'"
                        + " FROM core.iam_role t"
                        + " JOIN core.iam_role r ON r.tenant_id = 0 AND r.code = t.code"
                        + " JOIN core.iam_role_permission rp ON rp.role_id = r.id AND rp.tenant_id = 0"
                        + " WHERE t.tenant_id = ?",
                tenantId);
    }

    /**
     * 统计某租户下某内置角色的权限点数量。
     *
     * <p>用于在断言权限行为<strong>之前</strong>先确认角色本身存在。
     * 若跳过这一步，角色缺失会以 403「缺少权限 xxx」的形式暴露，
     * 把排查方向引向「权限点配置」，而真实原因是「角色压根没建出来」。
     *
     * @param tenantId 租户主键
     * @param code     内置角色编码
     * @return 权限点数量
     */
    private int 角色权限点数(long tenantId, String code) {
        Integer count =
                jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM core.iam_role_permission rp"
                                + " JOIN core.iam_role r ON r.id = rp.role_id AND r.tenant_id = rp.tenant_id"
                                + " WHERE r.tenant_id = ? AND r.code = ?",
                        Integer.class,
                        tenantId,
                        code);
        return count == null ? 0 : count;
    }

    /**
     * 在指定租户下为该账号建立成员关系（切换租户的前置条件）。
     *
     * <p>`tenant_member` 有指向 `tenant` 的外键，因此租户必须先落库。
     *
     * @param tenantId 已落库的租户主键
     * @param userId   账号标识
     */
    private void 建立租户成员关系(long tenantId, String userId) {
        memberRepository.save(TenantMember.create(tenantId, userId, MemberType.MEMBER, "test-fixture"));
    }
}
