package com.nexora.deployment.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.deployment.domain.DeployErrorCode;
import org.springframework.stereotype.Component;

/**
 * M15 写操作的公共动作载体 —— 照 M14 的 {@code CiWriteSupport} / M17 的
 * {@code DatabaseWriteSupport}。
 *
 * <h2>⚠️ 乐观锁冲突只有一处翻译</h2>
 * <p>仓储的 {@code updateWithVersion} 空返回 → {@link #concurrent()}（409
 * {@code DEPLOY_VERSION_CONFLICT}）—— 避免「有的服务翻成 409、有的当成 404」。
 *
 * <h2>⚠️ 审计动作名集中在这里（{@code 01} D214 的清单 —— <strong>恰好 8 个</strong>）</h2>
 * <p>{@code 09} 配「审计动作恰好 8 个」的守卫 —— <strong>N 由这里的常量决定</strong>（单一来源）。
 *
 * <h2>⚠️ 本模块发 0 个领域事件（{@code 06}）</h2>
 * <p>因此这里只有「审计」，没有 {@code publish} —— 订阅方逐条核过，一个都不成立。
 */
@Component("deployWriteSupport")
public class DeployWriteSupport {

    /** 审计资源类型（审计检索与合规核对的主维度）。 */
    public static final String RESOURCE_TYPE = "deployment";

    // ── 审计动作名（唯一来源 —— 守卫数这里）──────────────────────

    /** 新建 / 修改环境（含改 `PROTECTED` —— **最敏感**：等于开关审批）。 */
    public static final String ACTION_ENVIRONMENT_SAVE = "deployment.environment.save";

    /** 新建 / 修改部署目标（**改命令 = 改「跑什么」**）。 */
    public static final String ACTION_TARGET_SAVE = "deployment.target.save";

    /** 删除部署目标（软删 —— 历史保留）。 */
    public static final String ACTION_TARGET_DELETE = "deployment.target.delete";

    /** 发起发布（含 `NORMAL` 环境的免审批 —— 「没有第二个人」这件事也要能查）。 */
    public static final String ACTION_RELEASE_CREATE = "deployment.release.create";

    /** 审批通过。 */
    public static final String ACTION_RELEASE_APPROVE = "deployment.release.approve";

    /** 审批拒绝（**含理由**）。 */
    public static final String ACTION_RELEASE_REJECT = "deployment.release.reject";

    /** 开始执行。 */
    public static final String ACTION_RELEASE_EXECUTE = "deployment.release.execute";

    /** 手动回滚（发起一条 `kind=ROLLBACK` 的新发布）。 */
    public static final String ACTION_RELEASE_ROLLBACK = "deployment.release.rollback";

    /**
     * 取消发布（`PENDING_APPROVAL` / `APPROVED → CANCELLED`）。
     *
     * <p>⚠️ <strong>设计稿 D214 漏了这个动作</strong>（原本写「恰好 8 个」）：
     * 「谁把一条待发的生产变更撤了」与「谁发起的」同等重要 ——
     * 实现期补上，`01` D214 已回写为 <strong>10 个</strong>（连同下面的
     * {@link #ACTION_TARGET_DELETE}）。
     */
    public static final String ACTION_RELEASE_CANCEL = "deployment.release.cancel";

    /** **某阶段命令命中危险规则**（安全事件 —— **永远写**）。 */
    public static final String ACTION_STEP_DANGEROUS_COMMAND = "deployment.step.dangerous-command";

    private final AuditEventPublisher auditPublisher;

    /**
     * 构造。
     *
     * @param auditPublisher 审计发布器（Core 端口）
     */
    public DeployWriteSupport(AuditEventPublisher auditPublisher) {
        this.auditPublisher = auditPublisher;
    }

    /**
     * 写一条审计。
     *
     * @param resourceId 资源标识
     * @param action     审计动作名（本类的常量）
     * @param highRisk   是否高危
     * @param detail     明细（⚠️ **不得含命令原文 / 制品内容** ——
     *                   只写名称、版本号、阶段、退出码等）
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
        return new NexoraException(
                DeployErrorCode.DEPLOY_VERSION_CONFLICT, "数据已被他人修改（刷新后重试）");
    }

    /**
     * 校验「请求里的期望版本」与「当前聚合版本」一致 —— 不一致 → 409。
     *
     * <p>⚠️⚠️ <strong>只判「非空」是不够的</strong>：那样客户端传任何版本值都会成功，
     * 乐观锁形同虚设（M14 在 2026-10-14 的 API 集成测试实测过这个形态：
     * 过期 {@code version} 的 PATCH 返回 200）。
     *
     * @param clientVersion  请求里的期望版本（可空 —— 空值由调用方的「必填」校验先给 400）
     * @param currentVersion 当前聚合的版本
     */
    public static void requireVersionMatches(Long clientVersion, long currentVersion) {
        if (clientVersion == null || clientVersion != currentVersion) {
            throw concurrent();
        }
    }
}
