package com.nexora.monitor.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.tenant.TenantContext;
import com.nexora.monitor.application.command.SaveProbeCommand;
import com.nexora.monitor.domain.MonitorErrorCode;
import com.nexora.monitor.domain.model.Probe;
import com.nexora.monitor.domain.model.ProbeResult;
import com.nexora.monitor.domain.repository.ProbeRepository;
import java.time.Instant;
import org.springframework.stereotype.Service;

/**
 * 探测项命令服务（{@code 04-api-contract} §2.2 的端点 6 / 7 / 8）。
 *
 * <h2>⚠️⚠️ 三个端点<u>全部</u>要二次确认</h2>
 * <p>它们都让平台<strong>出站请求用户给的地址</strong>（端点 8 是「立即探测一次」）——
 * 这是 SSRF 面。⚠️ {@code OutboundAddressPolicy} 拦的是<strong>地址</strong>，
 * 而「<strong>谁能发起出站请求</strong>」本身也要收紧
 * （{@code 05-permission-matrix} §1.3）。
 *
 * <h2>⚠️ 审计只记「人做了什么」，且<u>不</u>记失败原因</h2>
 * <p>{@link MonitorWriteSupport} 的四条动作码各对应一个「有人按了按钮」的动作。
 * ⚠️ 定时探测<strong>不</strong>写审计 —— 那是后台任务。
 */
@Service
public class ProbeCommandService {

    private final ProbeRepository probeRepository;
    private final ProbeRunService probeRunService;
    private final MonitorWriteSupport writeSupport;
    private final CurrentOperatorResolver operatorResolver;

    /**
     * 构造。
     *
     * @param probeRepository  探测项仓储
     * @param probeRunService  探测执行服务（<strong>手动与定时共用</strong>）
     * @param writeSupport     审计载体
     * @param operatorResolver 当前操作人解析器（Core）
     */
    public ProbeCommandService(
            ProbeRepository probeRepository,
            ProbeRunService probeRunService,
            MonitorWriteSupport writeSupport,
            CurrentOperatorResolver operatorResolver) {
        this.probeRepository = probeRepository;
        this.probeRunService = probeRunService;
        this.writeSupport = writeSupport;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 新建探测项（端点 6，<strong>高危</strong>）。
     *
     * @param command 命令
     * @return 新建的探测项
     * @throws NexoraException 缺二次确认（428）／目标重复（409）／不变式不成立（400）
     */
    public Probe create(SaveProbeCommand command) {
        CommandSupport.requireConfirmed(
                command.confirmed(), "新建探测项（会让平台出站请求该地址）");
        long tenantId = TenantContext.requireBusinessId(TenantContext.requireId());
        // ⚠️ 预检只是为了给一个 409 而不是一个 500 —— 真正的防线是库层的
        //    uk_probe_target（含 COALESCE(server_id, 0)）。
        if (probeRepository.existsTarget(
                tenantId, command.kind(), command.serverId(), command.target())) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_TARGET_DUPLICATE,
                    "该探测目标已存在：" + command.target());
        }
        String operator = operatorResolver.resolve();
        Instant now = Instant.now();
        Probe probe = new Probe(
                tenantId,
                command.serverId(),
                command.kind(),
                command.target(),
                command.intervalSeconds(),
                command.timeoutMillis(),
                command.failureThreshold(),
                operator,
                now);
        if (Boolean.FALSE.equals(command.enabled())) {
            probe.disable(operator, now);
        }
        Probe saved = probeRepository.insert(probe);
        writeSupport.audit(
                saved.id(),
                MonitorWriteSupport.ACTION_PROBE_CHANGE,
                true,
                "create kind=" + saved.kind() + "; serverId=" + saved.serverId()
                        + "; target=" + saved.target().value()
                        + "; intervalSeconds=" + saved.intervalSeconds());
        return saved;
    }

    /**
     * 修改探测项（端点 7，<strong>高危</strong>）。
     *
     * <p>⚠️ <strong>{@code kind} 不可变</strong>（目标字符串的形状由它决定）——
     * 要换类型就新建一条 + 停用旧的。
     *
     * <p>⚠️ {@code enabled} 为 {@code null} 表示「不改」——
     * 把它当成 {@code false} 会让<strong>编辑一次就停用</strong>（{@code MEMORY.md} 2.14）。
     *
     * @param id      探测项标识
     * @param command 命令
     * @return 更新后的探测项
     * @throws NexoraException 缺二次确认（428）／不存在（404）／版本冲突（409）／不变式不成立（400）
     */
    public Probe update(long id, SaveProbeCommand command) {
        CommandSupport.requireConfirmed(
                command.confirmed(), "修改探测项（会让平台出站请求该地址）");
        long tenantId = TenantContext.requireId();
        Probe probe = probeRepository
                .findById(tenantId, id)
                .orElseThrow(() -> new NexoraException(
                        MonitorErrorCode.MONITOR_PROBE_NOT_FOUND, "探测项不存在：" + id));
        // ⚠️ `Probe.version()` 返回**基本类型 long**（不能对它调 equals —— 实测编译错误
        //    「无法取消引用 long」）。比较前先判 null：DTO 的 @NotNull 已经保证 HTTP 路径
        //    不会走到这里，但服务可能被别的调用方直接调。
        if (command.version() == null || command.version() != probe.version()) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_VERSION_CONFLICT,
                    "探测项已被他人修改，请刷新后重试");
        }
        // ⚠️⚠️ `kind` **不可变**（`Probe` 类注释逐字：「要换类型 = 新建探测 + 停用旧的」）——
        //    这里**显式拒绝**，而不是忽略：
        //    ① 静默丢掉一个「请求里给了」的字段会让调用方以为改成功了；
        //    ② 更糟的是下面的 `probe.update(...)` 会**用旧 kind 校验新 target**，
        //       报出「探测 URL 语法非法」这种**指向错误方向**的消息
        //       —— 2026-10-12 联调实测：HTTP→TCP 的编辑得到的就是它（`00-scope` §9.1）。
        if (!java.util.Objects.equals(command.kind(), probe.kind())) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_PROBE_KIND_IMMUTABLE,
                    "探测类型不可修改（当前 " + probe.kind() + "，请求 " + command.kind()
                            + "）—— 请新建一条 " + command.kind() + " 探测项并停用旧的");
        }
        String operator = operatorResolver.resolve();
        Instant now = Instant.now();
        probe.update(
                command.serverId(),
                command.target(),
                command.intervalSeconds(),
                command.timeoutMillis(),
                command.failureThreshold(),
                operator,
                now);
        // ⚠️ null = 不改（不是「停用」）。
        if (command.enabled() != null) {
            if (command.enabled()) {
                probe.enable(operator, now);
            } else {
                probe.disable(operator, now);
            }
        }
        Probe saved = probeRepository
                .updateWithVersion(probe)
                .orElseThrow(() -> new NexoraException(
                        MonitorErrorCode.MONITOR_VERSION_CONFLICT,
                        "探测项已被他人修改，请刷新后重试"));
        writeSupport.audit(
                saved.id(),
                MonitorWriteSupport.ACTION_PROBE_CHANGE,
                true,
                "update target=" + saved.target().value()
                        + "; intervalSeconds=" + saved.intervalSeconds()
                        + "; enabled=" + saved.enabled());
        return saved;
    }

    /**
     * 立即探测一次（端点 8，<strong>高危</strong>）。
     *
     * <p>⚠️⚠️ <strong>探测失败仍然返回结果（200），不是 4xx</strong> ——
     * 「连不上」正是这个端点要测的东西（{@code 04} §3.3）。
     *
     * <p>⚠️ 它<strong>记一条 {@code probe_result}</strong>，与定时探测
     * <strong>走同一条路径</strong>（{@link ProbeRunService#runOne}）——
     * 否则「手动测通了、定时还是失败」会<strong>查不出原因</strong>。
     *
     * @param id  探测项标识
     * @param confirmed 二次确认
     * @return 探测结果（成功或失败）
     * @throws NexoraException 缺二次确认（428）／不存在（404）
     */
    public ProbeResult runNow(long id, Boolean confirmed) {
        CommandSupport.requireConfirmed(confirmed, "立即探测一次（会让平台出站请求该地址）");
        long tenantId = TenantContext.requireId();
        Probe probe = probeRepository
                .findById(tenantId, id)
                .orElseThrow(() -> new NexoraException(
                        MonitorErrorCode.MONITOR_PROBE_NOT_FOUND, "探测项不存在：" + id));
        ProbeResult result = probeRunService.runOne(probe, Instant.now());
        // ⚠️ 审计**不记**失败原因与目标地址 —— 它可能带内网信息。
        writeSupport.audit(
                id,
                MonitorWriteSupport.ACTION_PROBE_RUN,
                true,
                "run success=" + result.success());
        return result;
    }
}
