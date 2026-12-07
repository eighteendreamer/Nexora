package com.nexora.cicd.application;

import com.nexora.cicd.application.command.CreateRepositoryCommand;
import com.nexora.cicd.application.command.UpdateRepositoryCommand;
import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.cicd.domain.model.BranchName;
import com.nexora.cicd.domain.model.GitRepository;
import com.nexora.cicd.domain.model.RepositoryName;
import com.nexora.cicd.domain.model.RepoUrl;
import com.nexora.cicd.domain.model.WebhookToken;
import com.nexora.cicd.domain.repository.GitRepositoryRepository;
import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 仓库写操作（{@code 04} §2.1 端点 2 / 3 / 4 / 5：新建 / 修改 / 软删 / 轮换 token）。
 *
 * <h2>⚠️ webhook token 的「只回显一次」在这里实现</h2>
 * <p>{@link #create} 与 {@link #rotateWebhookToken} 把**明文**放进返回记录
 * （{@link Created#webhookToken()} / {@link Rotated#webhookToken()}）——
 * 它是明文离开本模块的**唯一**出口；库里只有哈希（{@code WebhookToken.hash()}）。
 *
 * <h2>⚠️ 二次确认（428）由服务层兜底</h2>
 * <p>四个端点都在 {@code 04} §一 的 11 处确认清单里——{@code requireConfirmed} 缺省即 428
 * （前端弹窗只是体验，这里才是边界）。
 */
@Component("ciRepositoryCommandService")
public class RepositoryCommandService {

    /** 默认分支（新建时未给）。 */
    private static final String DEFAULT_BRANCH = "main";

    private final GitRepositoryRepository repositoryRepository;

    private final RepositoryQueryService queryService;

    private final CiWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param repositoryRepository 仓库仓储
     * @param queryService         查询服务（404 语义的唯一实现）
     * @param writeSupport         写支持（乐观锁翻译 + 审计）
     */
    public RepositoryCommandService(
            GitRepositoryRepository repositoryRepository,
            RepositoryQueryService queryService,
            CiWriteSupport writeSupport) {
        this.repositoryRepository = repositoryRepository;
        this.queryService = queryService;
        this.writeSupport = writeSupport;
    }

    /**
     * 新建仓库（**同时签发 webhook token——明文只在此返回**）。
     *
     * @param tenantId 租户
     * @param command  命令
     * @param operator 操作者
     * @param now      时间
     * @return 视图 + 明文 token（回显一次）
     */
    @Transactional
    public Created create(long tenantId, CreateRepositoryCommand command, String operator, Instant now) {
        TenantContext.requireBusinessId(tenantId);
        CommandSupport.requireConfirmed(command.confirmed(), "新建仓库");
        RepositoryName name = new RepositoryName(command.name());
        // 重名预检查（可读的 409；竞态兜底在仓储的 DuplicateKeyException 翻译）
        repositoryRepository
                .findByName(tenantId, name)
                .ifPresent(
                        existing -> {
                            throw new NexoraException(
                                    CiErrorCode.CI_REPOSITORY_NAME_DUPLICATE, "已存在同名仓库");
                        });

        WebhookToken token = WebhookToken.generate();
        GitRepository repository = new GitRepository(
                tenantId,
                name,
                requireProvider(command),
                new RepoUrl(command.repoUrl()),
                branchOrDefault(command.defaultBranch()),
                token,
                command.checkoutSecretKey(),
                operator,
                now);
        GitRepository created = repositoryRepository.insert(repository);
        writeSupport.audit(
                created.id(),
                CiWriteSupport.ACTION_REPOSITORY_CREATE,
                true,
                "新建仓库：" + created.name().value() + "（" + created.providerKind() + "）");
        return new Created(queryService.viewOf(created), token.plaintext());
    }

    /**
     * 修改仓库（改名 / 分支 / 启停——{@code 04} 端点 3 的可改面）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @param command  命令
     * @param operator 操作者
     * @param now      时间
     * @return 视图
     */
    @Transactional
    public RepositoryView update(
            long tenantId, long id, UpdateRepositoryCommand command, String operator, Instant now) {
        CommandSupport.requireConfirmed(command.confirmed(), "修改仓库");
        requireVersion(command.version());
        GitRepository repository = queryService.requireExisting(tenantId, id);
        // ⚠️ 乐观锁：请求里的期望版本必须与当前版本一致（否则 409）——只判非空 = 锁形同虚设
        CiWriteSupport.requireVersionMatches(command.version(), repository.version());

        if (command.name() != null) {
            repository.rename(new RepositoryName(command.name()), operator, now);
        }
        if (command.defaultBranch() != null) {
            repository.changeBranch(new BranchName(command.defaultBranch()), operator, now);
        }
        if (command.enabled() != null) {
            if (command.enabled()) {
                repository.enable(operator, now);
            } else {
                repository.disable(operator, now);
            }
        }
        GitRepository updated = writeSupport.updateRepository(repository);
        writeSupport.audit(
                id,
                CiWriteSupport.ACTION_REPOSITORY_UPDATE,
                true,
                "修改仓库：" + updated.name().value() + "（启用=" + updated.enabled() + "）");
        return queryService.viewOf(updated);
    }

    /**
     * 软删仓库（运行历史保留；webhook 不再触发）。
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
        CommandSupport.requireConfirmed(confirmed, "删除仓库");
        requireVersion(version);
        GitRepository repository = queryService.requireExisting(tenantId, id);
        if (!repositoryRepository.softDelete(tenantId, id, version, now, operator)) {
            throw CiWriteSupport.concurrent();
        }
        writeSupport.audit(
                id, CiWriteSupport.ACTION_REPOSITORY_DELETE, true, "删除仓库：" + repository.name().value());
    }

    /**
     * 轮换 webhook token（**旧 token 立即失效**——明文只在此返回）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @param confirmed 二次确认
     * @param operator 操作者
     * @param now      时间
     * @return 新明文 token（回显一次）
     */
    @Transactional
    public Rotated rotateWebhookToken(
            long tenantId, long id, Boolean confirmed, String operator, Instant now) {
        CommandSupport.requireConfirmed(confirmed, "轮换 webhook token");
        GitRepository repository = queryService.requireExisting(tenantId, id);
        WebhookToken token = WebhookToken.generate();
        repository.rotateWebhookToken(token, operator, now);
        writeSupport.updateRepository(repository);
        writeSupport.audit(
                id,
                CiWriteSupport.ACTION_REPOSITORY_ROTATE_TOKEN,
                true,
                "轮换 webhook token：" + repository.name().value() + "（旧 token 已失效）");
        return new Rotated(token.plaintext());
    }

    // ────────────────────────── 内部 ──────────────────────────

    private static com.nexora.cicd.domain.model.GitProviderKind requireProvider(
            CreateRepositoryCommand command) {
        if (command.providerKind() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "Git 提供商不能为空");
        }
        return command.providerKind();
    }

    private static BranchName branchOrDefault(String branch) {
        return new BranchName(branch == null || branch.isBlank() ? DEFAULT_BRANCH : branch);
    }

    private static void requireVersion(Long version) {
        if (version == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "缺少版本号（乐观锁）");
        }
    }

    /**
     * 新建结果（**明文 token 只在此出现一次**）。
     *
     * @param view         视图
     * @param webhookToken 明文 token（回显一次）
     */
    public record Created(RepositoryView view, String webhookToken) {
    }

    /**
     * 轮换结果（**新明文 token 只在此出现一次**）。
     *
     * @param webhookToken 新明文 token（回显一次）
     */
    public record Rotated(String webhookToken) {
    }
}
