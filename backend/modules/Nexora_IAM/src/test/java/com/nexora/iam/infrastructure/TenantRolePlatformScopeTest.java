package com.nexora.iam.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.iam.domain.model.PermissionCode;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * ⚠️ 平台级权限点不得落进租户角色（{@code OPEN-DECISIONS.md} O-58）。
 *
 * <h2>这条守卫防的是什么</h2>
 * <p>2026-10-31 实测：租户 1 的 {@code TENANT_OWNER} 调 {@code POST /api/v1/ai/providers}
 * （带 {@code confirmed}）→ <b>201，真的写进平台级表</b>（{@code tenant_id = 0}）。
 * 根因是 {@code TENANT_COMMON_CROSS} 里加了 <b>{@code "ai:"} 前缀</b>，
 * 而 {@code ai:manage} 的能力是「改 {@code base_url} = 把<b>全部租户</b>的数据导到另一个地址」——
 * 那是平台运营方的动作，不是租户对自己数据的动作。
 *
 * <h2>为什么断言「平台级权限点」而不是直接断言 {@code ai:manage}</h2>
 * <p>直接断言某个具体编码，只能挡住「这一个编码被加回去」；
 * 而这次的真实形状是<b>前缀放大</b>——一条 {@code "ai:"} 同时吞掉 view / invoke / sql:execute / manage。
 * 因此判据写成<b>集合关系</b>：<i>凡 {@code ai:platform:} 开头的点，租户角色一个都不许有</i>。
 * 加回前缀、或直接把 {@code ai:platform:manage} 写进租户清单，两种写法都会红。
 *
 * <h2>⚠️ 成对：收紧的那一半 + 保留的那一半</h2>
 * <p>只断言「租户不许有平台级点」时，把整个 {@code ai:} 从租户角色里删干净也能过 ——
 * 而后果是租户连 AI 页都打不开（全 403 且不报错，与 O-55 同型）。
 * 因此另有一条用例钉住「租户<b>仍然</b>持有 {@code ai:view}」。
 */
@DisplayName("⚠️ 平台级权限点不得落进租户角色（O-58）")
class TenantRolePlatformScopeTest {

    /** 「平台级」的机器可读定义：只有平台运营方该持有的编码前缀。 */
    private static final String PLATFORM_ONLY_PREFIX = "ai:platform:";

    /** 需要核对的租户级角色（{@code TENANT_MEMBER} 由别处的「恰好 N 个」用例钉住）。 */
    private static final List<String> TENANT_ROLE_CODES =
            List.of("TENANT_OWNER", "TENANT_ADMIN");

    /** 全部已注册编码 —— 与 {@code BuiltInRoleProvisioner} 运行时用的口径一致。 */
    private static Set<String> registeredCodes() {
        return IamPermissionCatalog.PERMISSION_POINTS.stream()
                .map(IamPermissionCatalog.PermissionPoint::code)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /** 按运行时同一套规则（精确编码 + 前缀展开）解析某内置角色最终持有的权限集。 */
    private static Set<String> resolve(String roleCode) {
        IamPermissionCatalog.BuiltInRoleDefinition definition =
                IamPermissionCatalog.BUILT_IN_ROLES.stream()
                        .filter(item -> roleCode.equals(item.code()))
                        .findFirst()
                        .orElseThrow(() -> new AssertionError("内置角色不存在：" + roleCode));
        return BuiltInRoleProvisioner.resolvePermissions(definition, registeredCodes()).stream()
                .map(PermissionCode::value)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    @Test
    @DisplayName("⚠️ 前提：确实存在平台级权限点（否则下面那条对空集恒真）")
    void 平台级权限点非空() {
        List<String> platformOnly = IamPermissionCatalog.PERMISSION_POINTS.stream()
                .map(IamPermissionCatalog.PermissionPoint::code)
                .filter(code -> code.startsWith(PLATFORM_ONLY_PREFIX))
                .toList();
        // ⚠️ 这条是**防假绿锚点**：若前缀写错（例如写成 "ai:platform" 少了冒号），
        //    下面的交集断言对任何租户角色都「通过」，而漏洞照旧存在。
        assertThat(platformOnly)
                .as("没有任何 %s* 权限点 —— 前缀写错会让「租户不许持有」那条恒真", PLATFORM_ONLY_PREFIX)
                .isNotEmpty();
        assertThat(platformOnly).contains("ai:platform:manage");
    }

    @Test
    @DisplayName("⚠️ 租户所有者/管理员<b>不</b>持有任何平台级 AI 权限点")
    void 租户角色不持有平台级权限点() {
        for (String roleCode : TENANT_ROLE_CODES) {
            Set<String> held = resolve(roleCode);
            assertThat(held)
                    .as("%s 不该持有平台级权限点 —— 持有 %s 等于能改 baseUrl，"
                            + "把全部租户的数据导到另一个地址", roleCode, PLATFORM_ONLY_PREFIX)
                    .noneMatch(code -> code.startsWith(PLATFORM_ONLY_PREFIX));
        }
    }

    @Test
    @DisplayName("⚠️ 成对：租户角色<b>仍然</b>持有 ai:view（收紧不能顺手把整块摘掉）")
    void 租户角色仍能看AI() {
        for (String roleCode : TENANT_ROLE_CODES) {
            assertThat(resolve(roleCode))
                    .as("%s 失去 ai:view ⇒ 租户连 AI 页都进不去（全 403 且不报错，O-55 同型）",
                            roleCode)
                    .contains("ai:view");
        }
    }

    @Test
    @DisplayName("⚠️ 成对：租户角色<b>仍然</b>能发起调用与执行提案（AI 功能对租户没被砍掉）")
    void 租户角色仍能使用AI() {
        for (String roleCode : TENANT_ROLE_CODES) {
            assertThat(resolve(roleCode))
                    .as("%s 失去 ai:invoke / ai:sql:execute ⇒ AI 页面对租户变成纯只读，"
                            + "而这不是 O-58 要解决的问题（O-58 只针对平台级配置）", roleCode)
                    .contains("ai:invoke", "ai:sql:execute");
        }
    }

    @Test
    @DisplayName("⚠️ 旧编码 ai:manage 已不存在（改名后不能留一个没人持有的死点）")
    void 旧编码已下线() {
        assertThat(registeredCodes())
                .as("ai:manage 还在目录里 ⇒ 它既没有端点要它、也没有角色持有它，"
                        + "下次有人写 @RequiresPermission(\"ai:manage\") 会得到一个永远 403 的端点")
                .doesNotContain("ai:manage");
    }
}
