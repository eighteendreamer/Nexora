package com.nexora.artifact.application;

import com.nexora.artifact.domain.ArtifactErrorCode;
import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import org.springframework.stereotype.Component;

/**
 * M16 写操作的公共动作载体 —— 照 M14 的 {@code CiWriteSupport} / M15 的
 * {@code DeployWriteSupport}。
 *
 * <h2>⚠️ 乐观锁冲突只有一处翻译</h2>
 * <p>仓储的 {@code updateWithVersion} 空返回 → {@link #concurrent()}（409
 * {@code ARTIFACT_VERSION_CONFLICT}）—— 避免「有的服务翻成 409、有的当成 404」。
 *
 * <h2>⚠️ 审计动作名集中在这里（{@code 01} D210 的清单 —— <b>恰好 5 个</b>）</h2>
 * <p>{@code 09} 配「审计动作恰好 5 个」的守卫 —— <b>N 由这里的常量决定</b>（单一来源）。
 *
 * <h2>⚠️ 本模块发 0 个领域事件（{@code 06}）</h2>
 * <p>因此这里只有「审计」，没有 {@code publish} —— 订阅方逐条核过，一个都不成立。
 */
@Component("artifactWriteSupport")
public class ArtifactWriteSupport {

    /** 审计资源类型（审计检索与合规核对的主维度）。 */
    public static final String RESOURCE_TYPE = "artifact";

    // ── 审计动作名（唯一来源 —— 守卫数这里）──────────────────────

    /** 建 / 改仓库（含改保留期 —— <b>缩短保留期 = 让一批制品进入待清理</b>）。 */
    public static final String ACTION_REPOSITORY_SAVE = "artifact.repository.save";

    /** 登记制品（含 OCI 坐标）。 */
    public static final String ACTION_REGISTER = "artifact.register";

    /** 删除单个制品（软删记录；⚠️ 字节的生命周期属 M19 —— 见 {@code 02} §3.5 的实现期修正）。 */
    public static final String ACTION_DELETE = "artifact.delete";

    /** <b>批量清理过期</b>（不可逆，<b>永远高危</b>）。 */
    public static final String ACTION_PURGE = "artifact.purge";

    /**
     * 签发下载跳转。
     *
     * <p>⚠️ 与 M19 的 {@code storage.download} 分工：本模块记「谁要了哪个<b>制品</b>」，
     * M19 记「哪个<b>对象</b>被签发」—— 两者不是重复，前者是业务判断，后者是存储判断。
     */
    public static final String ACTION_DOWNLOAD_ISSUED = "artifact.download-issued";

    private final AuditEventPublisher auditPublisher;

    /**
     * 构造。
     *
     * @param auditPublisher 审计发布器（Core 端口）
     */
    public ArtifactWriteSupport(AuditEventPublisher auditPublisher) {
        this.auditPublisher = auditPublisher;
    }

    /**
     * 写一条审计。
     *
     * @param resourceId 资源标识
     * @param action     审计动作名（本类的常量）
     * @param highRisk   是否高危
     * @param detail     明细（⚠️ <b>不得含字节内容</b> —— 只写名称、版本号、键的形状说明、坐标）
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
                ArtifactErrorCode.ARTIFACT_VERSION_CONFLICT, "数据已被他人修改（刷新后重试）");
    }

    /**
     * 校验「请求里的期望版本」与「当前聚合版本」一致 —— 不一致 → 409。
     *
     * <p>⚠️⚠️ <b>只判「非空」是不够的</b>：那样客户端传任何版本值都会成功，
     * 乐观锁形同虚设（M14 在 2026-10-14 的 API 集成测试实测过这个形态）。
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
