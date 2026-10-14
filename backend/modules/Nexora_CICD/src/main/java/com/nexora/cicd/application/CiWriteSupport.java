package com.nexora.cicd.application;

import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.cicd.domain.model.CiPipeline;
import com.nexora.cicd.domain.model.CiSecret;
import com.nexora.cicd.domain.model.CiVariable;
import com.nexora.cicd.domain.model.GitRepository;
import com.nexora.cicd.domain.repository.CiPipelineRepository;
import com.nexora.cicd.domain.repository.CiSecretRepository;
import com.nexora.cicd.domain.repository.CiVariableRepository;
import com.nexora.cicd.domain.repository.GitRepositoryRepository;
import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import org.springframework.stereotype.Component;

/**
 * M14 写操作的公共动作载体 —— 照 M10 的 {@code ServerWriteSupport} / M17 的
 * {@code DatabaseWriteSupport}。
 *
 * <h2>⚠️ 乐观锁冲突只有一处翻译</h2>
 * <p>仓储的 {@code updateWithVersion} 空返回 → {@link #concurrent()}（409
 * {@code CI_VERSION_CONFLICT}）——避免「有的服务翻成 409、有的当成 404」。
 *
 * <h2>⚠️ 审计动作名集中在这里（{@code 06} §三 的清单）</h2>
 * <p>{@code 09} 会配「审计动作恰好 N 个」的守卫——**N 由这里的常量决定**（单一来源）。
 *
 * <h2>⚠️ 本模块发 0 个领域事件（{@code 06}）</h2>
 * <p>因此这里只有「持久化 + 审计」，没有 {@code publish}——订阅方逐条核过，一个都不成立。
 */
@Component("ciWriteSupport")
public class CiWriteSupport {

    /** 审计资源类型（审计检索与合规核对的主维度）。 */
    public static final String RESOURCE_TYPE = "ci";

    // ── 审计动作名（唯一来源——守卫数这里）──────────────────────

    /** 建仓。 */
    public static final String ACTION_REPOSITORY_CREATE = "ci.repository.create";

    /** 改仓（改名 / 分支 / 启停）。 */
    public static final String ACTION_REPOSITORY_UPDATE = "ci.repository.update";

    /** 删仓（软删）。 */
    public static final String ACTION_REPOSITORY_DELETE = "ci.repository.delete";

    /** 轮换 webhook token。 */
    public static final String ACTION_REPOSITORY_ROTATE_TOKEN = "ci.repository.rotate-webhook";

    /** 建 pipeline。 */
    public static final String ACTION_PIPELINE_CREATE = "ci.pipeline.create";

    /** 改 pipeline（保存定义 / 启停）。 */
    public static final String ACTION_PIPELINE_UPDATE = "ci.pipeline.update";

    /** 删 pipeline（软删）。 */
    public static final String ACTION_PIPELINE_DELETE = "ci.pipeline.delete";

    /** 变量写入（新建 / 更新）。 */
    public static final String ACTION_VARIABLE_SAVE = "ci.variable.save";

    /** 变量删除。 */
    public static final String ACTION_VARIABLE_DELETE = "ci.variable.delete";

    /** 秘密写入（新建 / 轮换）。 */
    public static final String ACTION_SECRET_SAVE = "ci.secret.save";

    /** 秘密删除。 */
    public static final String ACTION_SECRET_DELETE = "ci.secret.delete";

    /** 手动触发运行。 */
    public static final String ACTION_RUN_TRIGGERED = "ci.run.triggered";

    /** 请求取消运行。 */
    public static final String ACTION_RUN_CANCELLED = "ci.run.cancelled";

    /** 重试运行。 */
    public static final String ACTION_RUN_RETRIED = "ci.run.retried";

    /** 步骤命中危险命令被拒（**安全事件——永远写审计**，{@code 01} D111）。 */
    public static final String ACTION_STEP_DANGEROUS_COMMAND = "ci.step.dangerous-command";

    private final GitRepositoryRepository repositoryRepository;

    private final CiPipelineRepository pipelineRepository;

    private final CiVariableRepository variableRepository;

    private final CiSecretRepository secretRepository;

    private final AuditEventPublisher auditPublisher;

    /**
     * 构造。
     *
     * @param repositoryRepository 仓库仓储
     * @param pipelineRepository   流水线仓储
     * @param variableRepository   变量仓储
     * @param secretRepository     秘密仓储
     * @param auditPublisher       审计发布器
     */
    public CiWriteSupport(
            GitRepositoryRepository repositoryRepository,
            CiPipelineRepository pipelineRepository,
            CiVariableRepository variableRepository,
            CiSecretRepository secretRepository,
            AuditEventPublisher auditPublisher) {
        this.repositoryRepository = repositoryRepository;
        this.pipelineRepository = pipelineRepository;
        this.variableRepository = variableRepository;
        this.secretRepository = secretRepository;
        this.auditPublisher = auditPublisher;
    }

    /**
     * 乐观锁更新仓库。
     *
     * @param repository 聚合（{@code version} = 期望旧版本）
     * @return 落库后的聚合
     */
    public GitRepository updateRepository(GitRepository repository) {
        return repositoryRepository
                .updateWithVersion(repository)
                .orElseThrow(CiWriteSupport::concurrent);
    }

    /**
     * 乐观锁更新流水线。
     *
     * @param pipeline 聚合（{@code version} = 期望旧版本）
     * @return 落库后的聚合
     */
    public CiPipeline updatePipeline(CiPipeline pipeline) {
        return pipelineRepository
                .updateWithVersion(pipeline)
                .orElseThrow(CiWriteSupport::concurrent);
    }

    /**
     * 乐观锁更新变量。
     *
     * @param variable 变量（{@code version} = 期望旧版本）
     * @return 落库后的变量
     */
    public CiVariable updateVariable(CiVariable variable) {
        return variableRepository
                .updateWithVersion(variable)
                .orElseThrow(CiWriteSupport::concurrent);
    }

    /**
     * 乐观锁更新秘密（轮换）。
     *
     * @param secret 秘密（{@code version} = 期望旧版本）
     * @return 落库后的秘密
     */
    public CiSecret updateSecret(CiSecret secret) {
        return secretRepository.updateWithVersion(secret).orElseThrow(CiWriteSupport::concurrent);
    }

    /**
     * 写一条审计。
     *
     * @param resourceId 资源标识
     * @param action     审计动作名（本类的常量）
     * @param highRisk   是否高危
     * @param detail     明细（⚠️ **不得含 YAML 原文 / 命令原文 / 变量与秘密的值**——
     *                   只写名称、修订号、步名、退出码等）
     */
    public void audit(long resourceId, String action, boolean highRisk, String detail) {
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, action, String.valueOf(resourceId), highRisk, detail);
    }

    /**
     * 乐观锁冲突异常（409）。
     *
     * @return 异常
     */
    public static NexoraException concurrent() {
        return new NexoraException(CiErrorCode.CI_VERSION_CONFLICT, "数据已被他人修改（刷新后重试）");
    }

    /**
     * 校验「请求里的期望版本」与「当前聚合版本」一致 —— 不一致 → 409 {@code CI_VERSION_CONFLICT}。
     *
     * <p>⚠️⚠️ <strong>只判「非空」是不够的</strong>：那样客户端传任何版本值都会成功，
     * 乐观锁形同虚设（2026-10-14 API 集成测试实测：过期 {@code version} 的 PATCH 返回 200）。
     * 本方法是「乐观锁真的生效」的<strong>唯一落点</strong>（照 M17
     * {@code ConnectionCommandService} 的既有形状：比对客户端值与当前值）。
     *
     * @param clientVersion  请求里的期望版本（可空——空值由调用方的「必填」校验先给 400）
     * @param currentVersion 当前聚合的版本
     */
    public static void requireVersionMatches(Long clientVersion, long currentVersion) {
        if (clientVersion == null || clientVersion != currentVersion) {
            throw concurrent();
        }
    }
}
