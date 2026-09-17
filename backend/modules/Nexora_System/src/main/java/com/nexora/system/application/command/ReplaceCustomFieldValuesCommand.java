package com.nexora.system.application.command;

import java.util.Map;

/**
 * 整体替换某业务对象的自定义字段取值命令。
 *
 * <p><strong>整体替换而不是逐条 upsert</strong>：业务对象编辑页提交的是完整表单，
 * 逐条 upsert 无法表达「把某个字段清空」——清空与「这次没提交」在增量语义下
 * 无法区分，久而久之会留下一堆本该被清掉的旧值。
 *
 * @param entityType 业务对象类型
 * @param entityId   业务对象标识
 * @param values     字段标识 → 取值；{@code null} 或空表示清空全部取值
 */
public record ReplaceCustomFieldValuesCommand(
        String entityType, long entityId, Map<Long, String> values) {
}
