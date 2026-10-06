package com.nexora.server.domain.service;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 一条危险命令规则（{@code 01-module-design.md} D4）。
 *
 * <h2>⚠️ 它是「数据」而不是「代码」</h2>
 * <p>规则的<strong>内容</strong>（正则 / 模式 / 说明）与判定<strong>逻辑</strong>
 * （{@link CommandPolicy#decide(String)}）是分开的：
 * 因此 Agent 侧可以携带<strong>同一份规则数据</strong>离线工作
 * （{@code 00-scope.md} §2.3 的「策略同源」）。
 *
 * <h2>⚠️ {@code id} 会进审计与响应，因此它是对外契约</h2>
 * <p>改名等于改契约（{@code 04-api-contract.md} §2.6 的 {@code data.ruleId}）。
 *
 * @param id      规则标识（进审计与响应，如 {@code SHUTDOWN}）
 * @param pattern 匹配模式（<strong>匹配的是<u>归一化后</u>的命令文本</strong>，见 {@link CommandPolicy#normalize}）
 * @param mode    命中后的处置
 * @param reason  给用户看的说明（会出现在 428 的 {@code message} 里）
 */
public record CommandRule(String id, Pattern pattern, PolicyMode mode, String reason) {

    /**
     * 构造并校验。
     *
     * @param id      规则标识
     * @param pattern 匹配模式
     * @param mode    处置模式
     * @param reason  说明
     * @throws NullPointerException 任一参数为空
     */
    public CommandRule {
        Objects.requireNonNull(id, "规则 id 不能为空");
        Objects.requireNonNull(pattern, "规则模式不能为空");
        Objects.requireNonNull(mode, "规则处置模式不能为空");
        Objects.requireNonNull(reason, "规则说明不能为空");
        if (id.isBlank()) {
            throw new IllegalArgumentException("规则 id 不能为空白");
        }
    }
}
