package com.nexora.testcase.domain.service;

import com.nexora.testcase.domain.model.ChangeSet;
import com.nexora.testcase.domain.model.TestCaseVersion;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 「这次变更是否触发新版本」的判定（<strong>本模块最有价值的纯函数</strong>）。
 *
 * <p>依据 {@code 01-module-design.md} §4.4 的决策 <strong>D4b</strong>。
 *
 * <table border="1">
 *   <caption>D4b：什么算「关键变更」（触发新版本）</caption>
 *   <tr><th>触发</th><th>记版本</th><th>理由</th></tr>
 *   <tr><td>步骤增删改（{@code steps}）</td><td>✅</td>
 *       <td>步骤是<strong>执行语义</strong>，改了步骤等于换了一条用例</td></tr>
 *   <tr><td>用例级 {@code expectedResult} 变更</td><td>✅</td><td>同上</td></tr>
 *   <tr><td>用例级 {@code precondition} 变更</td><td>✅</td><td>同上</td></tr>
 *   <tr><td>标题 / 描述 / 优先级 / 标签 / 关联变更</td><td>❌</td>
 *       <td><strong>元数据</strong>。{@code test_case_change_log} 能回答
 *           「谁改了什么」；为此生成版本会让版本数爆炸</td></tr>
 * </table>
 *
 * <p>⚠️ <strong>这条边界必须写死</strong>（{@code 00-scope.md} §3.4）：
 * 不写死的话，「每次保存都生成一版」是<strong>最容易实现</strong>的做法，
 * <strong>而它会在一周内把表撑成热表</strong>。
 *
 * <p><strong>为什么做成纯函数</strong>：「什么算关键变更」是
 * <strong>最容易写错、也最难在集成测试里覆盖</strong>的规则
 * （要构造「改标题」「改步骤」两组场景）。做成纯函数后可以用
 * <strong>参数化单测穷尽</strong>，而不必每次都起一个数据库。
 *
 * <p><strong>它只读 {@link ChangeSet}，不读聚合</strong>：
 * 聚合已经记录了「哪些字段变了」，本类只负责把「哪些字段变了」
 * 映射成「要不要记版本 + 一句摘要」。因此它<strong>没有副作用、可重复调用</strong>。
 */
public class TestCaseVersionPolicy {

    /**
     * 触发新版本的字段名（<strong>唯一来源</strong>）。
     *
     * <p>用 {@link LinkedHashSet} 保证摘要里的顺序稳定——
     * 顺序不稳定的摘要在测试里会变成「看起来随机失败」的用例。
     */
    public static final Set<String> VERSION_TRIGGERING_FIELDS =
            java.util.Collections.unmodifiableSet(
                    new LinkedHashSet<>(List.of("steps", "precondition", "expectedResult")));

    /**
     * 判定结果。
     *
     * @param required 是否需要生成新版本
     * @param summary  变更摘要（≤ {@link TestCaseVersion#MAX_SUMMARY_LENGTH} 字符）；
     *                 不需要版本时为 {@code null}
     */
    public record VersionDecision(boolean required, String summary) {

        /**
         * 构造并保证形态一致（不记版本时没有摘要）。
         */
        public VersionDecision {
            if (!required && summary != null) {
                throw new IllegalArgumentException("不记版本的决定不应携带摘要");
            }
        }

        /** @return 不记版本的决定 */
        public static VersionDecision skip() {
            return new VersionDecision(false, null);
        }
    }

    /**
     * 判定是否需要为新变更生成版本。
     *
     * @param changeSet 聚合累积的字段级变更
     * @return 判定结果
     */
    public VersionDecision decide(ChangeSet changeSet) {
        if (changeSet == null || changeSet.isEmpty()) {
            return VersionDecision.skip();
        }
        List<String> parts = new ArrayList<>();
        for (ChangeSet.FieldChange change : changeSet.changes()) {
            if (!VERSION_TRIGGERING_FIELDS.contains(change.fieldName())) {
                continue;
            }
            parts.add(describe(change));
        }
        if (parts.isEmpty()) {
            return VersionDecision.skip();
        }
        return new VersionDecision(true, truncate(String.join("；", parts)));
    }

    /**
     * 是否触发新版本（{@link #decide(ChangeSet)} 的布尔投影）。
     *
     * <p>保留它是为了让调用方在只关心「要不要写版本表」时不必构造摘要。
     *
     * @param changeSet 聚合累积的字段级变更
     * @return 需要新版本返回 {@code true}
     */
    public boolean requiresNewVersion(ChangeSet changeSet) {
        return decide(changeSet).required();
    }

    /**
     * 把一条字段变更描述成可读文本。
     *
     * @param change 字段变更
     * @return 描述
     */
    private String describe(ChangeSet.FieldChange change) {
        String label = labelOf(change.fieldName());
        String oldValue = change.oldValue();
        String newValue = change.newValue();
        // 步骤的变更记录里存的是「3 步」/「5 步」这类可读摘要，直接用
        if (oldValue != null && newValue != null
                && !"<已填写>".equals(oldValue) && !"<已填写>".equals(newValue)) {
            return label + "由 " + oldValue + " 改为 " + newValue;
        }
        return label + "已修改";
    }

    private String labelOf(String fieldName) {
        return switch (fieldName) {
            case "steps" -> "测试步骤";
            case "precondition" -> "前置条件";
            case "expectedResult" -> "预期结果";
            default -> fieldName;
        };
    }

    /**
     * 截断摘要到库层列宽。
     *
     * <p>截断而不是拒绝：摘要是<strong>旁路信息</strong>，
     * 它超长不该让主流程失败。
     *
     * @param summary 摘要
     * @return 截断后的摘要
     */
    private String truncate(String summary) {
        if (summary.length() <= TestCaseVersion.MAX_SUMMARY_LENGTH) {
            return summary;
        }
        return summary.substring(0, TestCaseVersion.MAX_SUMMARY_LENGTH - 1) + "…";
    }
}
