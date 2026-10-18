package com.nexora.deployment.domain.service;

import com.nexora.core.common.command.CommandScript;
import com.nexora.deployment.domain.model.DeployCommand;
import com.nexora.deployment.domain.model.DeployStage;
import com.nexora.deployment.domain.model.DeployTarget;
import com.nexora.deployment.domain.model.DeploymentRelease;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 部署命令的组装（{@code 04-api-contract.md} §3.5 的落点）—— <strong>纯函数</strong>，可直测。
 *
 * <h2>⚠️⚠️ 转义复用 Core 的 {@link CommandScript}（{@code TD-16}）</h2>
 * <p>M14 的 E1a 实测：<strong>未转义的值会真的被执行</strong>
 * （{@code export SEC=v; echo INJECTED} 里的 {@code INJECTED} 真的跑了）。
 * 转义规则复制一份，第二份迟早漏掉某个形态 —— 因此本类<strong>只负责「注入哪几个变量」</strong>，
 * 「怎么转义」全部交给 {@link CommandScript#appendExports}（唯一实现）。
 *
 * <h2>⚠️ 平台<strong>不</strong> `cd`、不<strong>改写</strong>用户脚本</h2>
 * <p>部署目录以 <strong>{@code NX_DEPLOY_PATH}</strong> 注入，脚本自己决定怎么用
 * （`cd "$NX_DEPLOY_PATH"` / `rsync ... "$NX_DEPLOY_PATH"`）。
 * 为什么不自动 `cd`：① 首次发布时目录可能还不存在，`cd` 会让
 * <strong>连前置检查都跑不起来</strong>（而前置检查的职责恰恰是「把目录准备好」）；
 * ② M14 的教条是「<strong>执行的就是校验的</strong>」—— 平台不代用户改写命令文本。
 *
 * <h2>⚠️ 注入面恰好 4 个变量</h2>
 * <table border="1">
 *   <caption>注入的变量</caption>
 *   <tr><th>变量</th><th>值</th><th>何时</th></tr>
 *   <tr><td>{@code NX_RELEASE_VERSION}</td><td>{@code versionLabel}</td><td>全部阶段</td></tr>
 *   <tr><td>{@code NX_RELEASE_ARTIFACT}</td><td>{@code artifactRef}（可空 → 空串）</td><td>全部阶段</td></tr>
 *   <tr><td>{@code NX_DEPLOY_PATH}</td><td>{@code deployPath}</td><td>全部阶段</td></tr>
 *   <tr><td>{@code NX_ROLLBACK_TO}</td><td>上一次成功发布的版本号（无 → 空串）</td>
 *       <td><strong>仅</strong> {@code ROLLBACK} 阶段</td></tr>
 * </table>
 * <p>⚠️ <strong>不注入任何秘密</strong>（{@code 00} §1.7）：凭据由目标机上的既有配置提供。
 */
public final class DeployScriptBuilder {

    /** 变量前缀（与 {@code 04} §3.5 的变量名逐字对应：`NX_` + 后缀）。 */
    private static final String PREFIX = "NX_";

    private DeployScriptBuilder() {
    }

    /**
     * 组装某阶段的完整命令（`export …; <脚本原文>`）。
     *
     * @param target     目标（提供五段命令与部署目录）
     * @param release    发布（提供版本号与制品引用）
     * @param stage      阶段
     * @param rollbackTo 上一次成功发布的版本号（`ROLLBACK` 阶段用；无则 {@code null}）
     * @return 完整命令
     * @throws IllegalStateException 该阶段没有命令（调用方应先判 `has*`）
     */
    public static String build(
            DeployTarget target, DeploymentRelease release, DeployStage stage, String rollbackTo) {
        DeployCommand command = commandOf(target, stage);
        if (command == null) {
            throw new IllegalStateException("阶段 " + stage + " 没有配置命令 —— 调用方应先判空");
        }
        StringBuilder out = new StringBuilder();
        Map<String, String> values = new LinkedHashMap<>();
        values.put("RELEASE_VERSION", release.versionLabel().value());
        values.put("RELEASE_ARTIFACT", release.artifactRef() == null ? "" : release.artifactRef().orEmpty());
        values.put("DEPLOY_PATH", target.deployPath().value());
        if (stage == DeployStage.ROLLBACK) {
            // ⚠️ 只在回滚阶段注入：其它阶段注入一个「上一次的版本」只会误导脚本
            values.put("ROLLBACK_TO", rollbackTo == null ? "" : rollbackTo);
        }
        // 组内按键排序在 appendExports 里做（唯一实现 —— 命令文本因此可精确断言）
        CommandScript.appendExports(out, PREFIX, values);
        out.append(command.value());
        return out.toString();
    }

    /**
     * 某阶段对应的命令（可空 —— `PRE_CHECK` / `BACKUP` / `HEALTH_CHECK` / `ROLLBACK` 都可能没配）。
     *
     * @param target 目标
     * @param stage  阶段
     * @return 命令或 {@code null}
     */
    public static DeployCommand commandOf(DeployTarget target, DeployStage stage) {
        return switch (stage) {
            case PRE_CHECK -> target.preCheckCommand();
            case BACKUP -> target.backupCommand();
            case DEPLOY -> target.deployCommand();
            case HEALTH_CHECK -> target.healthCheckCommand();
            case ROLLBACK -> target.rollbackCommand();
        };
    }
}
