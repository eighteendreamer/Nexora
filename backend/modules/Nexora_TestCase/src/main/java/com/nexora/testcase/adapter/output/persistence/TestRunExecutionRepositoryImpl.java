package com.nexora.testcase.adapter.output.persistence;

import com.nexora.testcase.domain.model.TestRunExecution;
import com.nexora.testcase.domain.repository.TestRunExecutionRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** 外部执行关联的 JDBC 仓储。 */
@Repository
public class TestRunExecutionRepositoryImpl implements TestRunExecutionRepository {
    private final JdbcTemplate jdbc;

    public TestRunExecutionRepositoryImpl(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<TestRunExecution> findByRun(long tenantId, long testRunId) {
        return jdbc.query("SELECT * FROM project.test_run_execution WHERE tenant_id=? AND test_run_id=?",
                this::map, tenantId, testRunId).stream().findFirst();
    }

    @Override
    public Optional<TestRunExecution> findByExternal(long tenantId, String providerCode, String externalRunId) {
        return jdbc.query("SELECT * FROM project.test_run_execution WHERE tenant_id=? AND provider_code=?"
                        + " AND external_run_id=?", this::map, tenantId, providerCode, externalRunId)
                .stream().findFirst();
    }

    @Override
    public TestRunExecution save(TestRunExecution e) {
        jdbc.update("INSERT INTO project.test_run_execution (tenant_id,test_run_id,provider_code,"
                        + "external_run_id,external_status,started_at,finished_at,last_synced_at,failure_reason) "
                        + "VALUES (?,?,?,?,?,?,?,?,?) ON CONFLICT (tenant_id,test_run_id) DO UPDATE SET "
                        + "provider_code=EXCLUDED.provider_code, external_run_id=EXCLUDED.external_run_id, "
                        + "external_status=EXCLUDED.external_status, started_at=EXCLUDED.started_at, "
                        + "finished_at=EXCLUDED.finished_at, last_synced_at=EXCLUDED.last_synced_at, "
                        + "failure_reason=EXCLUDED.failure_reason",
                e.tenantId(), e.testRunId(), e.providerCode(), e.externalRunId(), e.externalStatus(),
                e.startedAt(), e.finishedAt(), e.lastSyncedAt(), e.failureReason());
        return e;
    }

    @Override
    public boolean recordWebhookEvent(long tenantId, String eventId, Instant receivedAt) {
        try {
            return jdbc.update("INSERT INTO project.test_run_webhook_event "
                            + "(tenant_id,event_id,received_at) VALUES (?,?,?)",
                    tenantId, eventId, receivedAt) > 0;
        } catch (DuplicateKeyException ex) {
            return false;
        }
    }

    private TestRunExecution map(ResultSet rs, int row) throws SQLException {
        return new TestRunExecution(rs.getLong("tenant_id"), rs.getLong("test_run_id"),
                rs.getString("provider_code"), rs.getString("external_run_id"),
                rs.getString("external_status"), rs.getTimestamp("started_at") == null ? null
                        : rs.getTimestamp("started_at").toInstant(),
                rs.getTimestamp("finished_at") == null ? null : rs.getTimestamp("finished_at").toInstant(),
                rs.getTimestamp("last_synced_at") == null ? null : rs.getTimestamp("last_synced_at").toInstant(),
                rs.getString("failure_reason"));
    }
}
