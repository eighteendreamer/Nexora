package com.nexora.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.application.BuiltInRoleSyncService;
import com.nexora.iam.application.command.SyncBuiltInRolesCommand;
import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleCode;
import com.nexora.iam.domain.repository.RolePermissionRepository;
import com.nexora.iam.domain.repository.RoleRepository;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

/**
 * {@code O-55} 方案 ②（内置角色权限同步）的集成测试。
 *
 * <h2>⚠️ 这个用例在模拟什么</h2>
 * <p>「一个**已存在的**租户，其内置角色副本里缺了新模块的权限点」——
 * 这正是每一次真实升级的状态（{@code ensureForTenant} 跳过已存在角色，
 * 启动刷新只刷 {@code tenant_id = 0}）。
 * → 测试把角色的权限<b>裁到只剩 2 个</b>来复现它。
 *
 * <h2>⚠️ 未断言的东西（如实登记）</h2>
 * <p>审计行没有断言：审计走 {@code AuditEventPublisher}，而它在测试事务里不可读
 * （{@code MEMORY.md} 2.23：jdbc 直查与 MyBatis 不共享事务）。
 * → 审计的写入由 {@code CommandSupport.audit} 的既有覆盖保证。
 */
@DisplayName("O-55：内置角色权限同步（dry-run / 执行 / 缺确认 / 角色副本缺失）")
class BuiltInRoleSyncIntegrationTest extends AuthenticatedApiIntegrationTest {

    private static final long TENANT = 9_240_101L;

    /** 一个**从未** provision 内置角色的租户（用于 roleMissing 用例）。 */
    private static final long UNPROVISIONED_TENANT = 9_240_999L;

    @Autowired
    private BuiltInRoleSyncService syncService;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private RolePermissionRepository rolePermissionRepository;

    /** ⚠️ 用它断言「用户**真的**拿到权限」，而不是只看 role_permission 的行数。 */
    @Autowired
    private com.nexora.iam.domain.service.EffectivePermissionResolver permissionResolver;

    @BeforeEach
    void setUp() throws Exception {
        // ⚠️ 建会话会顺带 provision 内置角色（这是测试夹具，不是被测逻辑）
        建立已登录会话(TENANT, "TENANT_OWNER");
    }

    @Test
    @DisplayName("⚠️ dry-run 只算差异，<b>不写库</b>")
    void dryRun不写库() {
        long roleId = 造出老租户副本并裁到两个点();
        int before = rolePermissionRepository.findByRole(TENANT, roleId).size();

        BuiltInRoleSyncService.SyncResult result = syncService.sync(new SyncBuiltInRolesCommand(
                TENANT, List.of("TENANT_OWNER"), true, true, 0L));

        assertThat(result.dryRun()).isTrue();
        assertThat(result.totalToAdd())
                .as("裁到 2 个点之后，按目录应补的远不止 2 个")
                .isGreaterThan(2);
        assertThat(rolePermissionRepository.findByRole(TENANT, roleId))
                .as("⚠️ dry-run 写了库 —— 那是这个端点最危险的失败方式")
                .hasSize(before);
    }

    @Test
    @DisplayName("⚠️ 真正执行会补上新模块的权限点（这正是 O-55 要修的）")
    void 执行会补点() {
        long roleId = 造出老租户副本并裁到两个点();
        syncService.sync(new SyncBuiltInRolesCommand(
                TENANT, List.of("TENANT_OWNER"), false, true, 0L));

        List<String> after = rolePermissionRepository.findByRole(TENANT, roleId).stream()
                .map(PermissionCode::value)
                .toList();
        assertThat(after)
                .as("补完之后必须包含最新模块的权限点（ai: / plugin: / billing:）")
                .contains("ai:view", "billing:view", "plugin:view")
                .contains("tenant:view", "iam:user:view");
        assertThat(after).hasSizeGreaterThan(2);

        // ⚠️ 关键：断言**用户实际拿到的权限**（走 `EffectivePermissionResolver` 的真实路径），
        //    而不是只看 `role_permission` 有没有那几行 —— 两者之间还隔着
        //    「本租户优先 / 回退模板」的判定（`MEMORY.md` 2.2①：断言可观察结果）。
        Set<String> effective = permissionResolver.resolve(TENANT, currentUserId, 0L);
        assertThat(effective)
                .as("同步之后，用户的有效权限里必须出现新模块的点")
                .contains("ai:view", "billing:view", "plugin:view");
    }

    @Test
    @DisplayName("⚠️ 执行缺 confirmed → 428（dry-run 不要求确认）")
    void 执行缺确认被拒() {
        assertThatThrownBy(() -> syncService.sync(new SyncBuiltInRolesCommand(
                TENANT, List.of("TENANT_OWNER"), false, null, 0L)))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode().code())
                        .isEqualTo("CONFIRMATION_REQUIRED"));
    }

    @Test
    @DisplayName("⚠️ 该租户没有角色副本 → 只报告，<b>不创建</b>")
    void 角色副本缺失只报告() {
        BuiltInRoleSyncService.SyncResult result = syncService.sync(new SyncBuiltInRolesCommand(
                UNPROVISIONED_TENANT, List.of("TENANT_OWNER"), true, true, 0L));

        assertThat(result.roles()).hasSize(1);
        assertThat(result.roles().get(0).roleMissing())
                .as("⚠️ 同步端点不该顺手把角色建出来 —— 那是 provision 的职责")
                .isTrue();
        assertThat(result.totalToAdd()).isZero();
        // ⚠️ 用 findOwnedByCode 断言：findByCode 会回落平台模板，永远「有值」
        assertThat(roleRepository.findOwnedByCode(
                        UNPROVISIONED_TENANT, RoleCode.of("TENANT_OWNER")))
                .as("确认真的没有创建（也没有碰平台模板）")
                .isEmpty();
    }

    @Test
    @DisplayName("⚠️ 租户所有者调这个平台端点 → 403（权限点只在平台租户内持有）")
    void 租户角色无权调用() throws Exception {
        perform(post("/api/v1/iam/platform/tenants/" + TENANT + "/roles/sync-builtin")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"roleCodes\":[\"TENANT_OWNER\"],\"dryRun\":true}"))
                .andExpect(status().isForbidden());
    }

    /**
     * 把「本租户的 TENANT_OWNER 副本」的权限裁到只剩 2 个 —— 模拟**老租户**。
     *
     * <h2>⚠️ 副本是 provision 建的，本方法<b>不</b>插入</h2>
     * <p>本方法原先是自己 {@code roleRepository.save(...)} 插一行副本，并在注释里写着
     * 「新建租户没有租户级角色副本 —— {@code ensureForTenant} 用 {@code findByCode}
     * （含平台模板 0）判『已存在』，于是跳过」。⚠️ <b>那段注释描述的就是缺陷本身</b>
     * （{@code OPEN-DECISIONS.md} O-68），已于 2026-11-01 修掉：{@code ensure} 改用
     * {@code findOwnedByCode}，新租户<b>真的</b>会有自己的副本。
     *
     * <p>因此这里改成「取已有的副本 → 裁权限」：再插入会撞 {@code uk_iam_role_code}
     * （{@code (tenant_id, code)} 唯一）。而且这顺带成了一条<b>回归锚点</b>：
     * 若 {@code ensure} 又退回 {@code findByCode}，这里会立刻报
     * 「租户没有自己的 TENANT_OWNER 副本」。
     *
     * <p>O-55 真正命中的对象是「<b>副本在，但权限集冻在旧版本</b>」——
     * 裁到 2 个点正是这个形态。
     *
     * @return 角色标识
     */
    private long 造出老租户副本并裁到两个点() {
        Role copy = roleRepository.findOwnedByCode(TENANT, RoleCode.of("TENANT_OWNER"))
                .orElseThrow(() -> new AssertionError(
                        "租户 " + TENANT + " 没有自己的 TENANT_OWNER 副本"
                                + " —— 建会话时的 provision 没生效（O-68 回归）"));
        rolePermissionRepository.replace(
                TENANT,
                copy.getId(),
                List.of(PermissionCode.of("tenant:view"), PermissionCode.of("iam:user:view")));
        return copy.getId();
    }
}
