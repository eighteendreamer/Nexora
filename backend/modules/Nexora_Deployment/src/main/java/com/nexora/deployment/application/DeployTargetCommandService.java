package com.nexora.deployment.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.deployment.application.command.CreateTargetCommand;
import com.nexora.deployment.application.command.UpdateTargetCommand;
import com.nexora.deployment.domain.DeployErrorCode;
import com.nexora.deployment.domain.model.DeployTarget;
import com.nexora.deployment.domain.model.TargetLimits;
import com.nexora.deployment.domain.repository.DeployTargetRepository;
import com.nexora.deployment.infrastructure.DeploySettings;
import com.nexora.server.api.ServerQueryFacade;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 部署目标写操作（{@code 04} §2.2 端点 5 / 7 / 8）。
 *
 * <h2>⚠️ 三个端点都是高危（428）</h2>
 * <p>写目标 = 定义「在目标机上跑什么命令」—— 与 M14 的 YAML 同级。
 *
 * <h2>⚠️ 保存时<strong>不</strong>做危险命令判定</h2>
 * <p>危险命令的闸门在<strong>执行期</strong>（{@code 02} §七 的 20 号码）：
 * 保存时不拦（策略可能变化，且用户不知道目标机的规则库）。
 * 这与 M14 的 D102 一致 —— 但 M14 是执行前判定，本模块也是。
 *
 * <h2>⚠️ M10 里服务器不存在 → 保存时<strong>就</strong>拒（404）</h2>
 * <p>与「执行期每次校验」<strong>不冲突</strong>：保存时校验是「别让我建一个指向
 * 不存在机器的目标」（立刻可发现）；执行期校验是「别让悬空引用跑起来」
 * （机器可能在保存之后被删）。两者都要有 —— 前者是体验，后者是安全。
 */
@Component("deployTargetCommandService")
public class DeployTargetCommandService {

    private static final Logger log = LoggerFactory.getLogger(DeployTargetCommandService.class);

    private final DeployTargetRepository targetRepository;

    private final EnvironmentQueryService environmentQueryService;

    private final DeployTargetQueryService targetQueryService;

    private final DeployWriteSupport writeSupport;

    private final DeploySettings settings;

    private final ObjectProvider<ServerQueryFacade> serverQueryFacadeProvider;

    /**
     * 构造。
     *
     * @param targetRepository          目标仓储
     * @param environmentQueryService   环境查询（404 语义）
     * @param targetQueryService        目标查询（视图装配 + 404 语义）
     * @param writeSupport              写支持
     * @param settings                  配置（上限集合）
     * @param serverQueryFacadeProvider M10 门面（保存时校验服务器存在；缺失时跳过 + WARN）
     */
    public DeployTargetCommandService(
            DeployTargetRepository targetRepository,
            EnvironmentQueryService environmentQueryService,
            DeployTargetQueryService targetQueryService,
            DeployWriteSupport writeSupport,
            DeploySettings settings,
            ObjectProvider<ServerQueryFacade> serverQueryFacadeProvider) {
        this.targetRepository = targetRepository;
        this.environmentQueryService = environmentQueryService;
        this.targetQueryService = targetQueryService;
        this.writeSupport = writeSupport;
        this.settings = settings;
        this.serverQueryFacadeProvider = serverQueryFacadeProvider;
    }

    /**
     * 新建目标（201）。
     *
     * @param tenantId 租户
     * @param command  命令
     * @param now      时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 参数缺失（400）/ 环境不存在（404）/
     *      M10 里服务器不存在（404）/ 同环境重名（409）/ 形状非法（400）
     */
    @Transactional
    public TargetView create(long tenantId, CreateTargetCommand command, Instant now) {
        TenantContext.requireBusinessId(tenantId);
        CommandSupport.requireConfirmed(command.confirmed(), "新建部署目标");
        if (command.environmentId() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "必须指定部署环境");
        }
        if (command.serverId() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "必须指定服务器");
        }
        environmentQueryService.requireExisting(tenantId, command.environmentId());
        requireServerExists(tenantId, command.serverId());

        TargetLimits limits = settings.targetLimits(tenantId);
        DeployTarget created = targetRepository.insert(DeployTarget.create(
                tenantId,
                command.environmentId(),
                command.serverId(),
                command.projectId(),
                command.name(),
                command.deployPath(),
                command.preCheckCommand(),
                command.backupCommand(),
                command.deployCommand(),
                command.healthCheckCommand(),
                command.rollbackCommand(),
                command.healthCheckRetries(),
                command.healthCheckIntervalSeconds(),
                limits,
                now));
        writeSupport.audit(
                created.id(),
                DeployWriteSupport.ACTION_TARGET_SAVE,
                true,
                "新建部署目标「" + created.name().value() + "」（环境 #" + created.environmentId()
                        + "，服务器 #" + created.serverId() + "）");
        return targetQueryService.view(tenantId, created);
    }

    /**
     * 修改目标（命令 / 目录 / 健康检查 / 启停）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @param command  命令
     * @param now      时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 不存在（404）/ 版本冲突（409）/ 形状非法（400）
     */
    @Transactional
    public TargetView update(
            long tenantId, long id, UpdateTargetCommand command, Instant now) {
        CommandSupport.requireConfirmed(command.confirmed(), "修改部署目标");
        if (command.version() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "修改部署目标必须携带 version（乐观锁）");
        }
        DeployTarget current = targetQueryService.requireExisting(tenantId, id);
        DeployWriteSupport.requireVersionMatches(command.version(), current.version());

        TargetLimits limits = settings.targetLimits(tenantId);
        DeployTarget updated = current.update(
                command.name(),
                command.deployPath(),
                command.preCheckCommand(),
                command.backupCommand(),
                command.deployCommand(),
                command.healthCheckCommand(),
                command.rollbackCommand(),
                command.healthCheckRetries(),
                command.healthCheckIntervalSeconds(),
                limits,
                now);
        if (command.enabled() != null) {
            // ⚠️ 幂等：已经是目标态时 setEnabled 返回自身（时间不推进）
            updated = updated.setEnabled(command.enabled(), now);
        }
        if (Boolean.TRUE.equals(command.clearProject())) {
            updated = updated.withProject(null, now);
        } else if (command.projectId() != null) {
            updated = updated.withProject(command.projectId(), now);
        }
        DeployTarget persisted =
                targetRepository.updateWithVersion(updated).orElseThrow(DeployWriteSupport::concurrent);
        writeSupport.audit(
                persisted.id(),
                DeployWriteSupport.ACTION_TARGET_SAVE,
                true,
                "修改部署目标「" + persisted.name().value() + "」（启用=" + persisted.enabled() + "）");
        return targetQueryService.view(tenantId, persisted);
    }

    /**
     * 软删目标（{@code version} 与 {@code confirmed} 走 query —— 照 M17/M14 的既有形状）。
     *
     * @param tenantId  租户
     * @param id        标识
     * @param version   期望版本
     * @param confirmed 二次确认
     * @param now       时间
     * @throws NexoraException 缺确认（428）/ 不存在（404）/ 版本冲突（409）
     */
    @Transactional
    public void softDelete(long tenantId, long id, Long version, Boolean confirmed, Instant now) {
        CommandSupport.requireConfirmed(confirmed, "删除部署目标");
        if (version == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "删除部署目标必须携带 version");
        }
        DeployTarget current = targetQueryService.requireExisting(tenantId, id);
        if (!targetRepository.softDelete(tenantId, id, version, now)) {
            throw DeployWriteSupport.concurrent();
        }
        writeSupport.audit(
                id,
                DeployWriteSupport.ACTION_TARGET_DELETE,
                true,
                "删除部署目标「" + current.name().value() + "」（发布历史保留）");
    }

    /**
     * 保存时校验「服务器存在且属于本租户」。
     *
     * <p>⚠️ M10 不可用时<strong>跳过 + WARN</strong>（不是拒绝保存）：
     * 那会让「M10 临时不可用」变成「部署配置一个字都改不了」。
     * 真正的硬闸门在<strong>执行前</strong>（{@code DEPLOY_SERVER_NOT_FOUND}）。
     *
     * @param tenantId 租户
     * @param serverId 服务器
     */
    private void requireServerExists(long tenantId, long serverId) {
        ServerQueryFacade facade = serverQueryFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("服务器模块不可用——跳过保存时的服务器归属校验（租户 {}，服务器 #{}）",
                    tenantId, serverId);
            return;
        }
        if (facade.findById(tenantId, serverId).isEmpty()) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_SERVER_NOT_FOUND, "服务器不存在或不属于本租户");
        }
    }
}
