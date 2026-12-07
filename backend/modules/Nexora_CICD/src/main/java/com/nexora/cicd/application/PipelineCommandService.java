package com.nexora.cicd.application;

import com.nexora.cicd.application.command.CreatePipelineCommand;
import com.nexora.cicd.application.command.TriggersSpec;
import com.nexora.cicd.application.command.UpdatePipelineCommand;
import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.cicd.domain.model.CiPipeline;
import com.nexora.cicd.domain.model.CronExpression;
import com.nexora.cicd.domain.model.PipelineRevision;
import com.nexora.cicd.domain.model.PipelineTriggers;
import com.nexora.cicd.domain.repository.CiPipelineRepository;
import com.nexora.cicd.domain.repository.PipelineRevisionRepository;
import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.server.api.ServerQueryFacade;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 流水线写操作（{@code 04} §2.2 端点 7 / 9 / 10：新建 / 修改 / 软删）。
 *
 * <h2>⚠️ PATCH 的两条路径（{@code 07} §4 的界面契约）</h2>
 * <ul>
 *   <li><strong>定义保存</strong>（{@code yamlText} 非空）：解析（聚合内）+ revisionNo+1 +
 *       **追加一条修订**——触发配置与执行目标**必须同时给**（保存按钮提交整个表单）；</li>
 *   <li><strong>启停</strong>（只给 {@code enabled}）：{@code enable}/{@code disable}
 *       ——**不涨修订**（启停不是定义的变更）。</li>
 *   <li>两者都没给 → 400（fail-closed——静默 no-op 会让「我明明改了啊」无从排查）。</li>
 * </ul>
 *
 * <h2>⚠️ cron 的两层校验在这里汇合</h2>
 * <p>形状（{@code CronExpression} 值对象——5 段 + 字符集）+ 全量语法
 * （{@code CronGrammar}——Spring 求值器，**唯一实现**）——顺序：先规范化再校验语法
 * （「0&nbsp;&nbsp;2 * * *」这类多空格写法规范化后才交给求值器）。
 */
@Component("ciPipelineCommandService")
public class PipelineCommandService {

    private static final Logger log = LoggerFactory.getLogger(PipelineCommandService.class);

    private final CiPipelineRepository pipelineRepository;

    private final PipelineRevisionRepository revisionRepository;

    private final RepositoryQueryService repositoryQueryService;

    private final PipelineQueryService queryService;

    private final CiWriteSupport writeSupport;

    private final ObjectProvider<ServerQueryFacade> serverQueryFacadeProvider;

    /**
     * 构造。
     *
     * @param pipelineRepository        流水线仓储
     * @param revisionRepository        修订仓储（append-only）
     * @param repositoryQueryService    仓库查询（404 语义）
     * @param queryService              流水线查询（404 语义 + 视图装配）
     * @param writeSupport              写支持（乐观锁翻译 + 审计）
     * @param serverQueryFacadeProvider M10 门面（runner 归属校验；缺失时跳过 + WARN——
     *                                  **执行期才是硬闸门**，{@code 02} §3.1）
     */
    public PipelineCommandService(
            CiPipelineRepository pipelineRepository,
            PipelineRevisionRepository revisionRepository,
            RepositoryQueryService repositoryQueryService,
            PipelineQueryService queryService,
            CiWriteSupport writeSupport,
            ObjectProvider<ServerQueryFacade> serverQueryFacadeProvider) {
        this.pipelineRepository = pipelineRepository;
        this.revisionRepository = revisionRepository;
        this.repositoryQueryService = repositoryQueryService;
        this.queryService = queryService;
        this.writeSupport = writeSupport;
        this.serverQueryFacadeProvider = serverQueryFacadeProvider;
    }

    /**
     * 新建流水线（解析失败直接 400——不产生半成品）。
     *
     * @param tenantId 租户
     * @param command  命令
     * @param operator 操作者
     * @param now      时间
     * @return 详情视图
     */
    @Transactional
    public PipelineDetailView create(
            long tenantId, CreatePipelineCommand command, String operator, Instant now) {
        TenantContext.requireBusinessId(tenantId);
        CommandSupport.requireConfirmed(command.confirmed(), "新建流水线");
        if (command.repositoryId() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "归属仓库不能为空");
        }
        repositoryQueryService.requireExisting(tenantId, command.repositoryId());
        // 重名预检查（可读的 409；竞态兜底在仓储）
        pipelineRepository
                .findByName(
                        tenantId,
                        command.repositoryId(),
                        new com.nexora.cicd.domain.model.PipelineName(command.name()))
                .ifPresent(
                        existing -> {
                            throw new NexoraException(
                                    CiErrorCode.CI_PIPELINE_NAME_DUPLICATE, "该仓库下已存在同名流水线");
                        });
        PipelineTriggers triggers = buildTriggers(command.triggers());
        long runnerServerId = requireRunner(tenantId, command.runnerServerId());

        CiPipeline pipeline = new CiPipeline(
                tenantId,
                command.repositoryId(),
                new com.nexora.cicd.domain.model.PipelineName(command.name()),
                command.yamlText(),
                triggers,
                runnerServerId,
                command.projectId(),
                operator,
                now);
        CiPipeline created = pipelineRepository.insert(pipeline);
        // 创建即第 1 版（修订锚点从第一天就在）
        revisionRepository.insert(PipelineRevision.create(
                tenantId, created.id(), created.revisionNo(), created.yamlText(), operator, now));
        writeSupport.audit(
                created.id(),
                CiWriteSupport.ACTION_PIPELINE_CREATE,
                true,
                "新建流水线：" + created.name().value() + "（仓库 #" + created.repositoryId() + "）");
        return queryService.detailOf(tenantId, created);
    }

    /**
     * 修改流水线（定义保存 / 启停——见类注释的两条路径）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @param command  命令
     * @param operator 操作者
     * @param now      时间
     * @return 详情视图
     */
    @Transactional
    public PipelineDetailView update(
            long tenantId, long id, UpdatePipelineCommand command, String operator, Instant now) {
        CommandSupport.requireConfirmed(command.confirmed(), "修改流水线");
        requireVersion(command.version());
        CiPipeline pipeline = queryService.requireExisting(tenantId, id);
        // ⚠️ 乐观锁：请求里的期望版本必须与当前版本一致（否则 409）——只判非空 = 锁形同虚设
        CiWriteSupport.requireVersionMatches(command.version(), pipeline.version());

        boolean hasDefinition = command.yamlText() != null;
        boolean hasEnabled = command.enabled() != null;
        boolean hasProject = command.projectId() != null || Boolean.TRUE.equals(command.clearProject());
        if (!hasDefinition && !hasEnabled && !hasProject) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "没有可修改的内容（给出 yamlText 保存定义，或 enabled 启停）");
        }

        if (hasDefinition) {
            if (command.triggers() == null) {
                throw new NexoraException(ErrorCode.BAD_REQUEST, "保存定义时必须给出触发配置");
            }
            PipelineTriggers triggers = buildTriggers(command.triggers());
            long runnerServerId = requireRunner(tenantId, command.runnerServerId());
            // 解析在聚合内——失败抛出且对象不变（02 §3.3 不变式 1）
            pipeline.update(command.yamlText(), triggers, runnerServerId, operator, now);
        }
        if (hasProject) {
            pipeline.updateProject(
                    Boolean.TRUE.equals(command.clearProject()) ? null : command.projectId(),
                    operator, now);
        }
        if (hasEnabled) {
            if (command.enabled()) {
                pipeline.enable(operator, now);
            } else {
                pipeline.disable(operator, now);
            }
        }

        CiPipeline updated = writeSupport.updatePipeline(pipeline);
        if (hasDefinition) {
            revisionRepository.insert(PipelineRevision.create(
                    tenantId, updated.id(), updated.revisionNo(), updated.yamlText(), operator, now));
        }
        writeSupport.audit(
                id,
                CiWriteSupport.ACTION_PIPELINE_UPDATE,
                true,
                "修改流水线：" + updated.name().value()
                        + (hasDefinition ? "（保存定义，修订 #" + updated.revisionNo() + "）" : "（启停=" + updated.enabled() + "）"));
        return queryService.detailOf(tenantId, updated);
    }

    /**
     * 软删流水线（运行历史与修订保留）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @param version  期望版本
     * @param confirmed 二次确认
     * @param operator 操作者
     * @param now      时间
     */
    @Transactional
    public void softDelete(
            long tenantId, long id, Long version, Boolean confirmed, String operator, Instant now) {
        CommandSupport.requireConfirmed(confirmed, "删除流水线");
        requireVersion(version);
        CiPipeline pipeline = queryService.requireExisting(tenantId, id);
        if (!pipelineRepository.softDelete(tenantId, id, version, now, operator)) {
            throw CiWriteSupport.concurrent();
        }
        writeSupport.audit(
                id, CiWriteSupport.ACTION_PIPELINE_DELETE, true, "删除流水线：" + pipeline.name().value());
    }

    // ────────────────────────── 内部 ──────────────────────────

    /** 请求形状 → 领域对象（**两层 cron 校验在这里汇合**：先形状规范化，再全量语法）。 */
    private static PipelineTriggers buildTriggers(TriggersSpec spec) {
        if (spec == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "触发配置不能为空");
        }
        PipelineTriggers.WebhookTriggers webhook =
                spec.webhook() == null
                        ? null
                        : new PipelineTriggers.WebhookTriggers(
                                spec.webhook().events(), spec.webhook().branches());
        PipelineTriggers.ScheduleTriggers schedule =
                spec.schedule() == null ? null : new PipelineTriggers.ScheduleTriggers(buildCron(spec.schedule().cron()));
        return new PipelineTriggers(spec.manual(), webhook, schedule);
    }

    private static CronExpression buildCron(String rawCron) {
        if (rawCron == null || rawCron.isBlank()) {
            throw new NexoraException(CiErrorCode.CI_DEFINITION_INVALID, "定时表达式不能为空");
        }
        // 先形状（规范化段间空白），再全量语法（求值器只收 6 段——sixFieldForm 是唯一转换处）
        CronExpression cron = new CronExpression(rawCron);
        CronGrammar.requireValid(cron.value());
        return cron;
    }

    /** runner 校验：门面可用则必须存在；不可用则跳过 + WARN（执行期每次再校验）。 */
    private long requireRunner(long tenantId, Long runnerServerId) {
        if (runnerServerId == null || runnerServerId <= 0) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "执行器不能为空");
        }
        ServerQueryFacade facade = serverQueryFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("M10 服务器模块不可用，跳过 runner 归属校验（租户 {}，serverId {}）", tenantId, runnerServerId);
            return runnerServerId;
        }
        if (facade.findById(tenantId, runnerServerId).isEmpty()) {
            throw new NexoraException(
                    CiErrorCode.CI_RUNNER_SERVER_NOT_FOUND, "执行器服务器不存在：" + runnerServerId);
        }
        return runnerServerId;
    }

    private static void requireVersion(Long version) {
        if (version == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "缺少版本号（乐观锁）");
        }
    }
}
