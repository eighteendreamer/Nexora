package com.nexora.resource.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.PageResult;
import com.nexora.resource.application.query.ResourceViewAssembler;
import com.nexora.resource.application.query.ResourceViews.ApplicationView;
import com.nexora.resource.application.query.ResourceViews.ChangeView;
import com.nexora.resource.application.query.ResourceViews.DiscoveryRunView;
import com.nexora.resource.application.query.ResourceViews.RunCommandView;
import com.nexora.resource.application.query.ResourceViews.ServerResourceView;
import com.nexora.resource.domain.ResourceErrorCode;
import com.nexora.resource.domain.event.ResourceApplicationLinkedEvent;
import com.nexora.resource.domain.model.DiscoveredContainer;
import com.nexora.resource.domain.model.DiscoveryRun;
import com.nexora.resource.domain.model.ResourceApplication;
import com.nexora.resource.domain.model.ResourceContainerRef;
import com.nexora.resource.domain.model.ResourceInventory;
import com.nexora.resource.domain.model.RunCommandOutcome;
import com.nexora.resource.domain.repository.DiscoveryRunRepository;
import com.nexora.resource.domain.repository.ResourceApplicationRepository;
import com.nexora.resource.domain.repository.ResourceInventoryRepository;
import com.nexora.resource.domain.service.DiscoveryDiffPolicy;
import com.nexora.resource.domain.service.ResourceResolvePolicy.ProjectBrief;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 资源模块的读服务（{@code 04-api-contract} §3）。
 *
 * <h2>⚠️⚠️ 本类只说「读什么」，装配在 {@link ResourceViewAssembler}</h2>
 * <p>领域对象 → 读模型的拼装（建议、项目名、容器数）<strong>全部委托</strong>给它 ——
 * 因为那些规则<strong>不只本类用</strong>（写操作返回的也是同一个视图）。
 * <p>⚠️ 初稿把它们写在本类里，于是
 * {@code confirmLink} / {@code unlink} 各自拼了一遍，而两处都
 * <strong>把 {@code projectName} 写死成 {@code null}、把 {@code containerCount} 写死成 0</strong> ——
 * 界面因此只能显示一个项目 id，而「属于哪个项目」正是「应用」页最要紧的一列。
 * <p><strong>判据：同一规则只能有一处实现</strong>（{@code AGENTS.md} 硬约束 ②）。
 *
 * <h2>⚠️⚠️ 「建议」是<u>读时现算</u>的</h2>
 * <p>{@code 02-domain-model} §3.1：建议<strong>不落库</strong>，是纯函数结果。
 * 因此「用户的决定 vs 平台的推断」是<strong>结构性</strong>的区分：
 * <strong>存下来的 = 用户的决定；算出来的 = 平台的推断。</strong>
 * <p>⚠️ 这比一个标志位更强 —— 标志位可能被写错（忘记设、设反），
 * 而「存 vs 算」<strong>不可能写错</strong>。
 *
 * <h2>⚠️⚠️ 建议只针对「当前用户可见的项目」</h2>
 * <p>否则会建议一个用户<strong>打不开</strong>的项目（点进去 403），
 * 而用户会以为「平台坏了」。
 * <p>⚠️ 这也正是「建议不落库」的直接收益：
 * <strong>只有读时才有用户上下文</strong>（发现跑在异步线程上，见 {@code 04-api-contract} §1.3）。
 */
@Service
@Transactional(readOnly = true)
public class ResourceQueryService {

    private final ResourceAccessGuard guard;
    private final ResourceWriteSupport writeSupport;
    private final ResourceInventoryRepository inventoryRepository;
    private final ResourceApplicationRepository applicationRepository;
    private final DiscoveryRunRepository runRepository;
    private final ResourceViewAssembler assembler;

    /**
     * 构造。
     *
     * @param guard                 访问守卫
     * @param writeSupport          写支持（**乐观锁校验的唯一入口**）
     * @param inventoryRepository   资源清单仓储
     * @param applicationRepository 应用仓储
     * @param runRepository         轮次仓储
     * @param assembler             读模型装配
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public ResourceQueryService(
            ResourceAccessGuard guard,
            ResourceWriteSupport writeSupport,
            ResourceInventoryRepository inventoryRepository,
            ResourceApplicationRepository applicationRepository,
            DiscoveryRunRepository runRepository,
            ResourceViewAssembler assembler) {
        this.guard = guard;
        this.writeSupport = writeSupport;
        this.inventoryRepository = inventoryRepository;
        this.applicationRepository = applicationRepository;
        this.runRepository = runRepository;
        this.assembler = assembler;
    }

    /**
     * 读一台服务器的完整资源（6 类一次给）。
     *
     * @param serverId 服务器标识
     * @return 资源视图
     * @throws NexoraException 服务器不存在（404）
     */
    public ServerResourceView serverResources(long serverId) {
        long tenantId = guard.tenantId();
        String serverName = guard.requireServer(serverId).name();

        ResourceInventory inventory = inventoryRepository.loadByServer(tenantId, serverId);
        List<ResourceApplication> applications =
                applicationRepository.listByServer(tenantId, serverId);
        Optional<DiscoveryRun> lastRun =
                runRepository.listByServer(tenantId, serverId, 1, 1).stream().findFirst();

        return new ServerResourceView(
                serverId,
                lastRun.map(DiscoveryRun::id).orElse(null),
                lastRun.map(run -> run.status().code()).orElse(null),
                lastRun.map(DiscoveryRun::finishedAt).orElse(null),
                assembler.applicationViews(
                        applications, application -> inventory.containers(),
                        Map.of(serverId, serverName)),
                inventory.containers(), inventory.images(), inventory.volumes(),
                inventory.networks(), inventory.composeProjects(), inventory.nginxSites());
    }

    /**
     * 跨服务器列容器（**「资源」页用**）。
     *
     * @param serverId   服务器标识（可为 {@code null}）
     * @param state      状态（可为 {@code null}）
     * @param keyword    名称关键字（可为 {@code null}）
     * @param pageNumber 页码
     * @param pageSize   每页条数
     * @return 分页结果
     */
    public PageResult<ResourceContainerRef> listContainers(
            Long serverId, String state, String keyword, int pageNumber, int pageSize) {
        long tenantId = guard.tenantId();
        List<ResourceContainerRef> records =
                inventoryRepository.listContainers(
                        tenantId, serverId, state, keyword, pageNumber, pageSize);
        long total = inventoryRepository.countContainers(tenantId, serverId, state, keyword);
        return PageResult.of(records, pageNumber, pageSize, total);
    }

    /**
     * 跨服务器列应用（**「应用」页用**）。
     *
     * <h2>⚠️⚠️ 为什么是跨服务器（而不是「先选服务器」）</h2>
     * <p>{@code 07-ui-pages} §2.5 的列里有<strong>「来源（所属服务器）」</strong> ——
     * 这说明它是跨服务器的视图。
     * <p>⚠️ 与「进程」页（§2.4 明写「必须先选服务器」）刻意不同：
     * 进程是<strong>即时快照</strong>、必须实时拉取；
     * 而应用是<strong>已落库的观测结果</strong>，可以一次列出。
     *
     * <h2>⚠️ 两次跨模块/跨表调用都是「一次」而不是「每行一次」</h2>
     * <ol>
     *   <li>容器：{@link ResourceInventoryRepository#listContainersByServers} 一次取回本页涉及的服务器；</li>
     *   <li>服务器名：{@link ResourceAccessGuard#serverNames} 走 M10 的 {@code findByIds}。</li>
     * </ol>
     * <p>⚠️ 否则一页 20 个应用来自 10 台服务器时，就是 <strong>10 次「每台 6 张表」</strong>。
     *
     * @param serverId   服务器标识（可为 {@code null}）
     * @param projectId  项目标识（可为 {@code null}）——
     *                   ⚠️ 非空时是「**某个项目下的应用**」（项目详情页的 Tab 用）
     * @param keyword    应用名 / 身份关键字（可为 {@code null}）
     * @param pageNumber 页码
     * @param pageSize   每页条数
     * @return 分页结果
     */
    public PageResult<ApplicationView> listApplications(
            Long serverId, Long projectId, String keyword, int pageNumber, int pageSize) {
        long tenantId = guard.tenantId();
        List<ResourceApplication> applications = applicationRepository.listByTenant(
                tenantId, serverId, projectId, keyword, pageNumber, pageSize);
        long total = applicationRepository.countByTenant(tenantId, serverId, projectId, keyword);
        if (applications.isEmpty()) {
            return PageResult.of(List.of(), pageNumber, pageSize, total);
        }

        List<Long> serverIds = applications.stream()
                .map(ResourceApplication::serverId).distinct().toList();
        // ⚠️ 一次取回这些服务器上的**全部容器**，再按服务器分组 ——
        //    归属判定仍由装配层用**同一条规则**算（不读 application_id，见装配类的说明）
        Map<Long, List<DiscoveredContainer>> containersByServer = new HashMap<>();
        inventoryRepository.listContainersByServers(tenantId, serverIds).forEach(ref ->
                containersByServer.computeIfAbsent(ref.serverId(), key -> new java.util.ArrayList<>())
                        .add(ref.container()));

        return PageResult.of(
                assembler.applicationViews(
                        applications,
                        application -> containersByServer.getOrDefault(
                                application.serverId(), List.of()),
                        guard.serverNames(serverIds)),
                pageNumber, pageSize, total);
    }

    /**
     * 读一轮发现的详情（含逐条命令与差异）。
     *
     * @param runId 轮次标识
     * @return 轮次视图
     * @throws NexoraException 轮次不存在（404）
     */
    public DiscoveryRunView runDetail(long runId) {
        long tenantId = guard.tenantId();
        DiscoveryRun run = runRepository.findById(tenantId, runId)
                .orElseThrow(() -> new NexoraException(
                        ResourceErrorCode.RESOURCE_DISCOVERY_NOT_FOUND, "发现轮次不存在：" + runId));

        List<RunCommandView> commands = runRepository.listCommandOutcomes(tenantId, runId).stream()
                .map(ResourceQueryService::toCommandView)
                .toList();
        List<ChangeView> changes = runRepository.listChanges(tenantId, runId).stream()
                .map(ResourceQueryService::toChangeView)
                .toList();

        Map<String, Integer> counts = new HashMap<>();
        run.counts().forEach((type, count) -> counts.put(type.code(), count));

        return new DiscoveryRunView(
                run.id(), run.serverId(), run.status().code(),
                run.startedAt(), run.finishedAt(),
                run.triggerSource().code(), run.triggeredBy(), counts, commands, changes);
    }

    /**
     * 列出一台服务器的历史轮次。
     *
     * @param serverId   服务器标识
     * @param pageNumber 页码（从 1 开始）
     * @param pageSize   每页条数
     * @return 轮次列表
     */
    public List<DiscoveryRun> runsOf(long serverId, int pageNumber, int pageSize) {
        long tenantId = guard.tenantId();
        guard.requireServer(serverId);
        return runRepository.listByServer(tenantId, serverId, pageNumber, pageSize);
    }

    /**
     * 统计一台服务器的历史轮次数。
     *
     * @param serverId 服务器标识
     * @return 总数
     */
    public long runCount(long serverId) {
        return runRepository.countByServer(guard.tenantId(), serverId);
    }

    /**
     * 确认「应用 → 项目」的关联（<strong>用户的决定</strong>）。
     *
     * <h2>⚠️ 返回的视图必须<u>信息完整</u></h2>
     * <p>它是「就地更新那一行」用的 —— 若 {@code projectName} 或 {@code containerCount} 缺失，
     * 界面就会把这一行<strong>擦成空白</strong>（而不是等下次刷新）。
     *
     * @param applicationId 应用标识
     * @param projectId     目标项目
     * @param version       乐观锁版本
     * @return 更新后的应用视图
     * @throws NexoraException 项目不存在（400）/ 版本冲突（409）
     */
    @Transactional
    public ApplicationView confirmLink(long applicationId, long projectId, Long version) {
        long tenantId = guard.tenantId();
        String operator = guard.operator();
        ResourceApplication application = guard.requireApplication(applicationId);

        writeSupport.requireVersion(version, application.version());

        // ⚠️ 目标项目**必须存在且可见** —— 否则会存下一个用户打不开的关联。
        //    ⚠️ 不能走 assembler.candidates()：那是读路径（项目模块查询失败时
        //       降级为空列表），会让「项目模块挂了」被翻成 400「目标项目不存在」，
        //       用户会去核对一个本来正确的 id。这里用写路径的严格校验，失败即 503。
        ProjectBrief target = assembler
                .requireVisibleProject(guard.tenantId(), guard.currentUserId(), projectId)
                .orElseThrow(() -> new NexoraException(
                        ResourceErrorCode.RESOURCE_PROJECT_NOT_FOUND,
                        "关联的目标项目不存在或不可见：" + projectId));

        // ⚠️ 变更**之前**的原项目 —— 事件载荷要「原 → 新」（06-event-contract §3.2）
        Long oldProjectId = application.projectId();

        application.confirmLink(projectId, operator);
        ResourceApplication saved = applicationRepository.updateWithVersion(application)
                .orElseThrow(() -> new NexoraException(
                        ResourceErrorCode.RESOURCE_VERSION_CONFLICT,
                        "应用已被他人修改，请刷新后重试"));

        // ⚠️ 事件在持久化**之后**（订阅方默认 AFTER_COMMIT）
        writeSupport.publish(List.of(new ResourceApplicationLinkedEvent(
                tenantId, saved.serverId(), saved.id(), saved.key().value(),
                "CONFIRMED", oldProjectId, projectId, operator, Instant.now())));

        // ⚠️ 已确认 → 不再给建议；但**项目名与容器数必须给全**
        return assembler.applicationView(
                saved,
                ResourceViewAssembler.countContainers(
                        saved, containersOf(tenantId, saved.serverId())),
                null,
                guard.requireServer(saved.serverId()).name(),
                target.name());
    }

    /**
     * 取消关联（回到「未关联」）。
     *
     * @param applicationId 应用标识
     * @param version       乐观锁版本
     * @return 更新后的应用视图（**含重新出现的建议**）
     * @throws NexoraException 版本冲突（409）
     */
    @Transactional
    public ApplicationView unlink(long applicationId, Long version) {
        long tenantId = guard.tenantId();
        String operator = guard.operator();
        ResourceApplication application = guard.requireApplication(applicationId);
        writeSupport.requireVersion(version, application.version());

        // ⚠️ 变更**之前**的原项目 —— 取消关联是「原项目 → null」
        Long oldProjectId = application.projectId();

        application.unlink(operator);
        ResourceApplication saved = applicationRepository.updateWithVersion(application)
                .orElseThrow(() -> new NexoraException(
                        ResourceErrorCode.RESOURCE_VERSION_CONFLICT,
                        "应用已被他人修改，请刷新后重试"));

        writeSupport.publish(List.of(new ResourceApplicationLinkedEvent(
                tenantId, saved.serverId(), saved.id(), saved.key().value(),
                "UNCONFIRMED", oldProjectId, null, operator, Instant.now())));

        // ⚠️ 取消关联后**建议会重新出现**（它是读时算的）——
        //    因此这里要带上建议，否则界面要等下一次刷新才显示
        List<ProjectBrief> candidates = assembler.candidates();
        Map<Long, String> projectNames = new HashMap<>();
        candidates.forEach(project -> projectNames.put(project.id(), project.name()));

        return assembler.applicationView(
                saved,
                ResourceViewAssembler.countContainers(
                        saved, containersOf(tenantId, saved.serverId())),
                assembler.suggestionOf(saved, candidates, projectNames),
                guard.requireServer(saved.serverId()).name(),
                // ⚠️ 取消关联后 projectId 为 null → 项目名为 null（**这是正确的**）
                null);
    }

    /**
     * 取某台服务器上的容器（**写操作返回视图时算容器数用**）。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @return 容器列表
     */
    private List<DiscoveredContainer> containersOf(long tenantId, long serverId) {
        return inventoryRepository.loadByServer(tenantId, serverId).containers();
    }

    /**
     * 命令结果 → 视图。
     *
     * @param outcome 命令结果
     * @return 视图
     */
    private static RunCommandView toCommandView(RunCommandOutcome outcome) {
        return new RunCommandView(
                outcome.key().code(), outcome.status().code(), outcome.exitCode(),
                outcome.failureKind() == null ? null : outcome.failureKind().code(),
                outcome.itemCount(), outcome.stderrExcerpt());
    }

    /**
     * 差异 → 视图。
     *
     * @param change 差异
     * @return 视图
     */
    private static ChangeView toChangeView(DiscoveryDiffPolicy.Change change) {
        Map<String, Object> fields = new HashMap<>();
        if (change.changedFields() != null) {
            change.changedFields().forEach((name, value) ->
                    fields.put(name, Map.of("from", String.valueOf(value.from()),
                            "to", String.valueOf(value.to()))));
        }
        return new ChangeView(
                change.resourceType().code(), change.changeType().code(),
                change.naturalKey(), change.displayName(),
                change.changedFields() == null ? null : fields);
    }
}
