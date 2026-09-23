package com.nexora.task.domain.model;

import java.util.List;

/**
 * 一次命令产生的<strong>字段级</strong>变更集合（与 M07 的 {@code ChangeSet} 同名同义）。
 *
 * <p><strong>由聚合自己产生</strong>，而不是命令服务对比新旧对象——后者需要再查一次
 * 旧值（两次读之间可能被改），且容易漏字段。
 *
 * <p><strong>为什么不用反射自动 diff</strong>：反射 diff 会
 * <strong>无法区分「未传」与「传了 null」</strong>，且会把自定义字段的值也 diff 出来
 * （而那是被禁止的）。
 *
 * <p><strong>脱敏纪律</strong>（{@code 02-domain-model.md} §7.3）：
 * {@code oldValue} / {@code newValue} <strong>不写</strong>任务描述正文
 * （可能 20000 字符，写进 {@code varchar(512)} 会被截断，截断后的「旧值」比没有更误导），
 * 也不写评论正文、自定义字段取值、附件 {@code storageKey}。
 *
 * <p><strong>空变更不写库</strong>：{@link #isEmpty()} 为 {@code true} 时不写任何
 * 变更记录行，也不发 {@code TaskUpdatedEvent}（{@code 02-domain-model.md} §7.4）。
 *
 * @param changes 字段级变更列表
 */
public record ChangeSet(List<FieldChange> changes) {

    /**
     * 单个字段的变更。
     *
     * @param fieldName 字段名（聚合的字段名，如 {@code title} / {@code status}）
     * @param oldValue  旧值（<strong>已脱敏</strong>，可为 {@code null}）
     * @param newValue  新值（<strong>已脱敏</strong>，可为 {@code null}）
     */
    public record FieldChange(String fieldName, String oldValue, String newValue) {
    }

    public ChangeSet {
        changes = changes == null ? List.of() : List.copyOf(changes);
    }

    /**
     * 空变更集合。
     *
     * @return 不含任何变更的集合
     */
    public static ChangeSet empty() {
        return new ChangeSet(List.of());
    }

    /**
     * 是否没有变更。
     *
     * @return 无变更返回 {@code true}
     */
    public boolean isEmpty() {
        return changes.isEmpty();
    }

    /**
     * 是否包含某个字段的变更。
     *
     * <p>供命令服务判定「本次是否发生了状态流转」（{@code fieldName = "status"}）等场景。
     *
     * @param fieldName 字段名
     * @return 含该字段的变更返回 {@code true}
     */
    public boolean containsField(String fieldName) {
        return changes.stream().anyMatch(c -> c.fieldName().equals(fieldName));
    }
}
