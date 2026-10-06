package com.nexora.resource.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.tenant.TenantContext;
import com.nexora.resource.domain.ResourceErrorCode;
import com.nexora.resource.domain.model.ResourceApplication;
import com.nexora.resource.domain.repository.ResourceApplicationRepository;
import com.nexora.server.api.ServerQueryFacade;
import com.nexora.server.api.ServerSnapshot;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * 资源模块的访问守卫（{@code 01-module-design} §1）。
 *
 * <h2>⚠️ 它只做「可见性 + 存在性」，<u>不做</u>权限判定</h2>
 * <p>权限判定在 Web 层的 {@code @RequiresPermission}（M03 的拦截器）。
 * <p>⚠️ 本类<strong>不判断「这个用户能不能操作这台服务器」</strong> ——
 * 那是<strong>M10 的权限</strong>（{@code server:*}）。
 * M11 只看「它在本租户内存在」。
 *
 * <h2>⚠️⚠️ 它<u>不</u>读 M10 的服务器表</h2>
 * <p>服务器信息一律走 {@link ServerQueryFacade}（跨模块只能走 Facade）。
 * <p>⚠️ 本模块的 SQL <strong>不得 JOIN {@code infra.server}</strong> ——
 * 虽然同 schema，但<strong>同 schema 不构成跨模块读表的许可</strong>
 * （M10 的迁移头注释逐字写着这一条）。
 *
 * <h2>⚠️ 所有方法显式带 {@code tenantId}</h2>
 * <p>与 M09/M10 同源：<strong>不提供「不带租户」的重载</strong> ——
 * 跨租户读<strong>不会报错</strong>，只会静默读到别人的数据。
 */
@Component
public class ResourceAccessGuard {

    private final ResourceApplicationRepository applicationRepository;
    private final ServerQueryFacade serverQueryFacade;
    private final CurrentOperatorResolver operatorResolver;

    /**
     * 构造。
     *
     * @param applicationRepository 应用仓储
     * @param serverQueryFacade     M10 的服务器查询门面
     * @param operatorResolver      当前操作人
     */
    public ResourceAccessGuard(
            ResourceApplicationRepository applicationRepository,
            ServerQueryFacade serverQueryFacade,
            CurrentOperatorResolver operatorResolver) {
        this.applicationRepository = applicationRepository;
        this.serverQueryFacade = serverQueryFacade;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 当前租户。
     *
     * <p>⚠️ {@code TenantContext.requireId()} <strong>本身就返回 {@code long}</strong>
     * 并在无上下文时抛错 —— 不要再包一层「取字符串再解析」。
     * <p>（初稿写成 {@code Long.parseLong(TenantContext.requireId())}，
     * 而它已经是 {@code long} —— **编译期就被拦下了**。）
     *
     * @return 租户标识
     * @throws NexoraException 没有租户上下文
     */
    public long tenantId() {
        return TenantContext.requireId();
    }

    /**
     * 当前操作人。
     *
     * @return 操作人；无会话时为 {@code anonymous}
     */
    public String operator() {
        return operatorResolver.resolve();
    }

    /**
     * 当前用户主键（**读时算「建议」要用**）。
     *
     * <p>⚠️ 解析不到（未登录 / 标识非数字）时返回 {@code 0} ——
     * {@code 0} 会让「项目可见性」走「拿不到范围 → 不可见」的失败方向，
     * 而不是拿一个假标识去查。
     *
     * <p>⚠️ 与 M06 的 {@code ProjectAccessGuard.currentUserId()} **同一处理**
     * （它也是「解析不到返回 0」）—— 但<strong>不能复用它的实现</strong>
     * （那是 M06 的 {@code application} 包，跨模块不能 import）。
     *
     * @return 用户主键；不可用时返回 {@code 0}
     */
    public long currentUserId() {
        String operator = operator();
        if (operator == null || CurrentOperatorResolver.ANONYMOUS.equals(operator)) {
            return 0L;
        }
        try {
            return Long.parseLong(operator.trim());
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }

    /**
     * 要求服务器存在（**走 M10 的门面**）。
     *
     * @param serverId 服务器标识
     * @return 服务器快照
     * @throws NexoraException 不存在
     */
    public ServerSnapshot requireServer(long serverId) {
        return serverQueryFacade.findById(tenantId(), serverId)
                .orElseThrow(() -> new NexoraException(
                        ResourceErrorCode.RESOURCE_SERVER_NOT_FOUND, "服务器不存在：" + serverId));
    }

    /**
     * 要求应用存在。
     *
     * @param applicationId 应用标识
     * @return 应用
     * @throws NexoraException 不存在
     */
    public ResourceApplication requireApplication(long applicationId) {
        return applicationRepository.findById(tenantId(), applicationId)
                .orElseThrow(() -> new NexoraException(
                        ResourceErrorCode.RESOURCE_APPLICATION_NOT_FOUND,
                        "应用不存在：" + applicationId));
    }

    /**
     * 批量取服务器名（**一次调用，避免 N+1**）。
     *
     * <p>⚠️ 「应用」页要显示每个应用的<strong>来源服务器</strong>
     * （{@code 07-ui-pages} §2.5），而一页应用可能来自十几台服务器 ——
     * 逐个 {@link #requireServer} 是 N 次跨模块调用。
     * <p>⚠️ 走 M10 的 {@code findByIds}（它本身就是为避免 N+1 而存在的）。
     *
     * <p>⚠️ <strong>缺失的标识不出现在结果里</strong> ——
     * 调用方要按「取不到就显示空」处理，而不是抛错：
     * 一台服务器在两次请求之间被删掉，不该让整个列表打不开。
     *
     * @param serverIds 服务器标识集合（**空集合返回空 Map**）
     * @return 服务器标识 → 名称
     */
    public java.util.Map<Long, String> serverNames(java.util.Collection<Long> serverIds) {
        if (serverIds == null || serverIds.isEmpty()) {
            return java.util.Map.of();
        }
        java.util.Map<Long, String> names = new java.util.HashMap<>();
        serverQueryFacade.findByIds(tenantId(), serverIds)
                .forEach(snapshot -> names.put(snapshot.id(), snapshot.name()));
        return names;
    }

    /**
     * 查应用（不抛错）。
     *
     * @param applicationId 应用标识
     * @return 应用
     */
    public Optional<ResourceApplication> findApplication(long applicationId) {
        return applicationRepository.findById(tenantId(), applicationId);
    }
}
