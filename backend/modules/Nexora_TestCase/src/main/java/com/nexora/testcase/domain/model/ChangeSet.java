package com.nexora.testcase.domain.model;

import java.util.List;
import java.util.stream.Stream;

/**
 * 一次命令产生的<strong>字段级</strong>变更集合（与 M07 / M08 的 {@code ChangeSet} 同名同义）。
 *
 * <p><strong>由聚合自己产生</strong>，而不是命令服务对比新旧对象——后者需要再查一次
 * 旧值（两次读之间可能被改），且容易漏字段。
 *
 * <p><strong>为什么不用反射自动 diff</strong>：反射 diff 会
 * <strong>无法区分「未传」与「传了 null」</strong>，且会把自定义字段的值也 diff 出来
 * （而那是被禁止的）。
 *
 * <p><strong>脱敏纪律</strong>（{@code 02-domain-model.md} §7.3）：
 * {@code oldValue} / {@code newValue} <strong>不写</strong>用例正文
 * （描述 / 前置条件 / 预期结果，可能各 20000 字符，写进 {@code varchar(1000)}
 * 会被截断，截断后的「旧值」比没有更误导），
 * 也不写步骤内容、自定义字段取值、附件 {@code storageKey}、版本 {@code snapshot}。
 * 对于这些字段，只记
 * <strong>「它变了」这个事实</strong>（如 {@code steps} 的
 * {@code oldValue = "<3 步>"} / {@code newValue = "<5 步>"}）。
 *
 * <p><strong>空变更不写库</strong>：{@link #isEmpty()} 为 {@code true} 时不写任何
 * 变更记录行，也不发 {@code TestCaseUpdatedEvent}
 * （{@code 02-domain-model.md} §7.4）。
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

    /**
     * 归一化构造。
     *
     * @param changes 变更列表，{@code null} 视为空
     */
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
     * <p>方法名与 M07 / M08 的 {@code ChangeSet} 一致（{@code containsField}）。
     *
     * @param fieldName 字段名
     * @return 包含返回 {@code true}
     */
    public boolean containsField(String fieldName) {
        return changes.stream().anyMatch(c -> c.fieldName().equals(fieldName));
    }

    /**
     * 合并另一份变更（顺序保持：本集合在前）。
     *
     * <p>用于「一次命令改了多处」的场景（如移动套件同时改了
     * {@code testSuiteId} 与 {@code version}），
     * 让命令服务可以用「加法」而不是「手工拼一个 list」。
     *
     * @param other 另一份变更集合
     * @return 合并后的集合
     */
    public ChangeSet merge(ChangeSet other) {
        if (other == null || other.isEmpty()) {
            return this;
        }
        if (this.isEmpty()) {
            return other;
        }
        return new ChangeSet(
                Stream.concat(changes.stream(), other.changes.stream()).toList());
    }

    /**
     * 追加一个字段变更。
     *
     * @param fieldName 字段名
     * @param oldValue  旧值（已脱敏）
     * @param newValue  新值（已脱敏）
     * @return 追加后的新集合
     */
    public ChangeSet plus(String fieldName, String oldValue, String newValue) {
        return new ChangeSet(
                Stream.concat(
                        changes.stream(),
                        Stream.of(new FieldChange(fieldName, oldValue, newValue)))
                        .toList());
    }

    /**
     * 便捷方法：为「不可直接记录全文的字段」记一个占位值。
     *
     * <p>例：步骤整组替换时
     * {@code ChangeSet.placeholder("steps", "3 步", "5 步")}。
     *
     * @param fieldName 字段名
     * @param oldLabel  旧值的可读摘要（如 {@code "3 步"}）
     * @param newLabel  新值的可读摘要（如 {@code "5 步"}）
     * @return 含一条变更的集合
     */
    public static ChangeSet placeholder(String fieldName, String oldLabel, String newLabel) {
        return new ChangeSet(List.of(new FieldChange(fieldName, oldLabel, newLabel)));
    }
}
