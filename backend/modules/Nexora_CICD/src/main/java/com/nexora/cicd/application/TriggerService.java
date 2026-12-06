package com.nexora.cicd.application;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.nexora.cicd.application.command.TriggerRunCommand;
import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.cicd.domain.model.CiPipeline;
import com.nexora.cicd.domain.model.GitRepository;
import com.nexora.cicd.domain.model.PipelineTriggers;
import com.nexora.cicd.domain.model.TriggerKind;
import com.nexora.cicd.domain.model.WebhookToken;
import com.nexora.cicd.domain.repository.CiPipelineRepository;
import com.nexora.cicd.domain.repository.GitRepositoryRepository;
import com.nexora.cicd.domain.service.WebhookEventMatcher;
import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * 三种触发的**收敛与鉴权**（{@code 01} D101 的 ① 层——都汇入
 * {@link RunOrchestrationService#submit}）。
 *
 * <h2>⚠️ Manual（{@code 04} 端点 11）</h2>
 * <p>权限点 + 428 确认；触发来源 {@code MANUAL}、触发者 = 操作者。
 *
 * <h2>⚠️⚠️ Webhook（{@code 04} 端点 17 —— **无会话路径**）</h2>
 * <ul>
 *   <li>鉴权 = **token 三段式**（签发→回显→哈希比对——{@code WebhookToken.sha256Hex} 唯一实现）；
 *       失败 → 401（**不带更多信息**：不区分「没这个仓库」与「token 错」）；</li>
 *   <li>仓库停用 / 软删 / pipeline 停用 → **静默 202 {@code triggered:false}**（外部不告知）；</li>
 *   <li>命中 → 对每条匹配的启用 pipeline 逐一 submit（**并发闸门被拒的静默跳过**——
 *       外部看到的仍是「没触发」）；</li>
 *   <li>载荷**只读两个字段**：事件头（按 provider 选）+ body 的 {@code ref}
 *       （{@code WebhookEventMatcher} 纯函数）；垃圾 body 不报错（读不到 = 不匹配）。</li>
 * </ul>
 *
 * <h2>⚠️ Schedule（{@code 01} D108 —— 停机错过的档期不补跑）</h2>
 * <p>{@link #scanSchedules} 由调度任务每分钟调一次：对每条「启用 + 配了 schedule」的
 * pipeline 判「上一分钟内到期」（{@code CronExpression.next(now-60s) <= now}）——
 * ⚠️ 扫描重复触发由**并发闸门**兜底（同一 pipeline 至多一个活跃 run）；
 * ⚠️ cron 按**服务器时区**解释（登记）。
 */
@Component("ciTriggerService")
public class TriggerService {

    private static final Logger log = LoggerFactory.getLogger(TriggerService.class);

    private final CiPipelineRepository pipelineRepository;

    private final GitRepositoryRepository repositoryRepository;

    private final RunOrchestrationService orchestrationService;

    private final CiWriteSupport writeSupport;

    private final JsonMapper jsonMapper;

    /**
     * 构造。
     *
     * @param pipelineRepository    流水线仓储
     * @param repositoryRepository  仓库仓储（token 路由）
     * @param orchestrationService  执行链唯一编排点
     * @param writeSupport          写支持（Manual 触发的审计）
     * @param jsonMapper            JSON 映射器（webhook body 只读 ref 字段）
     */
    public TriggerService(
            CiPipelineRepository pipelineRepository,
            GitRepositoryRepository repositoryRepository,
            RunOrchestrationService orchestrationService,
            CiWriteSupport writeSupport,
            JsonMapper jsonMapper) {
        this.pipelineRepository = pipelineRepository;
        this.repositoryRepository = repositoryRepository;
        this.orchestrationService = orchestrationService;
        this.writeSupport = writeSupport;
        this.jsonMapper = jsonMapper;
    }

    // ────────────────────────── Manual ──────────────────────────

    /**
     * 手动触发（{@code 04} §3.2 —— 202 即返，返回 runId）。
     *
     * @param tenantId 租户
     * @param command  命令
     * @param operator 操作者
     * @param now      时间
     * @return 运行标识
     */
    @Transactional
    public long triggerManual(long tenantId, TriggerRunCommand command, String operator, Instant now) {
        CommandSupport.requireConfirmed(command.confirmed(), "手动触发运行");
        if (command.pipelineId() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "流水线标识不能为空");
        }
        long runId = orchestrationService.submit(
                tenantId,
                command.pipelineId(),
                TriggerKind.MANUAL,
                operator,
                command.variablesOverride(),
                null,
                command.gitBranch(),
                command.commitSha(),
                now);
        writeSupport.audit(
                runId, CiWriteSupport.ACTION_RUN_TRIGGERED, true, "手动触发运行 #" + runId);
        return runId;
    }

    // ────────────────────────── Webhook ──────────────────────────

    /**
     * 处理一次 webhook 事件（**无会话**——token 即鉴权）。
     *
     * <p>⚠️⚠️ <strong>本方法刻意不加 {@code @Transactional}</strong>（2026-10-14 编排集成测试实测）：
     * 它<strong>逐条</strong>提交（{@code submit} 自带事务），而并发闸门被拒时 PG 会把
     * <strong>当前事务标记为中止</strong>——若整个循环共用一个事务，第一条被闸门拒的 pipeline
     * 就会让后续 pipeline 的查询全部报 {@code 25P02}（{@code current transaction is aborted}），
     * 「逐条静默跳过」名存实亡（异常还会逃出本方法）。逐条各自的事务边界才是隔离的实现。
     *
     * @param provider  路径里的提供商（{@code gitea} / {@code gitlab} / {@code github}）
     * @param token     路径里的明文 token（与库中哈希比对）
     * @param eventName 事件头（按 provider 选的头的值；可空）
     * @param body      原始 body（只读 {@code ref} 字段）
     * @param now       时间
     * @return 结果（恒 202；{@code triggered=false} 时 {@code runIds} 为空）
     * @throws NexoraException token 无效（401——不带更多信息）
     */
    public WebhookResult handleWebhook(
            String provider, String token, String eventName, String body, Instant now) {
        if (token == null || token.isBlank()) {
            throw new NexoraException(CiErrorCode.CI_WEBHOOK_TOKEN_INVALID, "webhook token 无效");
        }
        Optional<GitRepository> repository =
                repositoryRepository.findByTokenHash(WebhookToken.sha256Hex(token));
        if (repository.isEmpty()) {
            // ⚠️ 401 不带更多信息：不区分「没这个仓库」与「token 错」
            throw new NexoraException(CiErrorCode.CI_WEBHOOK_TOKEN_INVALID, "webhook token 无效");
        }
        GitRepository repo = repository.orElseThrow();
        if (!repo.isUsable()) {
            // 仓库停用 / 软删 → **静默**（外部不告知——04 §3.5）
            log.info("webhook 命中已停用/已删仓库 #{}（provider={}）——静默忽略", repo.id(), provider);
            return WebhookResult.notTriggered();
        }

        WebhookRef payload = readPayload(body);
        String branch = WebhookEventMatcher.parseBranch(payload == null ? null : payload.ref());
        String commitSha = payload == null ? null : payload.resolvedCommitSha();
        List<Long> runIds = new ArrayList<>();
        for (CiPipeline pipeline : pipelineRepository.findEnabledByRepository(repo.tenantId(), repo.id())) {
            PipelineTriggers.WebhookTriggers webhook =
                    pipeline.triggers().webhook();
            if (!WebhookEventMatcher.matches(webhook, eventName, branch)) {
                continue;
            }
            try {
                runIds.add(orchestrationService.submit(
                        repo.tenantId(),
                        pipeline.id(),
                        TriggerKind.WEBHOOK,
                        "webhook:" + repo.id(),
                        null,
                        null,
                        branch,
                        commitSha,
                        now));
            } catch (NexoraException gateRejected) {
                // 并发闸门被拒（已有活跃 run）→ 静默跳过（外部看到的仍是「没触发」）
                log.info(
                        "webhook 命中 pipeline #{} 但被闸门拒（{}）——静默跳过",
                        pipeline.id(), gateRejected.getErrorCode().code());
            }
        }
        if (runIds.isEmpty()) {
            return WebhookResult.notTriggered();
        }
        return new WebhookResult(true, List.copyOf(runIds));
    }

    /** 只读 body 的 {@code ref} / {@code after} / {@code checkout_sha} 字段（垃圾 body 不报错）。 */
    private WebhookRef readPayload(String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        try {
            return jsonMapper.readValue(body, WebhookRef.class);
        } catch (tools.jackson.core.JacksonException notJson) {
            return null; // 外部形状不可控——读不到就是不匹配（04 §3.4 的「我们读什么」）
        }
    }

    // ────────────────────────── Schedule ──────────────────────────

    /**
     * 扫描到期的定时触发（每分钟一次——{@code ScheduleScanTask} 调用）。
     *
     * <p>⚠️⚠️ <strong>本方法刻意不加 {@code @Transactional}</strong>（同 {@link #handleWebhook}）：
     * 逐条提交 + 各自的事务边界——否则第一条被闸门拒的 pipeline 会把整个扫描的中止事务
     * 传染给后续每一条（{@code 25P02}）。
     *
     * @param now 扫描时刻
     * @return 触发了几条
     */
    public int scanSchedules(Instant now) {
        int triggered = 0;
        for (CiPipeline pipeline : pipelineRepository.findAllSchedulable()) {
            PipelineTriggers.ScheduleTriggers schedule = pipeline.triggers().schedule();
            if (schedule == null || !isDue(schedule.cron().sixFieldForm(), now)) {
                continue;
            }
            try {
                orchestrationService.submit(
                        pipeline.tenantId(),
                        pipeline.id(),
                        TriggerKind.SCHEDULE,
                        "scheduler",
                        null,
                        null,
                        now);
                triggered++;
            } catch (NexoraException skipped) {
                // 上一轮还在跑 / 刚被停用——静默跳过（下一轮自然重判）
                log.info(
                        "定时触发 pipeline #{} 被跳过（{}）", pipeline.id(), skipped.getErrorCode().code());
            }
        }
        return triggered;
    }

    /**
     * 「上一分钟内到期」判定：{@code next(now-60s) <= now}。
     *
     * <p>⚠️ 重复扫描的窗口重叠由**并发闸门**兜底（同一 pipeline 至多一个活跃 run——
     * 即使判重了也不会双跑）；⚠️ cron 按服务器时区解释（登记）。
     */
    private static boolean isDue(String sixFieldCron, Instant now) {
        try {
            CronExpression cron = CronExpression.parse(sixFieldCron);
            ZoneId zone = ZoneId.systemDefault();
            LocalDateTime previous = LocalDateTime.ofInstant(now.minusSeconds(60), zone);
            LocalDateTime next = cron.next(previous);
            if (next == null) {
                return false;
            }
            return !next.isAfter(LocalDateTime.ofInstant(now, zone));
        } catch (IllegalArgumentException badCron) {
            // 保存时已全量校验——到这里 = 数据异常（跳过 + WARN，不炸扫描任务）
            log.warn("定时表达式无法解析（{}）——跳过该 pipeline", sixFieldCron, badCron);
            return false;
        }
    }

    // ────────────────────────── 形状 ──────────────────────────

    /**
     * webhook 结果（{@code 04} §3.4 —— **恒 202**；未命中不解释原因）。
     *
     * @param triggered 是否触发了至少一条 run
     * @param runIds    触发的 run 标识（未命中时为空列表）
     */
    public record WebhookResult(boolean triggered, List<Long> runIds) {

        /**
         * 未命中（静默）。
         *
         * @return 结果
         */
        public static WebhookResult notTriggered() {
            return new WebhookResult(false, List.of());
        }
    }

    /** body 的只读投影（**只声明我们要读的字段**——其余忽略）。 */
    private record WebhookRef(
            @JsonProperty("ref") String ref,
            @JsonProperty("after") String after,
            @JsonProperty("checkout_sha") String checkoutSha) {

        private static final String ZERO_SHA = "0000000000000000000000000000000000000000";

        String resolvedCommitSha() {
            if (checkoutSha != null && !checkoutSha.isBlank() && !ZERO_SHA.equals(checkoutSha.trim())) {
                return checkoutSha.trim();
            }
            if (after != null && !after.isBlank() && !ZERO_SHA.equals(after.trim())) {
                return after.trim();
            }
            return null;
        }
    }
}
