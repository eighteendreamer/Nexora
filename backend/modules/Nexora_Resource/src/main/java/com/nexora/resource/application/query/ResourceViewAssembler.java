package com.nexora.resource.application.query;

import com.nexora.project.api.ProjectSnapshot;
import com.nexora.resource.application.ResourceAccessGuard;
import com.nexora.resource.application.query.ResourceViews.ApplicationView;
import com.nexora.resource.application.query.ResourceViews.SuggestionView;
import com.nexora.resource.domain.model.DiscoveredContainer;
import com.nexora.resource.domain.model.ResourceApplication;
import com.nexora.resource.domain.service.ResourceResolvePolicy;
import com.nexora.resource.domain.service.ResourceResolvePolicy.ProjectBrief;
import com.nexora.resource.infrastructure.ProjectFacadeAdapter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import org.springframework.stereotype.Component;

/**
 * 「应用」读模型的<strong>装配</strong>（{@code 04-api-contract} §3.3）。
 *
 * <h2>⚠️⚠️ 本类从 {@code ResourceQueryService} 抽出来（**因为文件长度上限**）</h2>
 * <p>{@code pom.xml} 有一条 {@code checkstyle-service-length}：{@code *Service.java} 不得超过 500 行。
 * <p>⚠️ 而抽出它的理由不只是行数 —— {@code ResourceQueryService} 同时在做两件事：
 * <strong>「读什么」</strong>（查哪些数据）与<strong>「怎么拼」</strong>（把领域对象拼成读模型）。
 * <p><strong>判据（与 {@code DiscoveryOutcomeMapper} 同源）：文件长度上限的价值不在于限制行数，
 * 而在于它逼你把「两件事」分开。</strong>
 *
 * <h2>⚠️⚠️ 「建议」是<u>读时现算</u>的，且只看「可见项目」</h2>
 * <p>{@code 02-domain-model} §3.1：建议<strong>不落库</strong>，它是
 * {@link ResourceResolvePolicy} 的纯函数结果 —— 因此只有读时才有用户上下文。
 *
 * <h2>⚠️⚠️ 而「已确认的关联」的项目名<u>不能</u>用候选集解析</h2>
 * <p>候选集有两个会造成<strong>静默缺失</strong>的性质：最多 500 个、且按当前用户可见性过滤。
 * <p>⚠️ 于是「别人确认的关联」或「第 501 个项目」会表现为
 * 「界面显示已确认、但没有项目名」—— 而那是「应用」页最要紧的一列。
 * <p>→ 已确认的名字走 {@link ProjectFacadeAdapter#projectsByIds}（**按 id 直查**）。
 * <p><strong>判据：「建议」可以受可见性限制（建议错了会误导），
 * 而「已确认的事实」必须能显示出来。</strong>
 */
@Component
public class ResourceViewAssembler {

    private final ResourceAccessGuard guard;
    private final ProjectFacadeAdapter projectFacade;

    /**
     * 构造。
     *
     * @param guard         访问守卫（**取租户与当前用户**）
     * @param projectFacade M06 的项目门面适配器
     */
    public ResourceViewAssembler(ResourceAccessGuard guard, ProjectFacadeAdapter projectFacade) {
        this.guard = guard;
        this.projectFacade = projectFacade;
    }

    /**
     * 装配应用列表（**建议按需现算**）。
     *
     * @param applications 应用列表
     * @param containersOf 取「某台服务器上的容器」的函数
     *                     （**单机读用已加载的清单，跨机读用一次批量查询**）
     * @param serverNames  服务器标识 → 名称
     * @return 视图列表
     */
    public List<ApplicationView> applicationViews(
            List<ResourceApplication> applications,
            Function<ResourceApplication, List<DiscoveredContainer>> containersOf,
            Map<Long, String> serverNames) {
        if (applications.isEmpty()) {
            return List.of();
        }
        // ⚠️ 候选**一次取** —— 否则每个应用都要跨模块调一次 M06
        List<ProjectBrief> candidates = candidates();
        Map<Long, String> candidateNames = new HashMap<>();
        candidates.forEach(project -> candidateNames.put(project.id(), project.name()));

        // ⚠️ 已确认的关联：名字**按 id 直查**（不受可见性与 500 上限影响）
        Map<Long, String> linkedNames = linkedProjectNames(applications);

        return applications.stream()
                .map(application -> applicationView(
                        application,
                        countContainers(application, containersOf.apply(application)),
                        // ⚠️ 已确认的应用**不再给建议**
                        application.isLinked()
                                ? null
                                : suggestionOf(application, candidates, candidateNames),
                        serverNames.getOrDefault(application.serverId(), ""),
                        application.projectId() == null
                                ? null
                                : linkedNames.get(application.projectId())))
                .toList();
    }

    /**
     * 装配一个应用（**写操作返回用**）。
     *
     * @param application    应用
     * @param containerCount 容器数
     * @param suggestion     建议（可为 {@code null}）
     * @param serverName     所属服务器名
     * @param projectName    项目名（已确认时**必须有值**）
     * @return 视图
     */
    public ApplicationView applicationView(
            ResourceApplication application, int containerCount, SuggestionView suggestion,
            String serverName, String projectName) {
        return new ApplicationView(
                application.id(), application.key().value(), application.displayName(),
                application.serverId(), serverName,
                application.projectId(), projectName, application.confirmedAt(),
                suggestion, containerCount, application.version());
    }

    /**
     * 校验「目标项目存在且当前用户可见」（<strong>写路径</strong>，{@code confirmLink} 用）。
     *
     * <p><strong>为什么不能复用 {@link #candidates()}</strong>：那是<strong>读路径</strong>，
     * 项目模块查询失败时降级为<strong>空列表</strong>。用它来判定会让
     * 「项目模块挂了」被翻成 {@code RESOURCE_PROJECT_NOT_FOUND}（<strong>400</strong>
     * 「关联的目标项目不存在」）——用户会去核对一个本来正确的项目 id，
     * 或怀疑自己没有权限，而真相在另一个模块。
     *
     * <p>这与 M08 的 {@code isTaskWritable}、M09 的 {@code isRequirementWritable}
     * 是同一条判据：<strong>判定入口不能降级</strong>。
     *
     * @param tenantId  租户标识
     * @param userId    用户标识
     * @param projectId 目标项目标识
     * @return 项目简介；存在但不在可见范围内时为空
     * @throws com.nexora.core.common.exception.NexoraException 项目模块调用失败（503）
     */
    public Optional<ProjectBrief> requireVisibleProject(long tenantId, long userId, long projectId) {
        return projectFacade
                .requireVisibleProject(tenantId, userId, projectId)
                .map(project -> new ProjectBrief(project.id(), project.code(), project.name()));
    }

    /**
     * 取「当前用户可见的项目」作为建议候选（**一次取，整请求复用**）。
     *
     * @return 候选项目
     */
    public List<ProjectBrief> candidates() {
        List<ProjectSnapshot> projects =
                projectFacade.visibleProjects(guard.tenantId(), guard.currentUserId());
        return projects.stream()
                .map(project -> new ProjectBrief(project.id(), project.code(), project.name()))
                .toList();
    }

    /**
     * 解析「已确认的关联」的项目名（**按 id 直查**）。
     *
     * @param applications 应用列表
     * @return 项目标识 → 名称
     */
    public Map<Long, String> linkedProjectNames(List<ResourceApplication> applications) {
        List<Long> ids = applications.stream()
                .map(ResourceApplication::projectId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, String> names = new HashMap<>();
        projectFacade.projectsByIds(guard.tenantId(), ids)
                .forEach(project -> names.put(project.id(), project.name()));
        return names;
    }

    /**
     * 算一条建议（**纯函数 + 补上项目名**）。
     *
     * <p>⚠️ {@link ResourceResolvePolicy} <strong>只产出项目 id</strong>
     * （它是领域层的纯函数，不认识「项目名」这个展示概念）——
     * 名称由本方法用候选集补上。
     *
     * @param application  应用
     * @param candidates   候选项目
     * @param projectNames 项目 id → 名称
     * @return 建议；推不出来时为 {@code null}
     */
    public SuggestionView suggestionOf(
            ResourceApplication application, List<ProjectBrief> candidates,
            Map<Long, String> projectNames) {
        return ResourceResolvePolicy
                .suggest(application.key(), List.of(), candidates)
                .map(suggestion -> new SuggestionView(
                        suggestion.suggestedProjectId(),
                        projectNames.getOrDefault(suggestion.suggestedProjectId(), ""),
                        suggestion.reason(),
                        suggestion.confidence().name()))
                .orElse(null);
    }

    /**
     * 数一个应用下的容器。
     *
     * <h2>⚠️⚠️ 这条匹配规则在<u>本模块有两处落点</u>（已登记为技术债）</h2>
     * <ol>
     *   <li>本方法（**唯一实现**：算 {@code containerCount}）。</li>
     * </ol>
     * <p>⚠️ 曾经还有一处<b>写</b>的实现：{@code relinkContainersToApplications} 把归属物化到
     * {@code resource_container.application_id}。但那个列<b>只写不读</b>（本方法从不读它），
     * 于是同一规则有两份实现、<b>会分叉且不报错</b>。
     * <p>→ <b>2026-10-21 删掉了物化列与写它的 SQL</b>（迁移 {@code V1102}）：
     * 现在「容器属于哪个应用」<b>只有本方法这一处实现</b>。
     * 守卫见 {@code ResourceViewAssemblerCountTest}（3 例，含 Compose 与同名普通容器的歧义）。
     *
     * @param application 应用
     * @param containers  该应用<strong>所在服务器</strong>上的容器
     * @return 容器数
     */
    public static int countContainers(
            ResourceApplication application, List<DiscoveredContainer> containers) {
        String prefix = application.key().value();
        return (int) containers.stream()
                .filter(container -> {
                    String key = container.isComposeManaged()
                            ? "compose:" + container.composeProject().value()
                            : "container:" + container.name().value();
                    return key.equals(prefix);
                })
                .count();
    }
}
