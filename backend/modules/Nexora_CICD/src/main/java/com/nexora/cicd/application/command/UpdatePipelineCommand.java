package com.nexora.cicd.application.command;

/**
 * 修改流水线的命令（{@code 04} §2.2 端点 9 —— 「改定义 / 触发 / runner / 启停」）。
 *
 * <p>⚠️ 保存 = 解析 + revisionNo+1（{@code 02} §3.4）——服务层把「定义类字段」
 * （yaml / triggers / runner）交给聚合的 {@code update}；「启停」走
 * {@code enable}/{@code disable}（**不涨修订**——启停不是定义的变更）。
 *
 * @param yamlText       YAML 原文（全量——UI 的保存按钮提交整个表单）
 * @param triggers       触发配置（至少一种）
 * @param runnerServerId 执行目标
 * @param enabled        启停（{@code null} = 不改）
 * @param version        期望版本（乐观锁——必填）
 * @param confirmed      二次确认（高危——428）
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record UpdatePipelineCommand(
        String yamlText,
        TriggersSpec triggers,
        Long runnerServerId,
        Boolean enabled,
        Long version,
        Boolean confirmed,
        Long projectId,
        Boolean clearProject) {

    public UpdatePipelineCommand(
            String yamlText,
            TriggersSpec triggers,
            Long runnerServerId,
            Boolean enabled,
            Long version,
            Boolean confirmed) {
        this(yamlText, triggers, runnerServerId, enabled, version, confirmed, null, null);
    }
}
