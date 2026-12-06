package com.nexora.ai.application;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.ai.domain.model.AiProvider;
import com.nexora.ai.domain.model.InvocationPurpose;
import com.nexora.ai.domain.model.PromptDigest;
import com.nexora.ai.domain.model.SqlProposal;
import com.nexora.ai.domain.port.ChatMessage;
import com.nexora.ai.domain.repository.SqlProposalStore;
import com.nexora.ai.domain.service.PromptBudget;
import com.nexora.ai.domain.service.ReadOnlySqlGuard;
import com.nexora.ai.infrastructure.AiSettings;
import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.database.api.DatabaseQueryFacade;
import com.nexora.database.api.QueryResultSnapshot;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * AI SQL（{@code 04} §2.3 的端点 8 / 11 / 12）。
 *
 * <h2>⚠️⚠️ 生成与执行<b>分开</b>（`01` D2209）</h2>
 * <p>生成只需 {@code ai:invoke}；执行需要 {@code ai:sql:execute}。
 * 「只读白名单」挡得住 {@code DROP TABLE}，挡不住「{@code SELECT * FROM 员工表} 把 PII 拉出来」——
 * 后者只有人看一眼 SQL 才能判断。
 *
 * <h2>⚠️⚠️ 执行路径<b>不</b>加 {@code @Transactional}</h2>
 * <p>两步之间没有必须原子化的东西：先执行（M17 自己管事务），再标记状态。
 * 最坏情况是「SQL 跑完了但标记失败」→ 提案仍是 {@code PROPOSED}（可再点一次，只读无害），
 * 而**不会**出现「标记说执行了、其实没执行」。
 * ⚠️ 反过来（先标记后执行）就危险：标记成功但执行失败 → 状态说 EXECUTED 而数据没读出来。
 */
@Component("aiSqlProposalCommandService")
public class SqlProposalCommandService {

    private final AiInvoker invoker;

    private final AiContracts contracts;

    private final SqlProposalStore proposalStore;

    private final DatabaseQueryFacade queryFacade;

    private final AiSettings settings;

    private final AiWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param invoker       调用编排
     * @param contracts     契约
     * @param proposalStore 提案仓储
     * @param queryFacade   M17 的取数门面（⚠️ 只依赖它的 api 包）
     * @param settings      配置
     * @param writeSupport  审计载体
     */
    @SuppressWarnings("ParameterNumber")
    public SqlProposalCommandService(
            AiInvoker invoker,
            AiContracts contracts,
            SqlProposalStore proposalStore,
            DatabaseQueryFacade queryFacade,
            AiSettings settings,
            AiWriteSupport writeSupport) {
        this.invoker = invoker;
        this.contracts = contracts;
        this.proposalStore = proposalStore;
        this.queryFacade = queryFacade;
        this.settings = settings;
        this.writeSupport = writeSupport;
    }

    /**
     * 生成提案。
     *
     * @param tenantId 租户
     * @param request  请求
     * @param now      时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 缺参数（400）/ 上游（502/504）
     */
    @Transactional
    public AiViews.SqlProposalView propose(
            long tenantId, AiRequests.ProposeSql request, Instant now) {
        CommandSupport.requireConfirmed(request.confirmed(), "生成 SQL 提案");
        if (request.connectionId() == null || request.connectionId() <= 0) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "必须指定数据库连接（connectionId）");
        }
        if (request.naturalLanguage() == null || request.naturalLanguage().isBlank()) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "必须描述你要查什么");
        }
        PromptBudget.requireWithin(
                request.naturalLanguage(), settings.maxContextChars(tenantId));

        AiProvider provider = invoker.resolveProvider();
        int schemaBudget = Math.max(512, Math.min(8000, settings.maxContextChars(tenantId) / 2));
        String schemaSummary = queryFacade
                .describeSchema(tenantId, request.connectionId(), 30, schemaBudget)
                .orElse(null);
        List<ChatMessage> messages = contracts.sqlMessages(request.naturalLanguage(), schemaSummary);
        var chatRequest = contracts.requestFor(
                provider, messages, contracts.sqlSchema(),
                Math.min(provider.maxOutputTokens(), settings.maxOutputTokens(tenantId)));

        AiInvoker.Outcome<String> outcome = invoker.invoke(
                tenantId,
                provider,
                InvocationPurpose.SQL_GENERATION,
                PromptDigest.of(request.naturalLanguage()),
                chatRequest,
                contracts::parseSql,
                now);
        String sql = outcome.value();
        ReadOnlySqlGuard.Result guard = ReadOnlySqlGuard.check(sql);
        SqlProposal persisted = proposalStore.insert(SqlProposal.create(
                tenantId,
                request.connectionId(),
                request.naturalLanguage(),
                sql,
                guard.passed(),
                guard.message(),
                outcome.invocation().id(),
                now));
        writeSupport.audit(
                persisted.id(),
                AiWriteSupport.ACTION_INVOKE_SQL,
                true,
                "生成 SQL 提案（连接 " + persisted.connectionId() + "，validationPassed="
                        + persisted.validationPassed() + "，tokens="
                        + outcome.invocation().usage().total() + "）");
        return AiViews.SqlProposalView.of(persisted);
    }

    /**
     * 执行提案（⚠️ 走 M17，只读）。
     *
     * @param tenantId 租户
     * @param id       提案标识
     * @param request  请求（version / confirmed）
     * @param now      时间
     * @return 执行结果
     * @throws NexoraException 缺确认（428）/ 不存在（404）/ 状态不对（409）/ 非只读（400）/ 执行失败（400）
     */
    public ExecuteOutcome execute(
            long tenantId, long id, AiRequests.UpdateProposal request, Instant now) {
        CommandSupport.requireConfirmed(request.confirmed(), "执行 AI 生成的 SQL");
        SqlProposal proposal = proposalStore.findById(tenantId, id).orElseThrow(
                () -> new NexoraException(AiErrorCode.AI_SQL_PROPOSAL_NOT_FOUND, "SQL 提案不存在"));
        // ⚠️⚠️ **状态先判、版本后判**（本轮由用例 2231 抓出）：
        //    反过来的话，用户在自己那次「执行失败」之后重试，会拿到
        //    「数据已被他人修改」—— 而**没有人**改过它，是他自己刚把它置成了 FAILED。
        //    终态是可行动的信息（「这条已经结束了」），版本冲突则会误导他去刷新重试。
        proposal.requireExecutable();
        AiWriteSupport.requireVersionMatches(request.version(), proposal.version());
        // ⚠️ 再判一次只读：即使落库时通过，执行这一刻仍要过（防手工改库 / 历史数据）
        ReadOnlySqlGuard.check(proposal.generatedSql()).requirePassed();

        Optional<QueryResultSnapshot> snapshot;
        try {
            snapshot = queryFacade.execute(
                    tenantId, proposal.connectionId(), proposal.generatedSql(), null);
        } catch (NexoraException rejected) {
            // ⚠️ M17 的检查器/超时会抛 NexoraException —— 保留它的原因，换成我们自己的码
            throw failAndRethrow(proposal, rejected.getMessage(), now);
        } catch (org.springframework.dao.DataAccessException broken) {
            // ⚠️ 只捕「库执行失败」这一类；编程错误照常抛出（checkstyle IllegalCatch）
            throw failAndRethrow(proposal, broken.getMessage(), now);
        }
        if (snapshot.isEmpty()) {
            // ⚠️ M17 对「连接不存在 / 已软删 / 跨租户」一律返回空 —— 与执行错误分开表述
            proposalStore.updateWithVersion(proposal.markFailed(now));
            throw new NexoraException(
                    AiErrorCode.AI_SQL_EXECUTION_FAILED,
                    "数据库连接不存在或不属于本租户（连接 " + proposal.connectionId() + "）");
        }
        QueryResultSnapshot result = snapshot.get();
        SqlProposal executed = proposalStore.updateWithVersion(
                        proposal.markExecuted(result.rows().size(), now))
                .orElseThrow(AiWriteSupport::concurrent);
        writeSupport.audit(
                executed.id(),
                AiWriteSupport.ACTION_SQL_EXECUTE,
                true,
                "执行 SQL 提案（连接 " + executed.connectionId() + "，行数 "
                        + executed.executedRows() + "）：" + executed.generatedSql());
        return new ExecuteOutcome(AiViews.SqlProposalView.of(executed), result);
    }

    /**
     * 拒绝提案。
     *
     * @param tenantId 租户
     * @param id       提案标识
     * @param request  请求（version / confirmed）
     * @param now      时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 不存在（404）/ 状态不对（409）
     */
    @Transactional
    public AiViews.SqlProposalView reject(
            long tenantId, long id, AiRequests.UpdateProposal request, Instant now) {
        CommandSupport.requireConfirmed(request.confirmed(), "拒绝 SQL 提案");
        SqlProposal proposal = proposalStore.findById(tenantId, id).orElseThrow(
                () -> new NexoraException(AiErrorCode.AI_SQL_PROPOSAL_NOT_FOUND, "SQL 提案不存在"));
        // ⚠️ 同样：先让状态机判（`reject` 内部就是转移校验），再判版本
        SqlProposal toReject = proposal.reject(now);
        AiWriteSupport.requireVersionMatches(request.version(), proposal.version());
        SqlProposal rejected = proposalStore.updateWithVersion(toReject)
                .orElseThrow(AiWriteSupport::concurrent);
        writeSupport.audit(
                rejected.id(),
                AiWriteSupport.ACTION_SQL_REJECT,
                true,
                "拒绝 SQL 提案（连接 " + rejected.connectionId() + "）");
        return AiViews.SqlProposalView.of(rejected);
    }

    /**
     * 标记失败 + 写审计 + 返回要抛的异常。
     *
     * @param proposal 提案
     * @param reason   失败原因
     * @param now      时间
     * @return 要抛的异常（调用方 {@code throw} 它）
     */
    private NexoraException failAndRethrow(SqlProposal proposal, String reason, Instant now) {
        proposalStore.updateWithVersion(proposal.markFailed(now));
        writeSupport.audit(
                proposal.id(),
                AiWriteSupport.ACTION_SQL_EXECUTE,
                true,
                "执行 SQL 提案失败（连接 " + proposal.connectionId() + "）：" + reason);
        return new NexoraException(AiErrorCode.AI_SQL_EXECUTION_FAILED, "SQL 执行失败：" + reason);
    }

    /**
     * 执行结果（提案视图 + M17 的快照）。
     *
     * @param proposal 提案
     * @param result   M17 的查询快照（⚠️ 直接复用它的形状，不另造一个）
     */
    public record ExecuteOutcome(AiViews.SqlProposalView proposal, QueryResultSnapshot result) {
    }
}
