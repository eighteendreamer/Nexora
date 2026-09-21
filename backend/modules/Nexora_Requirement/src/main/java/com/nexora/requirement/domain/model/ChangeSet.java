package com.nexora.requirement.domain.model;

import java.util.List;

/**
 * 一次命令产生的<strong>字段级</strong>变更集合。
 *
 * <p><strong>由聚合自己产生</strong>，而不是命令服务对比新旧对象（决策 D35）——
 * 后者需要再查一次旧值（两次读之间可能被改），且容易漏字段。
 *
 * <p><strong>为什么不用反射自动 diff</strong>：反射 diff 会
 * <strong>无法区分「未传」与「传了 null」</strong>，且会把自定义字段的值也 diff 出来
 * （而那是被禁止的）。
 *
 * <p><strong>脱敏纪律</strong>（{@code 01-module-design.md} §4.6.2）：
 * {@code oldValue} / {@code newValue} <strong>不写</strong>需求正文，
 * 也不写自定义字段取值。正文可能几千字，写进 {@code varchar(512)} 会被截断，
 * 而截断后的「旧值」比没有更误导；因此 {@code description} 的变更只记「变了」
 * （两个值都是 {@code null}）。
 *
 * <p><strong>空变更不写库</strong>：{@link #isEmpty()} 为 {@code true} 时不写任何变更记录行，
 * 否则每次「打开详情页再保存」都会产生一堆空记录
 * （{@code 03-database-design.md} §10.1 的源头控制手段之一）。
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
