package com.nexora.project.application.command;

import java.util.Map;

/**
 * 替换项目自定义字段取值命令。
 *
 * <p>对应 {@code 04-api-contract.md} §7.2。<strong>整体替换而不是增量</strong>：
 * 未出现在 {@code values} 里的字段被清空，传 {@code null} 表示清空该字段。
 * 与 M04 的 {@code PUT /custom-field-values}（{@code ReplaceCustomFieldValuesRequest}）语义一致。
 *
 * <p>为什么不能做成增量：增量语义需要「删除」与「未提供」两个不同的信号，
 * 而 JSON 只能表达 {@code null}。做成增量会让「用户清空了一个字段」
 * 与「用户这次没提交这个字段」无法区分，久而久之留下本该被清掉的旧值。
 *
 * @param values 字段标识 → 取值；{@code null} 或空表示清空全部取值
 */
public record ReplaceCustomFieldValuesCommand(Map<Long, String> values) {
}
