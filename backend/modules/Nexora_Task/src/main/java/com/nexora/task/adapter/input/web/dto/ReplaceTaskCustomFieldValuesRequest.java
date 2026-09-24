package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.command.ReplaceTaskCustomFieldValuesCommand;
import jakarta.validation.constraints.NotNull;
import java.util.Map;

/**
 * 替换任务自定义字段取值请求（<strong>整体替换</strong>）。
 *
 * <p>对应 {@code 04-api-contract.md} §10.2。
 *
 * <p><strong>M08 只编排，不存值</strong>：读写都走 M04 的 Facade
 * （{@code CustomFieldWriteFacade.replaceValues}），M08 没有自定义字段的表。
 *
 * <p><strong>「整体替换」必须在文档里写明</strong>：<strong>未出现在 {@code values}
 * 里的字段会被清空</strong>——前端必须先 GET 再改，不能只提交要改的字段。
 * 这个语义来自 M04 的 Facade 签名，M08 不自己实现增量合并——那会让
 * 「谁是取值的权威」变成两个答案。
 *
 * <p><strong>键是字段标识的字符串形式</strong>（如 {@code "12"}）：JSON 的对象键
 * 只能是字符串，而字段标识在库里是数字。控制器用
 * {@code TaskWebSupport.fieldValues} 转成 {@code Map<Long, String>}，
 * 并在键不是数字时返回 400——静默丢弃会让「我填了但没保存上」无从解释。
 *
 * @param values  字段标识 → 取值（字符串键），可为 {@code null}（表示清空全部）
 * @param version 乐观锁版本，必填
 */
public record ReplaceTaskCustomFieldValuesRequest(
        Map<String, String> values,
        @NotNull(message = "写入自定义字段必须提供 version（乐观锁）")
        Long version) {

    /**
     * 转成应用层命令。
     *
     * @param fieldValues 已解析的字段取值（字符串键 → 数字键）
     * @return 替换命令
     */
    public ReplaceTaskCustomFieldValuesCommand toCommand(Map<Long, String> fieldValues) {
        return new ReplaceTaskCustomFieldValuesCommand(fieldValues, version);
    }
}
