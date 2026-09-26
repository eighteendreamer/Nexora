package com.nexora.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.core.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/**
 * <strong>O-19 契约守卫</strong>：租户 0（平台保留租户）下的读接口必须<strong>成功</strong>。
 *
 * <h2>为什么这个场景是「真实可达」的</h2>
 *
 * <p>O-19 原文写于「平台管理员打开需求列表会 500」。这一点值得确认，因为
 * 如果租户 0 根本登录不了，那这个缺陷就只是理论问题。实际是：
 *
 * <ol>
 *   <li>{@code PlatformAdminBootstrapInitializer} 在首次启动时创建一个
 *       <strong>归属租户 0 的真实账号</strong>；</li>
 *   <li>它的日志<strong>明确指引运维</strong>「登录时用请求头 X-Tenant-Id 指定」
 *       {@code 0}；</li>
 *   <li>{@code PLATFORM_ADMIN} 角色持有 {@code project:} 与 {@code requirement:}
 *       前缀（{@code IamPermissionCatalog}），因此权限拦截<strong>放行</strong>，
 *       请求会真正走到业务层。</li>
 * </ol>
 *
 * <p>也就是说：<strong>这是运维照着手册操作的必经路径</strong>，不是边界情况。
 *
 * <h2>决议（2026-09-26）：允许查询，租户 0 返回空集</h2>
 *
 * <p>修复前，<strong>同一个模块对同一个输入（{@code tenantId = 0}）给出两种行为</strong>：
 *
 * <table border="1">
 *   <caption>修复前后的两条路径</caption>
 *   <tr><th>路径</th><th>代码</th><th>修复前</th><th>修复后</th></tr>
 *   <tr><td>M06 自己的控制器</td>
 *       <td>{@code ProjectController} → {@code ProjectAccessGuard.tenantId()}
 *           → {@code TenantContext.requireId()}</td>
 *       <td>接受（{@code requireId} 只拒绝 null / 空白 / 非数字）</td>
 *       <td>接受（未改）</td></tr>
 *   <tr><td>M06 对外的可见性门面</td>
 *       <td>{@code ProjectVisibilityFacadeImpl} → {@code requirePositive}</td>
 *       <td><strong>拒绝</strong>（500 + {@code PROJECT_API_DEPENDENCY_MISSING}）</td>
 *       <td><strong>接受</strong>，返回空集</td></tr>
 * </table>
 *
 * <p>选「允许」而不是「统一拒绝」的理由：{@code 0} 是<strong>合法租户标识</strong>
 * （{@code Role.PLATFORM_TENANT_ID}），{@code TenantContext.requireId()} 也接受它；
 * 「租户 0 下的项目集合」语义就是<strong>空集</strong>（项目行恒带真实租户 id），
 * 这不是错误。而原实现的错误码与 HTTP 状态<strong>都指向错误的排查方向</strong>——
 * {@code *_API_DEPENDENCY_MISSING} 的语义是「跨模块依赖不可用」，{@code 500} 的语义是
 * 「服务端故障」，真实原因却是「入参被本模块拒绝」。
 *
 * <p><strong>本测试断言的是目标行为，不是现状。</strong>它同时钉住两条路径，
 * 使得「同一个输入两种结论」这种不自洽一旦回归就会立刻失败。
 */
class TenantZeroReadContractTest extends AuthenticatedApiIntegrationTest {

    /** 平台保留租户标识，与 {@code Role.PLATFORM_TENANT_ID} 一致。 */
    private static final long PLATFORM_TENANT_ID = 0L;

    @AfterEach
    void 清理租户上下文() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("O-19：租户 0 下项目列表与需求列表都必须成功（同一输入不能有两种结论）")
    void 租户0下读接口一律成功() throws Exception {
        // 平台管理员账号归属租户 0，且持有 project: / requirement: 前缀，
        // 因此权限拦截放行，请求会真正进入业务层
        建立已登录会话(PLATFORM_TENANT_ID, "PLATFORM_ADMIN");

        // 路径 1：M06 自己的控制器（走 TenantContext.requireId，一直接受 0）
        MvcResult viaController = perform(get("/api/v1/projects")
                .header("X-Tenant-Id", String.valueOf(PLATFORM_TENANT_ID)))
                .andReturn();

        // 路径 2：M07 的需求列表。它经 ProjectVisibilityFacade 求可见项目集合，
        // 修复前该门面用 requirePositive 拒绝 0 → 500；修复后返回空集 → 200
        MvcResult viaFacade = perform(get("/api/v1/requirements?page=1&pageSize=5")
                .header("X-Tenant-Id", String.valueOf(PLATFORM_TENANT_ID)))
                .andReturn();

        String controllerBody = viaController.getResponse().getContentAsString();
        String facadeBody = viaFacade.getResponse().getContentAsString();

        assertThat(viaController.getResponse().getStatus())
                .as("M06 控制器必须接受租户 0；响应=%s", controllerBody)
                .isEqualTo(200);

        assertThat(viaFacade.getResponse().getStatus())
                .as("M07 需求列表必须接受租户 0（决议：返回空集而不是报错）。"
                        + "若此处为 500 + API_DEPENDENCY_MISSING，说明门面的参数校验又回退了；"
                        + "响应=%s", facadeBody)
                .isEqualTo(200);

        // 空集而不是「因为报错所以看不到」：租户 0 下不可能有项目，
        // 因此需求列表必然是空的。这条断言把「返回 200 但其实是降级/越权」排除掉
        assertThat(facadeBody)
                .as("租户 0 下没有任何项目，需求列表必须是空集；响应=%s", facadeBody)
                .contains("\"total\":0");
    }

    @Test
    @DisplayName("O-19：租户 0 下项目详情也必须一致拒绝（不能「列表空、详情却能打开」）")
    void 租户0下项目详情不可见() throws Exception {
        // 与可见性门面的两个方法必须一致：visibleProjects 返回空集，
        // isProjectVisible 也必须返回 false。否则会出现「列表里看不到、
        // 但按 id 直接访问详情能打开」——一个静默的越权形状
        建立已登录会话(PLATFORM_TENANT_ID, "PLATFORM_ADMIN");

        MvcResult result = perform(get("/api/v1/projects/1")
                .header("X-Tenant-Id", String.valueOf(PLATFORM_TENANT_ID)))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        int status = result.getResponse().getStatus();

        assertThat(status)
                .as("租户 0 下项目 1 必然不可见，因此不能返回 200 + 项目内容。"
                        + "契约上「不存在」与「不可见」同形（均为 404），"
                        + "若返回 200 说明可见性判定与列表不一致；响应=%s", body)
                .isNotEqualTo(200);
    }
}
