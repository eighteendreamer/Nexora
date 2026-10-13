package com.nexora.cicd.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 记录类行为测试（{@code 09-test-plan.md} §3.5 的落点：修订 / 日志段 / 变量 / 秘密）。
 */
class CiRecordsTest {

    private static final Instant T0 = Instant.parse("2026-10-13T08:00:00Z");
    private static final Instant T1 = T0.plusSeconds(60);

    @Test
    void 修订_从1起_空YAML拒() {
        PipelineRevision revision = PipelineRevision.create(1L, 5L, 2, "stages: []", "alice", T0);
        assertThat(revision.revisionNo()).isEqualTo(2);
        assertThat(revision.id()).isNull();

        assertThatThrownBy(() -> PipelineRevision.create(1L, 5L, 0, "stages: []", "alice", T0))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> PipelineRevision.create(1L, 5L, 1, "  ", "alice", T0))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    void 日志段_RUN_META不带步名_STEP带_双向形状() {
        RunLogSegment meta =
                RunLogSegment.create(1L, 9L, 1, RunLogKind.RUN_META, null, "运行开始", false, T0);
        assertThat(meta.stepName()).isNull();

        RunLogSegment output =
                RunLogSegment.create(1L, 9L, 2, RunLogKind.STEP_OUTPUT, "compile", "输出…", false, T0);
        assertThat(output.kind().requiresStepName()).isTrue();

        assertThatThrownBy(
                        () -> RunLogSegment.create(1L, 9L, 3, RunLogKind.RUN_META, "x", "p", false, T0))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () -> RunLogSegment.create(1L, 9L, 3, RunLogKind.STEP_OUTPUT, null, "p", false, T0))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () -> RunLogSegment.create(1L, 9L, 0, RunLogKind.RUN_META, null, "p", false, T0))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(
                        () -> RunLogSegment.create(1L, 9L, 1, RunLogKind.RUN_META, null, "  ", false, T0))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    void 日志段_截断是状态位不是错误() {
        RunLogSegment truncated =
                RunLogSegment.create(1L, 9L, 5, RunLogKind.STEP_OUTPUT, "s", "…", true, T0);
        assertThat(truncated.truncated()).isTrue();
    }

    @Test
    void 变量_作用域二选一_更新值不涨版本_这里是仓储的事() {
        CiVariable tenantScoped =
                new CiVariable(1L, null, new VariableKey("BRANCH"), new VariableValue("main"),
                        "alice", T0);
        assertThat(tenantScoped.pipelineId()).isNull();
        assertThat(tenantScoped.version()).isZero();

        tenantScoped.updateValue(new VariableValue("hotfix"), "bob", T1);
        assertThat(tenantScoped.value().value()).isEqualTo("hotfix");
        assertThat(tenantScoped.updatedBy()).isEqualTo("bob");
        // ⚠️ 版本递增只在仓储（本处仍为 0——与 M17 同口径）
        assertThat(tenantScoped.version()).isZero();

        assertThatThrownBy(() -> new CiVariable(
                        1L, 0L, new VariableKey("K"), new VariableValue("v"), "alice", T0))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    void 秘密_轮换涨rotationNo_密文替换_无明文出口() {
        CiSecret secret = new CiSecret(
                1L, null, new SecretKey("TOKEN"), "v1:AAAA", "v1", "alice", T0);
        assertThat(secret.rotationNo()).isZero();
        assertThat(secret.encryptedValue()).isEqualTo("v1:AAAA");

        secret.rotate("v1:BBBB", "v2", "bob", T1);
        assertThat(secret.rotationNo()).isEqualTo(1);
        assertThat(secret.encryptedValue()).isEqualTo("v1:BBBB");
        assertThat(secret.keyVersion()).isEqualTo("v2");
        assertThat(secret.updatedBy()).isEqualTo("bob");

        // ⚠️ 恢复保留 rotationNo（仓储读回）
        CiSecret restored = CiSecret.restore(
                7L, 1L, null, new SecretKey("TOKEN"), "v1:CCCC", "v2", 3, 5L, T0, "alice", T1, "bob");
        assertThat(restored.rotationNo()).isEqualTo(3);
        assertThat(restored.encryptedValue()).isEqualTo("v1:CCCC");
    }
}
