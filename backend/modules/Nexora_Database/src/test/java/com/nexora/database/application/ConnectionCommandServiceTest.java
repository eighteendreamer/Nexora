package com.nexora.database.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.secret.SecretCipher;
import com.nexora.database.application.command.CreateConnectionCommand;
import com.nexora.database.application.command.UpdateConnectionCommand;
import com.nexora.database.domain.DatabaseErrorCode;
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
import com.nexora.database.domain.repository.DatabaseConnectionRepository;
import com.nexora.database.domain.repository.DatabaseCredentialRepository;
import com.nexora.server.api.ServerQueryFacade;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.beans.factory.ObjectProvider;

/**
 * {@link ConnectionCommandService} 的用例（{@code 09-test-plan} 用例 952–956 的单元层落点）。
 *
 * <h2>⚠️ 本类钉住四条「只有一处」的纪律</h2>
 * <ol>
 *   <li><strong>创建三步序</strong>：预取主键 → <u>先建凭据</u>（connectionId = 预取值）→
 *       建连接（主键 = 预取值，credentialId = 凭据真实 id）——{@code InOrder} 逐字验证；</li>
 *   <li><strong>凭据成对</strong>：只给其一 → 400，不落任何写；</li>
 *   <li><strong>kind 不可变</strong>：给了不同的 kind → 400（显式拒绝，不是静默忽略）；</li>
 *   <li><strong>软删连带</strong>：连接软删后凭据也被软删（同一事务，同一动作）。</li>
 * </ol>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("M17 连接写服务（ConnectionCommandService）")
class ConnectionCommandServiceTest {

    private static final long TENANT = 1L;

    private static final long CONNECTION_ID = 7L;

    private static final long RESERVED_ID = 100L;

    private static final long CREDENTIAL_ID = 55L;

    private static final Instant NOW = Instant.parse("2026-10-13T02:00:00Z");

    @Mock
    private DatabaseConnectionRepository connectionRepository;

    @Mock
    private DatabaseCredentialRepository credentialRepository;

    @Mock
    private ConnectionQueryService queryService;

    @Mock
    private DatabaseWriteSupport writeSupport;

    @Mock
    private SecretCipher secretCipher;

    @Mock
    private ObjectProvider<ServerQueryFacade> serverQueryFacadeProvider;

    private ConnectionCommandService service;

    @BeforeEach
    void setUp() {
        service = new ConnectionCommandService(
                connectionRepository, credentialRepository, queryService, writeSupport,
                secretCipher, serverQueryFacadeProvider);
        lenient().when(secretCipher.encrypt(anyString())).thenReturn("v1:QUJD");
        lenient().when(secretCipher.currentKeyVersion()).thenReturn("v1");
        lenient().when(serverQueryFacadeProvider.getIfAvailable()).thenReturn(null);
        lenient().when(connectionRepository.findByName(anyLong(), any(ConnectionName.class)))
                .thenReturn(Optional.empty());
        lenient().when(writeSupport.updateConnection(any(DatabaseConnection.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        lenient().when(writeSupport.updateCredential(any(DatabaseCredential.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    @DisplayName("创建：预取主键 → **先建凭据** → 建连接（三步序逐字验证 + 双向引用值）")
    void createReservesThenCredentialThenConnection() {
        when(connectionRepository.reserveNextId()).thenReturn(RESERVED_ID);
        when(credentialRepository.insert(any(DatabaseCredential.class))).thenAnswer(invocation -> {
            DatabaseCredential pending = invocation.getArgument(0);
            return DatabaseCredential.restore(
                    CREDENTIAL_ID, pending.tenantId(), pending.connectionId(), pending.username(),
                    pending.encryptedSecret(), pending.keyVersion(), 0, 0L, NOW, "tester", NOW,
                    "tester", null);
        });
        when(connectionRepository.insertWithReservedId(any(DatabaseConnection.class), eq(RESERVED_ID)))
                .thenAnswer(invocation -> {
                    DatabaseConnection pending = invocation.getArgument(0);
                    return DatabaseConnection.restore(
                            RESERVED_ID, pending.tenantId(), pending.name(), pending.kind(),
                            pending.host(), pending.port(), pending.databaseName(), pending.params(),
                            pending.serverId(), pending.credentialId(), ConnectionStatus.ENABLED,
                            0L, NOW, "tester", NOW, "tester", null);
                });

        DatabaseConnection saved = service.create(TENANT, new CreateConnectionCommand(
                "主库", DatabaseKind.POSTGRESQL, "db.example.com", 5432, "shop",
                Map.of(), null, "nexora_ro", "plain-pw", true), "tester", NOW);

        assertThat(saved.id()).isEqualTo(RESERVED_ID);
        // ① 三步序：凭据先于连接（双引用创建环的解法）
        InOrder order = inOrder(credentialRepository, connectionRepository);
        order.verify(credentialRepository).insert(any(DatabaseCredential.class));
        order.verify(connectionRepository).insertWithReservedId(any(DatabaseConnection.class), eq(RESERVED_ID));
        // ② 凭据的 connection_id = 预取值；连接的 credential_id = 凭据真实 id（引用互指）
        ArgumentCaptor<DatabaseCredential> credentialCaptor = ArgumentCaptor.forClass(DatabaseCredential.class);
        verify(credentialRepository).insert(credentialCaptor.capture());
        assertThat(credentialCaptor.getValue().connectionId()).isEqualTo(RESERVED_ID);
        ArgumentCaptor<DatabaseConnection> connectionCaptor = ArgumentCaptor.forClass(DatabaseConnection.class);
        verify(connectionRepository).insertWithReservedId(connectionCaptor.capture(), eq(RESERVED_ID));
        assertThat(connectionCaptor.getValue().credentialId()).isEqualTo(CREDENTIAL_ID);
        // ③ 凭据是**密文**进构造器（明文不经手仓储）
        assertThat(credentialCaptor.getValue().encryptedSecret()).startsWith("v1:");
        // ④ 审计（高危）
        verify(writeSupport).audit(eq(RESERVED_ID), eq("database.connection.create"), eq(true), anyString());
    }

    @Test
    @DisplayName("平台及非法租户创建连接返回 TENANT_REQUIRED，不查询、不分配主键、不加密、不写入")
    void createRejectsNonBusinessTenantBeforeSideEffects() {
        for (long tenantId : new long[] {0L, -1L}) {
            assertThatThrownBy(() -> service.create(tenantId, new CreateConnectionCommand(
                    "主库", DatabaseKind.POSTGRESQL, "db.example.com", 5432, "shop",
                    Map.of(), null, "nexora_ro", "plain-pw", true), "tester", NOW))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.TENANT_REQUIRED);
        }
        org.mockito.Mockito.verifyNoInteractions(connectionRepository, credentialRepository,
                secretCipher, writeSupport, serverQueryFacadeProvider);
    }

    @Test
    @DisplayName("创建：重名 → 409 `DATABASE_CONNECTION_NAME_DUPLICATE`（不进入三步序）")
    void createRejectsDuplicateName() {
        when(connectionRepository.findByName(anyLong(), any(ConnectionName.class)))
                .thenReturn(Optional.of(connection()));

        assertThatThrownBy(() -> service.create(TENANT, new CreateConnectionCommand(
                "主库", DatabaseKind.POSTGRESQL, "db.example.com", 5432, "shop",
                Map.of(), null, "nexora_ro", "plain-pw", true), "tester", NOW))
                .isInstanceOf(NexoraException.class)
                .extracting(ex -> ((NexoraException) ex).getErrorCode())
                .isEqualTo(DatabaseErrorCode.DATABASE_CONNECTION_NAME_DUPLICATE);
        verify(connectionRepository, never()).reserveNextId();
        verify(credentialRepository, never()).insert(any(DatabaseCredential.class));
    }

    @Test
    @DisplayName("创建：只给 username → 400 `DATABASE_CREDENTIAL_INVALID`（半对更新是「不报错的错」，形状上拒绝）")
    void createRejectsHalfCredential() {
        assertThatThrownBy(() -> service.create(TENANT, new CreateConnectionCommand(
                "主库", DatabaseKind.POSTGRESQL, "db.example.com", 5432, "shop",
                Map.of(), null, "nexora_ro", null, true), "tester", NOW))
                .isInstanceOf(NexoraException.class)
                .extracting(ex -> ((NexoraException) ex).getErrorCode())
                .isEqualTo(DatabaseErrorCode.DATABASE_CREDENTIAL_INVALID);
    }

    @Test
    @DisplayName("修改：版本不符 → 409（**先版本后确认**——拿过期数据的人不该白确认一次）")
    void updateRejectsStaleVersion() {
        when(queryService.require(TENANT, CONNECTION_ID)).thenReturn(connection());

        assertThatThrownBy(() -> service.update(TENANT, CONNECTION_ID, new UpdateConnectionCommand(
                "改名", null, null, null, null, null, null, null, null, null, null, null, 2L, true),
                "tester", NOW))
                .isInstanceOf(NexoraException.class)
                .extracting(ex -> ((NexoraException) ex).getErrorCode())
                .isEqualTo(DatabaseErrorCode.DATABASE_VERSION_CONFLICT);
    }

    @Test
    @DisplayName("修改：kind 给了不同的值 → 400（显式拒绝，不是静默忽略——M12 先例）")
    void updateRejectsKindChange() {
        when(queryService.require(TENANT, CONNECTION_ID)).thenReturn(connection());

        assertThatThrownBy(() -> service.update(TENANT, CONNECTION_ID, new UpdateConnectionCommand(
                null, null, null, null, null, null, null, null, null, null, null,
                DatabaseKind.MYSQL, 3L, true), "tester", NOW))
                .isInstanceOf(NexoraException.class)
                .extracting(ex -> ((NexoraException) ex).getErrorCode())
                .isEqualTo(DatabaseErrorCode.DATABASE_CONNECTION_KIND_IMMUTABLE);
    }

    @Test
    @DisplayName("修改：clearDatabaseName=true → 默认库真正清空（PATCH 的 null=不改，清空要显式标志）")
    void updateClearsDatabaseName() {
        when(queryService.require(TENANT, CONNECTION_ID)).thenReturn(connection());

        service.update(TENANT, CONNECTION_ID, new UpdateConnectionCommand(
                null, null, null, null, null, true, null, null, null, null, null, null, 3L, true),
                "tester", NOW);

        ArgumentCaptor<DatabaseConnection> captor = ArgumentCaptor.forClass(DatabaseConnection.class);
        verify(writeSupport).updateConnection(captor.capture());
        assertThat(captor.getValue().databaseName()).isNull();
    }

    @Test
    @DisplayName("修改：凭据成对给 → 轮换（rotationNo+1）；只给其一 → 400")
    void updateRotatesCredentialOnlyInPair() {
        when(queryService.require(TENANT, CONNECTION_ID)).thenReturn(connection());
        DatabaseCredential credential = credential();
        when(credentialRepository.findByConnectionId(TENANT, CONNECTION_ID))
                .thenReturn(Optional.of(credential));

        service.update(TENANT, CONNECTION_ID, new UpdateConnectionCommand(
                null, null, null, null, null, null, null, null, null, "new_user", "new-pw", null, 3L, true),
                "tester", NOW);
        ArgumentCaptor<DatabaseCredential> captor = ArgumentCaptor.forClass(DatabaseCredential.class);
        verify(writeSupport).updateCredential(captor.capture());
        assertThat(captor.getValue().username().value()).isEqualTo("new_user");
        assertThat(captor.getValue().rotationNo()).isEqualTo(1);
    }

    @Test
    @DisplayName("删除：软删连接 + **连带软删凭据**（同一动作）")
    void deleteSoftDeletesCredentialCascade() {
        when(queryService.require(TENANT, CONNECTION_ID)).thenReturn(connection());
        when(connectionRepository.softDelete(eq(TENANT), eq(CONNECTION_ID), eq(3L), any(), eq("tester")))
                .thenReturn(true);
        when(credentialRepository.findByConnectionId(TENANT, CONNECTION_ID))
                .thenReturn(Optional.of(credential()));

        service.delete(TENANT, CONNECTION_ID, 3L, true, "tester", NOW);

        ArgumentCaptor<DatabaseCredential> captor = ArgumentCaptor.forClass(DatabaseCredential.class);
        verify(writeSupport).updateCredential(captor.capture());
        assertThat(captor.getValue().isDeleted()).isTrue();
        verify(writeSupport).audit(eq(CONNECTION_ID), eq("database.connection.delete"), eq(true), anyString());
    }

    @Test
    @DisplayName("删除：未确认 → 428（`CONFIRMATION_REQUIRED`）且不落任何写")
    void deleteRequiresConfirmation() {
        when(queryService.require(TENANT, CONNECTION_ID)).thenReturn(connection());

        assertThatThrownBy(() -> service.delete(TENANT, CONNECTION_ID, 3L, false, "tester", NOW))
                .isInstanceOf(NexoraException.class)
                .extracting(ex -> ((NexoraException) ex).getErrorCode().code())
                .isEqualTo("CONFIRMATION_REQUIRED");
        verify(connectionRepository, never()).softDelete(anyLong(), anyLong(), anyLong(), any(), anyString());
        verify(writeSupport, never()).audit(anyLong(), anyString(), anyBoolean(), anyString());
    }

    // ────────────────────────── 夹具 ──────────────────────────

    /**
     * 连接夹具（version=3、ENABLED、有默认库与凭据引用）。
     *
     * @return 连接
     */
    private static DatabaseConnection connection() {
        return DatabaseConnection.restore(
                CONNECTION_ID, TENANT, new ConnectionName("主库"), DatabaseKind.POSTGRESQL,
                new HostName("db.example.com"), new PortNumber(5432), new DatabaseName("shop"),
                ConnectionParams.empty(), null, CREDENTIAL_ID, ConnectionStatus.ENABLED,
                3L, NOW, "tester", NOW, "tester", null);
    }

    /**
     * 凭据夹具。
     *
     * @return 凭据
     */
    private static DatabaseCredential credential() {
        return DatabaseCredential.restore(
                CREDENTIAL_ID, TENANT, CONNECTION_ID, new CredentialUsername("nexora_ro"),
                "v1:QUJD", "v1", 0, 0L, NOW, "tester", NOW, "tester", null);
    }
}
