package com.nexora.resource.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import org.springframework.dao.DuplicateKeyException;
import com.nexora.resource.adapter.output.discovery.ContainerSectionParser;
import com.nexora.resource.adapter.output.discovery.ComposeProjectParser;
import com.nexora.resource.adapter.output.discovery.DiscoveryCommandCatalog;
import com.nexora.resource.adapter.output.discovery.DiscoveryOutputParser;
import com.nexora.resource.adapter.output.discovery.ImageSectionParser;
import com.nexora.resource.adapter.output.discovery.NetworkSectionParser;
import com.nexora.resource.adapter.output.discovery.NginxConfigParser;
import com.nexora.resource.adapter.output.discovery.VolumeSectionParser;
import com.nexora.resource.domain.ResourceErrorCode;
import com.nexora.resource.domain.model.ApplicationKey;
import com.nexora.resource.domain.model.DiscoveredComposeProject;
import com.nexora.resource.domain.model.DiscoveredContainer;
import com.nexora.resource.domain.model.DiscoveredImage;
import com.nexora.resource.domain.model.DiscoveredNetwork;
import com.nexora.resource.domain.model.DiscoveredNginxSite;
import com.nexora.resource.domain.model.DiscoveredVolume;
import com.nexora.resource.domain.model.DiscoveryCommandKey;
import com.nexora.resource.domain.model.DiscoveryRun;
import com.nexora.resource.domain.model.DiscoveryRunStatus;
import com.nexora.resource.domain.model.DiscoveryTriggerSource;
import com.nexora.resource.domain.model.ResourceApplication;
import com.nexora.resource.domain.model.ResourceInventory;
import com.nexora.resource.domain.model.ResourceType;
import com.nexora.resource.domain.model.RunCommandOutcome;
import com.nexora.resource.domain.repository.DiscoveryRunRepository;
import com.nexora.resource.domain.repository.ResourceApplicationRepository;
import com.nexora.resource.domain.repository.ResourceInventoryRepository;
import com.nexora.resource.domain.service.DiscoveryDiffPolicy;
import com.nexora.resource.domain.service.DiscoveryDiffPolicy.Change;
import com.nexora.resource.domain.service.DiscoveryDiffPolicy.DiffableResource;
import com.nexora.resource.domain.service.ResourceInventoryDiffer;
import com.nexora.resource.domain.event.ResourceDiscoveryCompletedEvent;
import com.nexora.resource.infrastructure.ServerExecutionAdapter;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 资源发现的编排（{@code 01-module-design} §2.6 与 {@code 04-api-contract} §1）。
 *
 * <h2>⚠️⚠️ 事务边界：SSH 调用<u>不在</u>事务里</h2>
 * <pre>
 * trigger()                      ← 同步：查并发 → 建轮次（RUNNING）→ 提交异步任务 → 返回 runId
 *   └─ executeRun()              ← 异步：**执行复合脚本（可能 120s）** ← 无事务
 *        └─ persist()            ← **一个事务**：写资源 + 关联 + 差异 + 结束轮次
 *   └─ 事务之后：发事件 + 写审计
 * </pre>
 *
 * <p>⚠️ <strong>为什么 SSH 不能进事务</strong>：一次发现最多 120 秒，
 * 而事务会<strong>占住一个数据库连接 120 秒</strong> ——
 * 并发几次就能把连接池耗尽，而症状是「整个平台变慢」，
 * 排查时不会有人想到「是资源发现干的」。
 *
 * <h2>⚠️⚠️ 为什么用 {@link TransactionTemplate} 而不是 {@code @Transactional}</h2>
 * <p>{@code executeRun} 是<strong>本类自己调用的</strong>（从异步任务里），
 * 而 Spring 的 {@code @Transactional} 靠<strong>代理</strong>生效 ——
 * <strong>自调用会绕过代理</strong>，事务**静默不生效**。
 *
 * <p>⚠️ 这是最危险的一类缺陷：代码看起来「有事务」，而实际**没有** ——
 * 表现为「中途失败时留下半截数据」，而**不报错**。
 * <p>用 {@code TransactionTemplate} 显式包住，**事务边界在代码里看得见**。
 */
@Service
public class DiscoveryService {

    private static final Logger log = LoggerFactory.getLogger(DiscoveryService.class);

    /** 发现脚本的超时（{@code 04-api-contract} §1.3：120s，大于代理的 60s 因此必须异步）。 */
    private static final Duration DISCOVERY_TIMEOUT = Duration.ofSeconds(120);

    /** 发现脚本的输出上限（默认 256 KiB 不够 —— 9 条命令加起来远超它）。 */
    private static final int DISCOVERY_MAX_OUTPUT = 2 * 1024 * 1024;

    /** stderr 摘要的截断长度（与库层的 {@code varchar(500)} 同宽）。 */
    private static final int STDERR_EXCERPT_LENGTH = 500;

    private final ResourceAccessGuard guard;
    private final ResourceWriteSupport writeSupport;
    private final DiscoveryRunRepository runRepository;
    private final ResourceInventoryRepository inventoryRepository;
    private final ResourceApplicationRepository applicationRepository;
    private final ServerExecutionAdapter executionAdapter;
    private final TransactionTemplate transactionTemplate;

    /**
     * 发现任务的专用执行器。
     *
     * <h2>⚠️⚠️ 必须按<u>名字</u>注入，不能按类型</h2>
     * <p><strong>实测</strong>（2026-10-04，集成测试启动上下文时）：
     * <pre>
     * NoUniqueBeanDefinitionException: No qualifying bean of type
     * 'java.util.concurrent.Executor' available: expected single matching bean
     * but found 2: nexoraResourceDiscoveryExecutor, taskScheduler
     * </pre>
     *
     * <p>⚠️ 根因是 <strong>M10 的 {@code @EnableScheduling} 注册了一个 {@code taskScheduler}，
     * 而 {@code ThreadPoolTaskScheduler} 也实现了 {@code Executor}</strong> ——
     * 于是「按类型注入 {@code Executor}」有<strong>两个候选</strong>。
     *
     * <p><strong>判据：{@code Executor} 是一个「很多框架 bean 都会实现」的宽类型 ——
     * 按类型注入它在多模块应用里几乎必然歧义。按名字注入。</strong>
     *
     * <p>⚠️ 这条**只有把上下文真的启动一次才会暴露** ——
     * 单模块的单元测试完全测不到（它们不建 Spring 上下文）。
     */
    @org.springframework.beans.factory.annotation.Qualifier("nexoraResourceDiscoveryExecutor")
    private final Executor discoveryExecutor;

    /**
     * 构造。
     *
     * @param guard                 访问守卫
     * @param writeSupport          写支持
     * @param runRepository         轮次仓储
     * @param inventoryRepository   资源清单仓储
     * @param applicationRepository 应用仓储
     * @param executionAdapter      M10 的执行门面适配器
     * @param transactionTemplate   事务模板（**显式事务边界**，见类注释）
     * @param discoveryExecutor     发现任务的专用执行器
     *                              （⚠️ **必须按名字注入**，见字段上的 {@code @Qualifier} 说明）
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public DiscoveryService(
            ResourceAccessGuard guard,
            ResourceWriteSupport writeSupport,
            DiscoveryRunRepository runRepository,
            ResourceInventoryRepository inventoryRepository,
            ResourceApplicationRepository applicationRepository,
            ServerExecutionAdapter executionAdapter,
            TransactionTemplate transactionTemplate,
            @org.springframework.beans.factory.annotation.Qualifier("nexoraResourceDiscoveryExecutor")
                    Executor discoveryExecutor) {
        this.guard = guard;
        this.writeSupport = writeSupport;
        this.runRepository = runRepository;
        this.inventoryRepository = inventoryRepository;
        this.applicationRepository = applicationRepository;
        this.executionAdapter = executionAdapter;
        this.transactionTemplate = transactionTemplate;
        this.discoveryExecutor = discoveryExecutor;
    }

    /**
     * 触发一次发现（<strong>同步返回，异步执行</strong>）。
     *
     * @param serverId 服务器标识
     * @param source   触发来源
     * @return 已创建的轮次（状态 {@code RUNNING}）
     * @throws NexoraException 已有发现在进行中（409，**data 带 runId**）
     */
    public DiscoveryRun trigger(long serverId, DiscoveryTriggerSource source) {
        long tenantId = guard.tenantId();
        String operator = guard.operator();
        guard.requireServer(serverId);

        // ⚠️ **应用层防线**：与数据库层的部分唯一索引（uk_discovery_run_running）两层都要。
        //    只有应用层 = 两个并发请求都能通过检查 → 偶发重复发现；
        //    只有数据库层 = 用户看到 500 而不是 409。
        Optional<DiscoveryRun> running = runRepository.findRunning(tenantId, serverId);
        if (running.isPresent()) {
            throw new NexoraException(
                    ResourceErrorCode.RESOURCE_DISCOVERY_IN_PROGRESS,
                    "这台服务器上已有一次发现在进行中",
                    // ⚠️ data 里带 runId —— 前端可以**直接开始轮询那一次**，
                    //    而不是弹一个「请稍后再试」让用户干等
                    new InProgressSnapshot(running.get().id(), running.get().startedAt()));
        }

        // ⚠️⚠️ 「先查后插」在并发下必然漏：两个请求都查到「没有进行中的轮次」，
        //    第二个 INSERT 撞 `uk_discovery_run_running`（库层部分唯一索引）。
        //    库层防线是对的，但异常是 DuplicateKeyException —— 不翻译就落到 500
        //    （2026-10-21 并发冒烟实测：202 + 500）。
        //    翻译成**应用层同一句**业务错误，用户才知道「别人已经在跑了」。
        DiscoveryRun run;
        try {
            run = runRepository.insert(new DiscoveryRun(tenantId, serverId, source, operator));
        } catch (DuplicateKeyException conflict) {
            throw new NexoraException(
                    ResourceErrorCode.RESOURCE_DISCOVERY_IN_PROGRESS,
                    "这台服务器上已有一次发现在进行中");
        }

        // ⚠️ 提交异步任务：SSH 最多 120s，**不能占住 HTTP 线程**
        // ⚠️⚠️ 执行线程**没有** HTTP 的租户上下文（拦截器只作用于请求线程）——
        //    不绑定的话，这一轮的审计会落到「未解析租户」（tenant_id=0），
        //    而 M05 的审计列表按租户隔离 → **租户在自己的审计页看不到这次发现**，
        //    同时污染平台租户（tenant 0）的审计。
        //    2026-10-21 全链路冒烟实测：`resource.discover` 全部落在 tenant_id=0。
        //    ⚠️ 与 M14 的 `RunOrchestrationService` 同一手法（绑定 + finally 清理）。
        discoveryExecutor.execute(() -> {
            TenantContext.set(String.valueOf(tenantId));
            try {
                executeRun(tenantId, serverId, run.id(), operator);
            } finally {
                TenantContext.clear();
            }
        });
        return run;
    }

    /**
     * 异步执行一轮发现（<strong>SSH 不在事务里</strong>）。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @param runId    轮次标识
     * @param operator 操作人
     */
    void executeRun(long tenantId, long serverId, long runId, String operator) {
        String script = DiscoveryCommandCatalog.buildCompositeScript();

        String stdout;
        String stderr;
        try {
            Optional<com.nexora.server.api.CommandOutcome> outcome = executionAdapter.execute(
                    tenantId, serverId, script, DISCOVERY_TIMEOUT, DISCOVERY_MAX_OUTPUT, operator);
            if (outcome.isEmpty()) {
                // ⚠️ 服务器在异步执行期间被删了 —— 把轮次标成 FAILED（**不留 RUNNING 僵尸**）
                finishWithoutSections(tenantId, serverId, runId, operator, null, "服务器已不存在");
                return;
            }
            stdout = outcome.get().stdout();
            stderr = outcome.get().stderr();
        } catch (NexoraException ex) {
            // ⚠️ 连接失败 / 超时 / 被策略拒绝 —— **9 条全部 SKIPPED**（它们没被执行过）
            finishWithoutSections(tenantId, serverId, runId, operator, ex, null);
            return;
        }

        Map<DiscoveryCommandKey, DiscoveryOutputParser.ParsedSection> sections =
                DiscoveryOutputParser.parse(stdout);

        // ── 逐节解析（**全部委托给 DiscoveryOutcomeMapper**）────────
        ResourceInventory inventory = DiscoveryOutcomeMapper.toInventory(sections);
        List<RunCommandOutcome> outcomes =
                DiscoveryOutcomeMapper.classifyAll(sections, stderr);

        // ── 落库（**一个事务**）─────────────────────────────────────
        int succeeded = (int) outcomes.stream()
                .filter(outcome -> outcome.status().isSuccess()).count();
        int failed = outcomes.size() - succeeded;

        List<Change> changes = persist(
                tenantId, serverId, runId, inventory, outcomes, succeeded, failed, operator);

        // ── 事务之后：发事件 + 写审计 ───────────────────────────────
        DiscoveryRunStatus status = DiscoveryOutcomeMapper.runStatusOf(succeeded, failed);
        writeSupport.publish(List.of(new ResourceDiscoveryCompletedEvent(
                tenantId, serverId, runId, status.code(),
                DiscoveryOutcomeMapper.countOf(inventory),
                failed, operator, Instant.now())));
        writeSupport.audit(serverId, ResourceWriteSupport.ACTION_DISCOVER, false,
                "轮次 " + runId + "：" + status.code()
                        + "，资源 " + inventory.total() + " 项，变化 " + changes.size() + " 项");
    }

    /**
     * 落库（<strong>显式事务</strong>）。
     *
     * <p>⚠️ 四件事<strong>必须在同一个事务里</strong>：
     * 写资源 → 重建容器归属 → 写差异 → 结束轮次。
     * <p>⚠️ 尤其「写资源」与「结束轮次」：若先结束轮次再写资源，
     * 中间失败会留下「轮次说成功了、但资源表没更新」——
     * 而订阅方收到事件后会<strong>读到旧资源</strong>。
     *
     * @param tenantId  租户标识
     * @param serverId  服务器标识
     * @param runId     轮次标识
     * @param inventory 新清单
     * @param outcomes  逐条命令结果
     * @param succeeded 成功数
     * @param failed    失败数
     * @return 差异列表（**事务外返回给事件载荷用**）
     */
    private List<Change> persist(
            long tenantId, long serverId, long runId, ResourceInventory inventory,
            List<RunCommandOutcome> outcomes, int succeeded, int failed, String operator) {
        return transactionTemplate.execute(status -> {
            // ① 读旧清单（算差异用）
            ResourceInventory previous = inventoryRepository.loadByServer(tenantId, serverId);

            // ② 整体替换资源
            inventoryRepository.replaceForServer(tenantId, serverId, inventory, Instant.now());

            // ③ 重建「容器 → 应用」归属（应用行本身；容器的归属由读路径现算，不物化）
            syncApplications(tenantId, serverId, inventory, operator);

            // ④ 算差异并落库
            List<Change> changes = ResourceInventoryDiffer.diff(previous, inventory);
            runRepository.insertChanges(tenantId, runId, serverId, changes);

            // ⑤ 写逐条命令结果
            runRepository.replaceCommandOutcomes(tenantId, runId, outcomes);

            // ⑥ 结束轮次（**与 ② 同一事务**）
            Optional<DiscoveryRun> run = runRepository.findById(tenantId, runId);
            if (run.isPresent()) {
                DiscoveryRun entity = run.get();
                entity.finish(succeeded, failed, inventory.counts());
                // ⚠️ 这是**领域仓储接口**的自定义 `update(entity)`（不是 MyBatis-Flex 的
                //    `BaseMapper.update`）—— 它内部自己处理 null 语义，**不要**多传参数。
                //    ⚠️ 2026-10-23 的批量替换曾误伤这一行（同形不同源）。
                runRepository.update(entity);
            }
            return changes;
        });
    }

    /**
     * 同步「应用」与「容器」的关系。
     *
     * <p>⚠️ <strong>绝不碰 {@code projectId}</strong>（{@code 02-domain-model} §3.1）——
     * 「建议」不落库，因此发现**根本不知道要写什么**。
     * 这是<strong>结构性保障</strong>，不是纪律。
     *
     * @param tenantId  租户标识
     * @param serverId  服务器标识
     * @param inventory 新清单
     */
    private void syncApplications(
            long tenantId, long serverId, ResourceInventory inventory, String operator) {
        Map<ApplicationKey, ResourceApplication> existing = new LinkedHashMap<>();
        applicationRepository.listByServer(tenantId, serverId)
                .forEach(application -> existing.put(application.key(), application));

        for (ApplicationKey key : discoverApplicationKeys(inventory)) {
            ResourceApplication application = existing.get(key);
            if (application == null) {
                // ⚠️ 新建的应用**恒为「未关联」** —— 平台不替用户做关联的决定
                applicationRepository.insert(new ResourceApplication(
                        tenantId, serverId, key, key.namePart(), operator));
            } else if (!application.displayName().equals(key.namePart())) {
                application.rename(key.namePart());
                applicationRepository.updateWithVersion(application);
            }
        }
        // ⚠️ 消失的应用**不在这里删** —— 删应用会级联清空容器的 application_id，
        //    而「用户确认过的关联」可能还想留着（机器暂时不可达时不该丢关联）。
        //    当前策略：应用只增不删（**登记为已知取舍**）。
    }

    /**
     * 从清单里推出有哪些应用。
     *
     * <p>⚠️ 与 {@code ApplicationKey} 的两种形态**逐字对应**：
     * 有 Compose 项目的容器归到 {@code compose:<项目名>}，
     * 其余独立容器各成一个 {@code container:<容器名>}。
     *
     * @param inventory 清单
     * @return 应用身份集合（**保持稳定顺序**）
     */
    private static List<ApplicationKey> discoverApplicationKeys(ResourceInventory inventory) {
        Map<String, ApplicationKey> keys = new LinkedHashMap<>();
        for (DiscoveredContainer container : inventory.containers()) {
            ApplicationKey key = container.isComposeManaged()
                    ? ApplicationKey.ofCompose(container.composeProject().value())
                    : ApplicationKey.ofContainer(container.name().value());
            keys.putIfAbsent(key.value(), key);
        }
        return List.copyOf(keys.values());
    }

    /**
     * 整体失败时收尾（**9 条全部 SKIPPED**）。
     *
     * <p>⚠️ 它们<strong>没有被执行过</strong> —— 记成 {@code FAILED} 是一个未经验证的断言。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @param runId    轮次标识
     * @param operator 操作人
     * @param cause    失败原因（可为 {@code null}）
     * @param note     备注（可为 {@code null}）
     */
    private void finishWithoutSections(
            long tenantId, long serverId, long runId, String operator,
            NexoraException cause, String note) {
        List<RunCommandOutcome> outcomes = DiscoveryOutcomeMapper.allSkipped();
        transactionTemplate.executeWithoutResult(status -> {
            runRepository.replaceCommandOutcomes(tenantId, runId, outcomes);
            runRepository.findById(tenantId, runId).ifPresent(run -> {
                run.finish(0, DiscoveryCommandKey.values().length, Map.of());
                runRepository.update(run);
            });
        });
        writeSupport.publish(List.of(new ResourceDiscoveryCompletedEvent(
                tenantId, serverId, runId, "FAILED", Map.of(), DiscoveryCommandKey.values().length,
                operator, Instant.now())));
        writeSupport.audit(serverId, ResourceWriteSupport.ACTION_DISCOVER, false,
                "轮次 " + runId + " 失败：" + (note != null ? note
                        : (cause == null ? "未知原因" : cause.getMessage())));
    }

    /**
     * 「已有发现在进行中」时带回的现场（{@code 04-api-contract} §3.1）。
     *
     * <p>⚠️ 带 {@code runId} 是刻意的：前端可以**直接开始轮询那一次**，
     * 而不是弹「请稍后再试」让用户干等。
     *
     * @param runId     进行中的轮次
     * @param startedAt 开始时间
     */
    public record InProgressSnapshot(Long runId, Instant startedAt) {
    }
}
