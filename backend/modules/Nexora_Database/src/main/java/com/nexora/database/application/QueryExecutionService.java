package com.nexora.database.application;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.secret.SecretCipher;
import com.nexora.database.application.command.ExecuteQueryCommand;
import com.nexora.database.domain.DatabaseErrorCode;
import com.nexora.database.domain.model.ConnectionStatus;
import com.nexora.database.domain.model.DatabaseAccessSpec;
import com.nexora.database.domain.model.DatabaseConnection;
import com.nexora.database.domain.model.DatabaseCredential;
import com.nexora.database.domain.model.QueryHistoryEntry;
import com.nexora.database.domain.model.QueryOutcome;
import com.nexora.database.domain.model.SqlText;
import com.nexora.database.domain.port.DatabaseAccessPort;
import com.nexora.database.domain.repository.DatabaseConnectionRepository;
import com.nexora.database.domain.repository.DatabaseCredentialRepository;
import com.nexora.database.domain.repository.QueryHistoryRepository;
import com.nexora.database.domain.service.ReadOnlySqlValidator;
import com.nexora.database.infrastructure.DatabaseSettings;
import com.nexora.iam.api.IamQueryFacade;
import com.nexora.iam.api.UserSnapshot;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 只读查询执行的<strong>唯一编排点</strong>（{@code 01} D101 —— 本模块最核心的服务）。
 *
 * <h2>⚠️⚠️ 「校验了什么就执行什么」是一条<u>流程纪律</u>，只能靠单一入口保证</h2>
 * <pre>
 * POST /database/query
 *   ① ReadOnlySqlValidator.validate(sql)      ← 拒绝 → REJECTED 历史 + 被拒审计（不碰目标库）
 *   ② 归属与状态检查（属于本租户 && ENABLED）
 *   ③ 解密凭据 → 打开连接（JdbcDatabaseAccessAdapter）→ 初始化包（会话只读）
 *   ④ Statement 限额（setMaxRows / setQueryTimeout）→ 执行（流式）
 *   ⑤ 结果装配（字节帽 / 行数帽 → QueryOutcome）
 *   ⑥ 审计 + 历史落库（**含被拒与超时的记录**）
 *   ⑦ 返回信封（含 truncated / 分类错误）
 * </pre>
 *
 * <h2>⚠️ 为什么「被拒也记历史」（{@code 01} D101）</h2>
 * <p>「谁在什么时候试图执行什么」是安全信息，比「成功过什么」更值得留痕。
 * 但审计（M05）只记「尝试执行被拒」这一条，<strong>不记 SQL 原文</strong>（D110）。
 *
 * <h2>⚠️ 函数调用（{@code pg_sleep} / {@code nextval} / 未知函数）被检查器<u>刻意放行</u></h2>
 * <p>它们是<strong>第三层防线（会话只读）</strong>的落点：{@code nextval} 被服务器硬拒（E2 实测），
 * {@code pg_sleep} 被超时层中止。本服务不做检查器之外的第二套判定。
 */
@Component("queryExecutionService")
public class QueryExecutionService {

    private static final Logger log = LoggerFactory.getLogger(QueryExecutionService.class);

    private final DatabaseConnectionRepository connectionRepository;

    private final DatabaseCredentialRepository credentialRepository;

    private final QueryHistoryRepository historyRepository;

    private final DatabaseAccessPort accessPort;

    private final DatabaseWriteSupport writeSupport;

    private final DatabaseSettings settings;

    private final SecretCipher secretCipher;

    private final CurrentOperatorResolver operatorResolver;

    private final ObjectProvider<IamQueryFacade> iamQueryFacadeProvider;

    /**
     * 构造。
     *
     * @param connectionRepository    连接仓储（归属校验）
     * @param credentialRepository    凭据仓储（解密来源）
     * @param historyRepository       历史仓储（含被拒/超时/失败记录）
     * @param accessPort              数据库访问端口（唯一的出站通道）
     * @param writeSupport            写支持（审计）
     * @param settings                §62 限额配置（租户级）
     * @param secretCipher            平台唯一加解密 bean
     * @param operatorResolver        当前操作人解析器（Core —— 身份来自会话）
     * @param iamQueryFacadeProvider  M03 查询门面（历史行的 username **快照**；缺失降级）
     */
    public QueryExecutionService(
            DatabaseConnectionRepository connectionRepository,
            DatabaseCredentialRepository credentialRepository,
            QueryHistoryRepository historyRepository,
            DatabaseAccessPort accessPort,
            DatabaseWriteSupport writeSupport,
            DatabaseSettings settings,
            SecretCipher secretCipher,
            CurrentOperatorResolver operatorResolver,
            ObjectProvider<IamQueryFacade> iamQueryFacadeProvider) {
        this.connectionRepository = connectionRepository;
        this.credentialRepository = credentialRepository;
        this.historyRepository = historyRepository;
        this.accessPort = accessPort;
        this.writeSupport = writeSupport;
        this.settings = settings;
        this.secretCipher = secretCipher;
        this.operatorResolver = operatorResolver;
        this.iamQueryFacadeProvider = iamQueryFacadeProvider;
    }

    /**
     * 执行一条只读 SQL（{@code 04} 端点 10）。
     *
     * @param tenantId 租户
     * @param command  命令（connectionId + SQL）
     * @param now      当前时刻
     * @return 执行结果（历史 id + 结果信封）
     * @throws NexoraException 400（SQL 被拒/超长/缺参）/ 404（连接不存在）/ 409（停用）/
     *                         502（连不上或执行失败）/ 504（超时）
     */
    public QueryResult execute(long tenantId, ExecuteQueryCommand command, Instant now) {
        return execute(tenantId, command, now, null);
    }

    /**
     * 执行一条只读 SQL（带<strong>请求上限</strong>的入口 —— api 门面 D112 复用同一条链）。
     *
     * <p>⚠️ {@code requestedMaxRows} 只是「调用方请求的上限」——最终行数帽 =
     * <strong>min(请求值, 该租户配置的帽)</strong>：调用方<strong>给不了「超过租户帽」</strong>
     * （夹紧在本方法内完成，与 Web 路径同一实现——不出现第二套限额规则）。
     *
     * @param tenantId         租户
     * @param command          命令
     * @param now              当前时刻
     * @param requestedMaxRows 请求的行数上限（可空 = 用租户帽；给大了夹到租户帽）
     * @return 执行结果
     */
    public QueryResult execute(
            long tenantId, ExecuteQueryCommand command, Instant now, Integer requestedMaxRows) {
        // ── ① 形状与检查器（不碰目标库；拒绝也记历史）──
        if (command.connectionId() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "必须指定连接（connectionId）");
        }
        String rawSql = command.sql();
        if (rawSql == null || rawSql.isBlank()) {
            throw new NexoraException(DatabaseErrorCode.DATABASE_SQL_NOT_ALLOWED, "SQL 不能为空");
        }
        // 值对象校验（超 64 KB → 400 DATABASE_SQL_TOO_LARGE —— 与库层 octet_length 同一把尺）
        SqlText sqlText = new SqlText(rawSql);
        Optional<ReadOnlySqlValidator.Violation> violation = ReadOnlySqlValidator.validate(rawSql);

        DatabaseConnection connection =
                connectionRepository.findById(tenantId, command.connectionId()).orElse(null);
        if (violation.isPresent()) {
            // ⚠️ 被拒 → REJECTED 历史 + 被拒审计（**不碰目标库**）。
            //    连接行不存在/跨租户 → 无宿主可挂（连名字快照都没有），只回 400。
            if (connection != null) {
                recordRejected(tenantId, connection, sqlText, violation.get(), now);
            }
            throw new NexoraException(
                    DatabaseErrorCode.DATABASE_SQL_NOT_ALLOWED,
                    "SQL 被只读检查器拒绝（" + violation.get().display() + "）");
        }
        if (connection == null) {
            throw new NexoraException(
                    DatabaseErrorCode.DATABASE_CONNECTION_NOT_FOUND,
                    "数据库连接不存在：" + command.connectionId());
        }
        if (connection.status() != ConnectionStatus.ENABLED) {
            throw new NexoraException(
                    DatabaseErrorCode.DATABASE_CONNECTION_DISABLED,
                    "连接已停用，先启用再执行：「" + connection.name().value() + "」");
        }

        // ── ② 操作者（历史行的 userId + username 快照）──
        Actor actor = resolveActor(tenantId);

        // ── ③ 解密 → 访问规格（明文生命周期最短 —— 01 D107）──
        DatabaseCredential credential = credentialRepository
                .findByConnectionId(tenantId, connection.id())
                .orElseThrow(() -> new IllegalStateException(
                        "连接 " + connection.id() + " 缺少凭据行（1:1 引用被破坏）"));
        DatabaseAccessSpec spec = new DatabaseAccessSpec(
                connection.kind(),
                connection.host(),
                connection.port(),
                connection.databaseName(),
                connection.params(),
                credential.username().value(),
                secretCipher.decrypt(credential.encryptedSecret()));

        // ── ④⑤ 执行（限额在端口内落地：setMaxRows / setQueryTimeout / 字节帽）──
        int maxRows = effectiveMaxRows(tenantId, requestedMaxRows);
        int timeoutSeconds = settings.timeoutSeconds(tenantId);
        long maxResultBytes = settings.maxResultMb(tenantId) * 1024L * 1024L;
        long startNanos = System.nanoTime();
        QueryOutcome outcome;
        try {
            outcome = accessPort.executeQuery(spec, rawSql, maxRows, timeoutSeconds, maxResultBytes);
        } catch (NexoraException ex) {
            // ── ⑥ 失败/超时也落历史（D101）；审计只有成功与被拒两条（D110）──
            long elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000L;
            recordFailure(tenantId, connection, sqlText, actor, ex, elapsedMillis, now);
            throw ex;
        }

        // ── ⑥ 成功历史 + 成功审计（detail 不含 SQL 原文）──
        QueryHistoryEntry entry = outcome.truncated()
                ? QueryHistoryEntry.truncated(
                        tenantId, connection.id(), connection.name().value(), actor.userId(),
                        actor.username(), databaseNameOf(connection), sqlText,
                        outcome.rowCount(), outcome.elapsedMillis(), now)
                : QueryHistoryEntry.succeeded(
                        tenantId, connection.id(), connection.name().value(), actor.userId(),
                        actor.username(), databaseNameOf(connection), sqlText,
                        outcome.rowCount(), outcome.elapsedMillis(), now);
        QueryHistoryEntry saved = historyRepository.append(entry);
        writeSupport.audit(connection.id(), "database.query.execute", true,
                "执行只读查询（连接「" + connection.name().value() + "」"
                        + "，目标库 " + databaseNameOf(connection) + "，返回 " + outcome.rowCount()
                        + " 行，耗时 " + outcome.elapsedMillis() + "ms"
                        + (outcome.truncated() ? "，已截断" : "") + "）");
        return new QueryResult(saved.id(), outcome);
    }

    // ────────────────────────── 内部 ──────────────────────────

    /**
     * 有效行数帽 = min(请求值, 租户帽)。
     *
     * <p>⚠️ 夹紧（不是 400）：这是<strong>资源边界</strong>类参数（{@code MEMORY.md} 的判据
     * 「用户可控的错 → 拒绝；资源边界 → 夹紧」——调用方要「多一点」不是错误请求）。
     *
     * @param tenantId         租户
     * @param requestedMaxRows 请求值（可空 = 租户帽）
     * @return 有效帽（≥ 1）
     */
    private int effectiveMaxRows(long tenantId, Integer requestedMaxRows) {
        int tenantCap = settings.maxRows(tenantId);
        if (requestedMaxRows == null) {
            return tenantCap;
        }
        return Math.max(1, Math.min(requestedMaxRows, tenantCap));
    }

    /**
     * 记一条「被检查器拒绝」的历史 + 审计。
     *
     * @param tenantId   租户
     * @param connection 连接（快照来源）
     * @param sqlText    SQL 原文（历史里完整保存 —— 产品选择 D9）
     * @param violation  命中的违规
     * @param now        当前时刻
     */
    private void recordRejected(
            long tenantId,
            DatabaseConnection connection,
            SqlText sqlText,
            ReadOnlySqlValidator.Violation violation,
            Instant now) {
        Actor actor = resolveActor(tenantId);
        QueryHistoryEntry entry = QueryHistoryEntry.rejected(
                tenantId, connection.id(), connection.name().value(), actor.userId(),
                actor.username(), databaseNameOf(connection), sqlText,
                violation.rule(), now);
        historyRepository.append(entry);
        writeSupport.audit(connection.id(), "database.query.rejected", true,
                "尝试执行被拒（连接「" + connection.name().value() + "」，命中规则 "
                        + violation.rule() + "：" + violation.detail() + "）");
    }

    /**
     * 记一条失败/超时历史（无审计 —— D110 只有成功与被拒两条）。
     *
     * <p>⚠️ 连接阶段失败（认证/网络/库不存在）与执行阶段失败**都记** ——
     * 「谁在什么时候试图执行什么」不区分失败发生在哪一步。
     *
     * @param tenantId      租户
     * @param connection    连接（快照来源）
     * @param sqlText       SQL 原文
     * @param actor         操作者
     * @param ex            端口抛出的分类异常
     * @param elapsedMillis 耗时（从执行前开始计）
     * @param now           当前时刻
     */
    private void recordFailure(
            long tenantId,
            DatabaseConnection connection,
            SqlText sqlText,
            Actor actor,
            NexoraException ex,
            long elapsedMillis,
            Instant now) {
        boolean timeout = ex.getErrorCode() == DatabaseErrorCode.DATABASE_QUERY_TIMEOUT;
        QueryHistoryEntry entry = timeout
                ? QueryHistoryEntry.timeout(
                        tenantId, connection.id(), connection.name().value(), actor.userId(),
                        actor.username(), databaseNameOf(connection), sqlText, elapsedMillis, now)
                : QueryHistoryEntry.failed(
                        tenantId, connection.id(), connection.name().value(), actor.userId(),
                        actor.username(), databaseNameOf(connection), sqlText, elapsedMillis, now);
        historyRepository.append(entry);
    }

    /**
     * 解析操作者（历史行的 userId + username 快照）。
     *
     * <p>⚠️ 快照降级：M03 不可用 / 用户查不到 → 用登录 id 的字符串形态
     * （那正是 {@code operatorResolver.resolve()} 的语义）—— 历史行不因
     * 「用户名查不到」而写不进去；<strong>userId 的类型正确性</strong>不容降级（缺 → 401）。
     *
     * @param tenantId 租户
     * @return 操作者
     */
    private Actor resolveActor(long tenantId) {
        long userId = operatorResolver
                .userId()
                .orElseThrow(() -> new NexoraException(
                        ErrorCode.UNAUTHORIZED, "未登录或登录已失效，无法记录执行者"));
        String username = String.valueOf(userId);
        IamQueryFacade facade = iamQueryFacadeProvider.getIfAvailable();
        if (facade != null) {
            username = facade.findUser(tenantId, userId)
                    .map(UserSnapshot::username)
                    .orElse(username);
        } else {
            log.warn("M03 模块不可用，历史行的 username 快照降级为 id 形态（租户 {}，用户 {}）",
                    tenantId, userId);
        }
        return new Actor(userId, username);
    }

    /**
     * 快照目标库名（可空）。
     *
     * @param connection 连接
     * @return 库名；未指定时为空
     */
    private static String databaseNameOf(DatabaseConnection connection) {
        return connection.databaseName() == null ? null : connection.databaseName().value();
    }

    /**
     * 执行结果（{@code 04} §3.6 的信封来源）。
     *
     * @param historyId 本次执行的历史行 id（前端「这次执行 ⇒ 历史行」跳转）
     * @param outcome   结果（列 + string 化行 + 截断位 + 耗时）
     */
    public record QueryResult(long historyId, QueryOutcome outcome) {
    }

    /**
     * 操作者（userId + username 快照）。
     *
     * @param userId   账号 id（类型正确 —— 过滤/记录都用它）
     * @param username 账号名快照（用户改名不影响旧史）
     */
    private record Actor(long userId, String username) {
    }
}
