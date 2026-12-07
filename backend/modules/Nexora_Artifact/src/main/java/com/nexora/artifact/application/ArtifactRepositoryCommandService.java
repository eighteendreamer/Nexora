package com.nexora.artifact.application;

import com.nexora.artifact.application.command.CreateRepositoryCommand;
import com.nexora.artifact.application.command.UpdateRepositoryCommand;
import com.nexora.artifact.domain.ArtifactErrorCode;
import com.nexora.artifact.domain.model.ArtifactKind;
import com.nexora.artifact.domain.model.ArtifactRepository;
import com.nexora.artifact.domain.repository.ArtifactRepositoryStore;
import com.nexora.artifact.domain.repository.ArtifactStore;
import com.nexora.artifact.infrastructure.ArtifactSettings;
import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 制品仓库写操作（{@code 04} §2.1 端点 2 / 3）。
 *
 * <h2>⚠️ 两个端点都是高危（428）</h2>
 * <p>建仓库能定<b>保留期</b>（0 = 永久 = 字节永不清理）；改仓库能<b>缩短保留期</b>
 * （一批制品立刻进入「待清理」）—— 后者比前者更敏感，因此都走 {@code requireConfirmed}。
 *
 * <h2>⚠️ 没有删除</h2>
 * <p>仓库不可删（{@code 02} §2.2 不变式 4）：有制品引用（{@code MEMORY.md} 4.14）。
 * 要「不再使用」就停用它 —— 停用后不能登记新制品，已登记的仍可读、可下载。
 */
@Component("artifactRepositoryCommandService")
public class ArtifactRepositoryCommandService {

    private final ArtifactRepositoryStore repositoryStore;

    private final ArtifactStore artifactStore;

    private final ArtifactSettings settings;

    private final ArtifactWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param repositoryStore 仓库仓储
     * @param artifactStore   制品仓储（计数装配）
     * @param settings        配置读取（保留期上限）
     * @param writeSupport    写支持（审计 + 乐观锁翻译）
     */
    public ArtifactRepositoryCommandService(
            ArtifactRepositoryStore repositoryStore,
            ArtifactStore artifactStore,
            ArtifactSettings settings,
            ArtifactWriteSupport writeSupport) {
        this.repositoryStore = repositoryStore;
        this.artifactStore = artifactStore;
        this.settings = settings;
        this.writeSupport = writeSupport;
    }

    /**
     * 新建仓库（201）。
     *
     * @param tenantId 租户
     * @param command  命令
     * @param now      时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 重名（409）/ 名称或保留期非法（400）
     */
    @Transactional
    public RepositoryView create(long tenantId, CreateRepositoryCommand command, Instant now) {
        TenantContext.requireBusinessId(tenantId);
        CommandSupport.requireConfirmed(command.confirmed(), "新建制品仓库");
        ArtifactKind kind = ArtifactKind.parseOrNull(command.kind());
        ArtifactRepository created = repositoryStore.insert(ArtifactRepository.create(
                tenantId,
                command.projectId(),
                command.name(),
                kind,
                command.retentionDays(),
                command.description(),
                settings.maxRetentionDays(tenantId),
                now));
        writeSupport.audit(
                created.id(),
                ArtifactWriteSupport.ACTION_REPOSITORY_SAVE,
                true,
                "新建仓库「" + created.name().value() + "」（类型 " + created.kind()
                        + "，保留 " + created.retentionDays() + " 天"
                        + (created.retentionDays() == 0 ? " = 永久" : "") + "）");
        return RepositoryView.of(created, 0L, 0L);
    }

    /**
     * 修改仓库（改名 / 改保留期 / 改描述 / 启停）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @param command  命令
     * @param now      时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 缺 version（400）/ 不存在（404）/
     *                         版本冲突（409）/ 重名（409）/ 保留期非法（400）
     */
    @Transactional
    public RepositoryView update(
            long tenantId, long id, UpdateRepositoryCommand command, Instant now) {
        CommandSupport.requireConfirmed(command.confirmed(), "修改制品仓库");
        if (command.version() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "修改仓库必须携带 version（乐观锁）");
        }
        ArtifactRepository current = repositoryStore
                .findById(tenantId, id)
                .orElseThrow(() -> new NexoraException(
                        ArtifactErrorCode.ARTIFACT_REPOSITORY_NOT_FOUND, "制品仓库不存在"));
        ArtifactWriteSupport.requireVersionMatches(command.version(), current.version());

        int oldRetention = current.retentionDays();
        boolean oldEnabled = current.enabled();

        ArtifactRepository updated = current;
        if (command.name() != null) {
            updated = updated.rename(command.name(), now);
        }
        if (command.retentionDays() != null) {
            updated = updated.changeRetention(
                    command.retentionDays(), settings.maxRetentionDays(tenantId), now);
        }
        if (command.description() != null) {
            updated = updated.changeDescription(command.description(), now);
        }
        if (command.enabled() != null) {
            updated = updated.setEnabled(command.enabled(), now);
        }
        if (Boolean.TRUE.equals(command.clearProject())) {
            updated = updated.withProject(null, now);
        } else if (command.projectId() != null) {
            updated = updated.withProject(command.projectId(), now);
        }
        ArtifactRepository persisted = repositoryStore
                .updateWithVersion(updated)
                .orElseThrow(ArtifactWriteSupport::concurrent);

        // ⚠️ 缩短保留期会让一批制品**立刻**变成过期（派生值）—— 审计必须写明新旧值
        String retentionNote = persisted.retentionDays() == oldRetention
                ? ""
                : "（保留期 " + oldRetention + " → " + persisted.retentionDays()
                        + (persisted.retentionDays() < oldRetention ? "，⚠️ 一批制品立即变为待清理" : "")
                        + "）";
        String enabledNote = persisted.enabled() == oldEnabled
                ? ""
                : "（" + (persisted.enabled() ? "启用" : "停用（不再接受新登记）") + "）";
        writeSupport.audit(
                persisted.id(),
                ArtifactWriteSupport.ACTION_REPOSITORY_SAVE,
                true,
                "修改仓库「" + persisted.name().value() + "」" + retentionNote + enabledNote);

        return RepositoryView.of(
                persisted,
                artifactStore.countActive(tenantId, persisted.id()),
                artifactStore.countExpired(tenantId, persisted.id(), persisted.expiredBefore(now)));
    }
}
