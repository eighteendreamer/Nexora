package com.nexora.deployment.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.deployment.domain.model.DeployFixtures;
import com.nexora.deployment.domain.model.DeployStage;
import com.nexora.deployment.domain.model.DeployTarget;
import com.nexora.deployment.domain.model.DeploymentRelease;
import com.nexora.deployment.domain.model.ReleaseKind;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 部署命令的组装（{@code 04} §3.5 —— 注入面与<strong>转义</strong>）。
 *
 * <p>⚠️ 断言的是<strong>完整命令文本</strong>（逐字），不是 `contains`：
 * 「命令里有 `NX_RELEASE_VERSION`」证明不了它被正确转义 —— 而未转义的值
 * <strong>会真的被执行</strong>（M14 的 E1a 实测）。
 */
class DeployScriptBuilderTest {

    @Test
    @DisplayName("⚠️ 命令逐字：三组 export 按键排序 + 原样接脚本（普通部署）")
    void 普通部署的命令文本() {
        String command = DeployScriptBuilder.build(
                DeployFixtures.target("/srv/app", null, null, "echo deploy", null, null),
                DeployFixtures.approvedRelease("12"),
                DeployStage.DEPLOY,
                null);
        assertThat(command).isEqualTo(
                "export NX_DEPLOY_PATH='/srv/app'; "
                        + "export NX_RELEASE_ARTIFACT=''; "
                        + "export NX_RELEASE_VERSION='1.2.3'; "
                        + "echo deploy");
    }

    @Test
    @DisplayName("⚠️ 只有 ROLLBACK 阶段注入 NX_ROLLBACK_TO（其它阶段注入会误导脚本）")
    void 回滚阶段注入回滚目标() {
        String command = DeployScriptBuilder.build(
                DeployFixtures.fullTarget(),
                DeployFixtures.approvedRelease("12"),
                DeployStage.ROLLBACK,
                "1.2.2");
        assertThat(command).contains("export NX_ROLLBACK_TO='1.2.2'; ");
        assertThat(command).endsWith("set -e; echo rollback");

        String deploy = DeployScriptBuilder.build(
                DeployFixtures.fullTarget(),
                DeployFixtures.approvedRelease("12"),
                DeployStage.DEPLOY,
                "1.2.2");
        assertThat(deploy).doesNotContain("NX_ROLLBACK_TO");
    }

    @Test
    @DisplayName("⚠️ 没有上一次成功发布 → NX_ROLLBACK_TO 是空串（不是省略、不是 null）")
    void 无上一版本时注入空串() {
        String command = DeployScriptBuilder.build(
                DeployFixtures.fullTarget(),
                DeployFixtures.approvedRelease("12"),
                DeployStage.ROLLBACK,
                null);
        assertThat(command).contains("export NX_ROLLBACK_TO=''; ");
    }

    @Test
    @DisplayName("⚠️⚠️ POSIX 单引号转义：制品引用里的单引号被转义（未转义 = 注入会执行）")
    void 制品引用被转义() {
        DeploymentRelease release = DeploymentRelease.request(
                DeployFixtures.fullTarget(),
                DeployFixtures.normalEnvironment(),
                "1.0.0",
                "a'b;echo_INJECTED",
                ReleaseKind.DEPLOY,
                null,
                "12",
                DeployFixtures.NOW);
        String command = DeployScriptBuilder.build(
                DeployFixtures.fullTarget(), release, DeployStage.DEPLOY, null);
        // ' → '\'' 之后，整段仍在一个单引号串里 —— `;` 不会变成命令分隔符
        assertThat(command).contains("export NX_RELEASE_ARTIFACT='a'\\''b;echo_INJECTED'; ");
        assertThat(command).doesNotContain(";echo_INJECTED; export");
    }

    @Test
    @DisplayName("⚠️ 部署目录里的单引号同样被转义")
    void 部署目录被转义() {
        DeployTarget target = DeployFixtures.target(
                "/srv/a'b", null, null, "pwd", null, null);
        String command = DeployScriptBuilder.build(
                target, DeployFixtures.approvedRelease("12"), DeployStage.DEPLOY, null);
        assertThat(command).contains("export NX_DEPLOY_PATH='/srv/a'\\''b'; ");
    }

    @Test
    @DisplayName("每段取自己的命令（五段不串）")
    void 五段各取自己的命令() {
        DeployTarget target = DeployFixtures.fullTarget();
        assertThat(DeployScriptBuilder.commandOf(target, DeployStage.PRE_CHECK).value())
                .contains("ls -la");
        assertThat(DeployScriptBuilder.commandOf(target, DeployStage.BACKUP).value())
                .contains("tar czf");
        assertThat(DeployScriptBuilder.commandOf(target, DeployStage.DEPLOY).value())
                .contains("echo deploy");
        assertThat(DeployScriptBuilder.commandOf(target, DeployStage.HEALTH_CHECK).value())
                .contains("curl -sf");
        assertThat(DeployScriptBuilder.commandOf(target, DeployStage.ROLLBACK).value())
                .contains("echo rollback");
    }

    @Test
    @DisplayName("未配置的段 → commandOf 返回 null（调用方据此记 SKIPPED 或跳过）")
    void 未配置的段返回null() {
        DeployTarget target = DeployFixtures.target("/srv/app", null, null, "echo d", null, null);
        assertThat(DeployScriptBuilder.commandOf(target, DeployStage.PRE_CHECK)).isNull();
        assertThat(DeployScriptBuilder.commandOf(target, DeployStage.BACKUP)).isNull();
        assertThat(DeployScriptBuilder.commandOf(target, DeployStage.HEALTH_CHECK)).isNull();
        assertThat(DeployScriptBuilder.commandOf(target, DeployStage.ROLLBACK)).isNull();
        assertThat(DeployScriptBuilder.commandOf(target, DeployStage.DEPLOY)).isNotNull();
    }
}
