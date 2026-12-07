package com.nexora.deployment.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.deployment.application.command.CreateEnvironmentCommand;
import com.nexora.deployment.application.command.UpdateEnvironmentCommand;
import com.nexora.deployment.domain.model.DeployEnvironment;
import com.nexora.deployment.domain.model.ProtectionLevel;
import com.nexora.deployment.domain.repository.DeployEnvironmentRepository;
import com.nexora.deployment.domain.repository.DeployTargetRepository;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 环境写操作（{@code 04} §2.1 端点 2 / 3）。
 *
 * <h2>⚠️ 两个端点都是高危（428）</h2>
 * <p>建环境能定<strong>审批策略</strong>；改环境能<strong>关掉审批</strong>
 * （`PROTECTED → NORMAL`）—— 后者比前者更敏感，因此都走 {@code requireConfirmed}。
 *
 * <h2>⚠️ 没有删除</h2>
 * <p>环境不可删（{@code 02} §2.3）：有历史发布引用，且「停用环境」会让
 * 「这条发布为什么不能再发」变得含糊。要「不再使用」就停用它下面的目标。
 */
@Component("deployEnvironmentCommandService")
public class DeployEnvironmentCommandService {

    private final DeployEnvironmentRepository environmentRepository;

    private final DeployTargetRepository targetRepository;

    private final DeployWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param environmentRepository 环境仓储
     * @param targetRepository      目标仓储（`targetCount` 的装配）
     * @param writeSupport          写支持（审计 + 乐观锁翻译）
     */
    public DeployEnvironmentCommandService(
            DeployEnvironmentRepository environmentRepository,
            DeployTargetRepository targetRepository,
            DeployWriteSupport writeSupport) {
        this.environmentRepository = environmentRepository;
        this.targetRepository = targetRepository;
        this.writeSupport = writeSupport;
    }

    /**
     * 新建环境（201）。
     *
     * @param tenantId 租户
     * @param command  命令
     * @param now      时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 重名（409）/ 名称非法（400）
     */
    @Transactional
    public EnvironmentView create(long tenantId, CreateEnvironmentCommand command, Instant now) {
        TenantContext.requireBusinessId(tenantId);
        CommandSupport.requireConfirmed(command.confirmed(), "新建部署环境");
        DeployEnvironment created = environmentRepository.insert(DeployEnvironment.create(
                tenantId,
                command.name(),
                ProtectionLevel.parseOrNull(command.protectionLevel()),
                command.description(),
                now));
        writeSupport.audit(
                created.id(),
                DeployWriteSupport.ACTION_ENVIRONMENT_SAVE,
                true,
                "新建环境「" + created.name().value() + "」（保护级别 "
                        + created.protectionLevel() + "）");
        return EnvironmentView.of(created, 0L);
    }

    /**
     * 修改环境。
     *
     * @param tenantId 租户
     * @param id       标识
     * @param command  命令
     * @param now      时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 不存在（404）/ 版本冲突（409）/ 重名（409）
     */
    @Transactional
    public EnvironmentView update(
            long tenantId, long id, UpdateEnvironmentCommand command, Instant now) {
        CommandSupport.requireConfirmed(command.confirmed(), "修改部署环境");
        if (command.version() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "修改环境必须携带 version（乐观锁）");
        }
        DeployEnvironment current = environmentRepository
                .findById(tenantId, id)
                .orElseThrow(() -> new NexoraException(
                        com.nexora.deployment.domain.DeployErrorCode.DEPLOY_ENVIRONMENT_NOT_FOUND,
                        "部署环境不存在"));
        DeployWriteSupport.requireVersionMatches(command.version(), current.version());

        ProtectionLevel oldLevel = current.protectionLevel();
        DeployEnvironment updated = current;
        if (command.name() != null) {
            updated = updated.rename(command.name(), now);
        }
        if (command.protectionLevel() != null) {
            updated = updated.changeProtection(ProtectionLevel.parseOrNull(command.protectionLevel()), now);
        }
        if (command.description() != null) {
            updated = updated.changeDescription(command.description(), now);
        }
        DeployEnvironment persisted =
                environmentRepository.updateWithVersion(updated).orElseThrow(DeployWriteSupport::concurrent);

        boolean protectionChanged = oldLevel != persisted.protectionLevel();
        writeSupport.audit(
                persisted.id(),
                DeployWriteSupport.ACTION_ENVIRONMENT_SAVE,
                true,
                "修改环境「" + persisted.name().value() + "」"
                        + (protectionChanged
                                ? "（保护级别 " + oldLevel + " → " + persisted.protectionLevel()
                                        + "）"
                                : ""));
        return EnvironmentView.of(
                persisted, targetRepository.countByEnvironment(tenantId, persisted.id()));
    }
}
