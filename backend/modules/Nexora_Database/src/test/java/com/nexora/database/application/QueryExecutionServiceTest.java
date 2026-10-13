package com.nexora.database.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.secret.SecretCipher;
import com.nexora.database.application.command.ExecuteQueryCommand;
import com.nexora.database.domain.DatabaseErrorCode;
import com.nexora.database.domain.model.ColumnKind;
import com.nexora.database.domain.model.ColumnMeta;
import com.nexora.database.domain.model.ConnectionName;
import com.nexora.database.domain.model.ConnectionParams;
import com.nexora.database.domain.model.ConnectionStatus;
import com.nexora.database.domain.model.CredentialUsername;
import com.nexora.database.domain.model.DatabaseConnection;
import com.nexora.database.domain.model.DatabaseCredential;
import com.nexora.database.domain.model.DatabaseKind;
import com.nexora.database.domain.model.DatabaseName;
import com.nexora.database.domain.model.HostName;
import com.nexora.database.domain.model.PortNumber;
import com.nexora.database.domain.model.QueryHistoryEntry;
import com.nexora.database.domain.model.QueryHistoryStatus;
import com.nexora.database.domain.model.QueryOutcome;
import com.nexora.database.domain.port.DatabaseAccessPort;
import com.nexora.database.domain.repository.DatabaseConnectionRepository;
import com.nexora.database.domain.repository.DatabaseCredentialRepository;
import com.nexora.database.domain.repository.QueryHistoryRepository;
import com.nexora.database.infrastructure.DatabaseSettings;
import com.nexora.iam.api.IamQueryFacade;
import com.nexora.iam.api.UserSnapshot;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.beans.factory.ObjectProvider;

/**
 * {@link QueryExecutionService} 的用例（{@code 09-test-plan} 用例 957–958 的单元层落点）。
 *
 * <h2>⚠️ 本类钉住五条「流程纪律」（D101 的编排顺序）</h2>
 * <ol>
 *   <li><strong>被拒 → 不碰目标库</strong>（{@code verify(accessPort, never())}）但
 *       <strong>记 REJECTED 历史 + 被拒审计</strong>；</li>
 *   <li><strong>被拒 + 连接不存在 → 只回 400 不写历史</strong>（无宿主可挂）；</li>
 *   <li><strong>停用连接 409 且零副作用</strong>（无历史、无审计、无执行）；</li>
 *   <li><strong>超时/失败分类进历史</strong>（TIMEOUT / FAILED），且<strong>不写审计</strong>
 *       （D110 只有成功与被拒两条）；</li>
 *   <li><strong>审计 detail 不含 SQL 原文</strong>（D110 红线 —— 只写连接名/库名/行数/耗时）。</li>
 * </ol>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("M17 查询执行服务（QueryExecutionService）")
class QueryExecutionServiceTest {

    private static final long TENANT = 1L;

    private static final long CONNECTION_ID = 7L;

    private static final long USER_ID = 9L;

    private static final Instant NOW = Instant.parse("2026-10-13T02:00:00Z");

    @Mock
    private DatabaseConnectionRepository connectionRepository;

    @Mock
    private DatabaseCredentialRepository credentialRepository;

    @Mock
    private QueryHistoryRepository historyRepository;

    @Mock
    private DatabaseAccessPort accessPort;

    @Mock
    private DatabaseWriteSupport writeSupport;

    @Mock
    private DatabaseSettings settings;

    @Mock
    private SecretCipher secretCipher;

    @Mock
    private CurrentOperatorResolver operatorResolver;

    @Mock
    private ObjectProvider<IamQueryFacade> iamQueryFacadeProvider;

    private QueryExecutionService service;

    @BeforeEach
    void setUp() {
        service = new QueryExecutionService(
                connectionRepository, credentialRepository, historyRepository, accessPort,
                writeSupport, settings, secretCipher, operatorResolver, iamQueryFacadeProvider);
        // 共通桩（lenient —— 不是每个用例都走到这些路径）
        lenient().when(operatorResolver.userId()).thenReturn(OptionalLong.of(USER_ID));
        lenient().when(iamQueryFacadeProvider.getIfAvailable()).thenReturn(null);
        lenient().when(secretCipher.decrypt(anyString())).thenReturn("plain-secret");
        lenient().when(settings.maxRows(TENANT)).thenReturn(10_000);
        lenient().when(settings.timeoutSeconds(TENANT)).thenReturn(10);
        lenient().when(settings.maxResultMb(TENANT)).thenReturn(20);
        lenient().when(credentialRepository.findByConnectionId(TENANT, CONNECTION_ID))
                .thenReturn(Optional.of(credential()));
        lenient().when(historyRepository.append(any(QueryHistoryEntry.class)))
                .thenAnswer(invocation -> {
                    QueryHistoryEntry appended = invocation.getArgument(0);
                    return QueryHistoryEntry.restore(
                            appended.id() == null ? 556L : appended.id(),
                            appended.tenantId(), appended.connectionId(),
                            appended.connectionNameSnapshot(), appended.userId(),
                            appended.usernameSnapshot(), appended.databaseNameSnapshot(),
                            appended.sqlText().value(), appended.status().name(),
                            appended.violationRule(), appended.rowCount(),
                            appended.elapsedMillis(), appended.createdAt());
                });
    }

    @Test
    @DisplayName("957a 被检查器拒绝 → REJECTED 历史 + 被拒审计 + **不碰目标库**（400）")
    void rejectedRecordsHistoryWithoutTouchingTarget() {
        when(connectionRepository.findById(TENANT, CONNECTION_ID)).thenReturn(Optional.of(connection(ConnectionStatus.ENABLED)));

        assertThatThrownBy(() -> service.execute(TENANT, new ExecuteQueryCommand(CONNECTION_ID, "DROP TABLE t"), NOW))
                .isInstanceOf(NexoraException.class)
                .extracting(ex -> ((NexoraException) ex).getErrorCode())
                .isEqualTo(DatabaseErrorCode.DATABASE_SQL_NOT_ALLOWED);

        ArgumentCaptor<QueryHistoryEntry> entryCaptor = ArgumentCaptor.forClass(QueryHistoryEntry.class);
        verify(historyRepository).append(entryCaptor.capture());
        assertThat(entryCaptor.getValue().status()).isEqualTo(QueryHistoryStatus.REJECTED);
        assertThat(entryCaptor.getValue().violationRule()).isNotBlank();
        verify(accessPort, never()).executeQuery(any(), anyString(), anyInt(), anyInt(), anyLong());
        verify(writeSupport).audit(eq(CONNECTION_ID), eq("database.query.rejected"), eq(true), anyString());
    }

    @Test
    @DisplayName("957b 被拒 + 连接不存在 → 只回 400（无宿主可挂，**不写历史**）")
    void rejectedWithoutConnectionRecordsNothing() {
        when(connectionRepository.findById(TENANT, CONNECTION_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.execute(TENANT, new ExecuteQueryCommand(CONNECTION_ID, "DROP TABLE t"), NOW))
                .isInstanceOf(NexoraException.class);
        verify(historyRepository, never()).append(any(QueryHistoryEntry.class));
    }

    @Test
    @DisplayName("合法 SQL + 连接不存在 → 404（不泄露存在性）")
    void missingConnectionIsNotFound() {
        when(connectionRepository.findById(TENANT, CONNECTION_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.execute(TENANT, new ExecuteQueryCommand(CONNECTION_ID, "SELECT 1"), NOW))
                .isInstanceOf(NexoraException.class)
                .extracting(ex -> ((NexoraException) ex).getErrorCode())
                .isEqualTo(DatabaseErrorCode.DATABASE_CONNECTION_NOT_FOUND);
    }

    @Test
    @DisplayName("停用连接 → 409 且零副作用（无执行/无历史/无审计）")
    void disabledConnectionIsRejectedWithoutSideEffects() {
        when(connectionRepository.findById(TENANT, CONNECTION_ID)).thenReturn(Optional.of(connection(ConnectionStatus.DISABLED)));

        assertThatThrownBy(() -> service.execute(TENANT, new ExecuteQueryCommand(CONNECTION_ID, "SELECT 1"), NOW))
                .isInstanceOf(NexoraException.class)
                .extracting(ex -> ((NexoraException) ex).getErrorCode())
                .isEqualTo(DatabaseErrorCode.DATABASE_CONNECTION_DISABLED);
        verify(accessPort, never()).executeQuery(any(), anyString(), anyInt(), anyInt(), anyLong());
        verify(historyRepository, never()).append(any(QueryHistoryEntry.class));
        verify(writeSupport, never()).audit(anyLong(), anyString(), anyBoolean(), anyString());
    }

    @Test
    @DisplayName("执行成功 → SUCCEEDED 历史 + 成功审计（detail **不含 SQL 原文**）+ historyId 返回")
    void successRecordsHistoryAndAuditsWithoutSql() {
        when(connectionRepository.findById(TENANT, CONNECTION_ID)).thenReturn(Optional.of(connection(ConnectionStatus.ENABLED)));
        when(accessPort.executeQuery(any(), eq("SELECT id FROM demo_user"), eq(10_000), eq(10), anyLong()))
                .thenReturn(new QueryOutcome(
                        List.of(new ColumnMeta("id", "int4", ColumnKind.NUMBER)),
                        List.of(List.of("101")), 1, false, 12));

        QueryExecutionService.QueryResult result =
                service.execute(TENANT, new ExecuteQueryCommand(CONNECTION_ID, "SELECT id FROM demo_user"), NOW);

        assertThat(result.historyId()).isEqualTo(556L);
        assertThat(result.outcome().rowCount()).isEqualTo(1);
        ArgumentCaptor<QueryHistoryEntry> entryCaptor = ArgumentCaptor.forClass(QueryHistoryEntry.class);
        verify(historyRepository).append(entryCaptor.capture());
        assertThat(entryCaptor.getValue().status()).isEqualTo(QueryHistoryStatus.SUCCEEDED);
        ArgumentCaptor<String> detailCaptor = ArgumentCaptor.forClass(String.class);
        verify(writeSupport).audit(eq(CONNECTION_ID), eq("database.query.execute"), eq(true), detailCaptor.capture());
        assertThat(detailCaptor.getValue())
                .as("审计 detail 绝不写 SQL 原文（D110）")
                .doesNotContain("SELECT");
    }

    @Test
    @DisplayName("截断 → TRUNCATED 历史（**不是错误**，D6）")
    void truncatedRecordsTruncatedStatus() {
        when(connectionRepository.findById(TENANT, CONNECTION_ID)).thenReturn(Optional.of(connection(ConnectionStatus.ENABLED)));
        when(accessPort.executeQuery(any(), anyString(), anyInt(), anyInt(), anyLong()))
                .thenReturn(new QueryOutcome(List.of(), List.of(), 10_000, true, 30));

        service.execute(TENANT, new ExecuteQueryCommand(CONNECTION_ID, "SELECT * FROM big_table"), NOW);

        ArgumentCaptor<QueryHistoryEntry> entryCaptor = ArgumentCaptor.forClass(QueryHistoryEntry.class);
        verify(historyRepository).append(entryCaptor.capture());
        assertThat(entryCaptor.getValue().status()).isEqualTo(QueryHistoryStatus.TRUNCATED);
    }

    @Test
    @DisplayName("超时 → TIMEOUT 历史 + **不写审计**（D110 只有成功与被拒）")
    void timeoutRecordsTimeoutHistoryWithoutAudit() {
        when(connectionRepository.findById(TENANT, CONNECTION_ID)).thenReturn(Optional.of(connection(ConnectionStatus.ENABLED)));
        when(accessPort.executeQuery(any(), anyString(), anyInt(), anyInt(), anyLong()))
                .thenThrow(new NexoraException(DatabaseErrorCode.DATABASE_QUERY_TIMEOUT, "查询超时"));

        assertThatThrownBy(() -> service.execute(TENANT, new ExecuteQueryCommand(CONNECTION_ID, "SELECT pg_sleep(100)"), NOW))
                .isInstanceOf(NexoraException.class)
                .extracting(ex -> ((NexoraException) ex).getErrorCode())
                .isEqualTo(DatabaseErrorCode.DATABASE_QUERY_TIMEOUT);
        ArgumentCaptor<QueryHistoryEntry> entryCaptor = ArgumentCaptor.forClass(QueryHistoryEntry.class);
        verify(historyRepository).append(entryCaptor.capture());
        assertThat(entryCaptor.getValue().status()).isEqualTo(QueryHistoryStatus.TIMEOUT);
        verify(writeSupport, never()).audit(anyLong(), anyString(), anyBoolean(), anyString());
    }

    @Test
    @DisplayName("连接阶段失败 → FAILED 历史（try 里发生的一切失败都留痕）")
    void connectFailureRecordsFailedHistory() {
        when(connectionRepository.findById(TENANT, CONNECTION_ID)).thenReturn(Optional.of(connection(ConnectionStatus.ENABLED)));
        when(accessPort.executeQuery(any(), anyString(), anyInt(), anyInt(), anyLong()))
                .thenThrow(new NexoraException(DatabaseErrorCode.DATABASE_CONNECT_FAILED, "连不上"));

        assertThatThrownBy(() -> service.execute(TENANT, new ExecuteQueryCommand(CONNECTION_ID, "SELECT 1"), NOW))
                .isInstanceOf(NexoraException.class)
                .extracting(ex -> ((NexoraException) ex).getErrorCode())
                .isEqualTo(DatabaseErrorCode.DATABASE_CONNECT_FAILED);
        ArgumentCaptor<QueryHistoryEntry> entryCaptor = ArgumentCaptor.forClass(QueryHistoryEntry.class);
        verify(historyRepository).append(entryCaptor.capture());
        assertThat(entryCaptor.getValue().status()).isEqualTo(QueryHistoryStatus.FAILED);
    }

    @Test
    @DisplayName("username 快照：IAM 可用时取登录名（alice），不是 id 形态")
    void usernameSnapshotResolvedFromIam() {
        when(connectionRepository.findById(TENANT, CONNECTION_ID)).thenReturn(Optional.of(connection(ConnectionStatus.ENABLED)));
        IamQueryFacade facade = org.mockito.Mockito.mock(IamQueryFacade.class);
        when(facade.findUser(TENANT, USER_ID)).thenReturn(Optional.of(new UserSnapshot(
                USER_ID, TENANT, "alice", "爱丽丝", null, null, "ACTIVE", true, null)));
        when(iamQueryFacadeProvider.getIfAvailable()).thenReturn(facade);
        when(accessPort.executeQuery(any(), anyString(), anyInt(), anyInt(), anyLong()))
                .thenReturn(new QueryOutcome(List.of(), List.of(), 0, false, 1));

        service.execute(TENANT, new ExecuteQueryCommand(CONNECTION_ID, "SELECT 1"), NOW);

        ArgumentCaptor<QueryHistoryEntry> entryCaptor = ArgumentCaptor.forClass(QueryHistoryEntry.class);
        verify(historyRepository).append(entryCaptor.capture());
        assertThat(entryCaptor.getValue().usernameSnapshot()).isEqualTo("alice");
    }

    @Test
    @DisplayName("IAM 不可用 → username 快照降级为 id 形态（历史不因用户名查不到而写不进去）")
    void usernameSnapshotDegradesToIdForm() {
        when(connectionRepository.findById(TENANT, CONNECTION_ID)).thenReturn(Optional.of(connection(ConnectionStatus.ENABLED)));
        when(accessPort.executeQuery(any(), anyString(), anyInt(), anyInt(), anyLong()))
                .thenReturn(new QueryOutcome(List.of(), List.of(), 0, false, 1));

        service.execute(TENANT, new ExecuteQueryCommand(CONNECTION_ID, "SELECT 1"), NOW);

        ArgumentCaptor<QueryHistoryEntry> entryCaptor = ArgumentCaptor.forClass(QueryHistoryEntry.class);
        verify(historyRepository).append(entryCaptor.capture());
        assertThat(entryCaptor.getValue().usernameSnapshot()).isEqualTo("9");
    }

    // ────────────────────────── 夹具 ──────────────────────────

    /**
     * 连接夹具。
     *
     * @param status 状态
     * @return 连接
     */
    private static DatabaseConnection connection(ConnectionStatus status) {
        return DatabaseConnection.restore(
                7L, QueryExecutionServiceTest.TENANT, new ConnectionName("主库"), DatabaseKind.POSTGRESQL,
                new HostName("db.example.com"), new PortNumber(5432), new DatabaseName("shop"),
                ConnectionParams.empty(), null, 9L, status, 0L, NOW, "tester", NOW, "tester", null);
    }

    /**
     * 凭据夹具。
     *
     * @return 凭据
     */
    private static DatabaseCredential credential() {
        return DatabaseCredential.restore(
                9L, TENANT, CONNECTION_ID, new CredentialUsername("nexora_ro"),
                "v1:QUJD", "v1", 0, 0L, NOW, "tester", NOW, "tester", null);
    }
}
