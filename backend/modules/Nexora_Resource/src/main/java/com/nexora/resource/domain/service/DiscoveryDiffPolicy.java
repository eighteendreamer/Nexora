package com.nexora.resource.domain.service;

import com.nexora.resource.domain.model.DiscoveryChangeType;
import com.nexora.resource.domain.model.ResourceType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 差异判定（{@code 02-domain-model.md} §七）。
 *
 * <h2>⚠️⚠️ 本类最要紧的一条：<u>相对时间字段绝不能进判定</u></h2>
 * <p>容器的 {@code statusText}（{@code Up 2 days}）与镜像的 {@code createdSince}
 * （{@code 2 weeks ago}）<strong>每天都在变</strong>。
 * <p>把它们算进「关键字段」，每次发现都会产出<strong>满屏的假 {@code CHANGED}</strong> ——
 * 而用户看到「所有容器都变了」时的第一反应是<strong>不信任这个功能</strong>。
 *
 * <p><strong>判据：进差异判定的字段必须是「绝对量」，不能是「相对时间」或「人读措辞」。</strong>
 *
 * <h2>⚠️ 关键字段由<u>调用方</u>提供（按类型不同）</h2>
 * <p>本类只做「比较」，不知道每类资源的语义 ——
 * 那是解析层（{@code DiscoveryCommandCatalog}）的事。
 * <p>⚠️ 这样做的代价是「关键字段的定义散在调用点」，
 * 因此 {@code 09-test-plan} 用例 101–110 <strong>逐类断言</strong>它们。
 *
 * <h2>⚠️ 本类是纯函数</h2>
 * <p>输入是两组「自然键 → 可比较快照」，输出是差异列表。
 * 不碰数据库、不读线程上下文。
 */
public final class DiscoveryDiffPolicy {

    /** 工具类，不实例化。 */
    private DiscoveryDiffPolicy() {
    }

    /**
     * 一个可比较的资源快照。
     *
     * @param naturalKey  自然键（**容器是 id 不是名字**，见 {@code 00-scope} D4）
     * @param displayName 给人看的名字
     * @param keyFields   **关键字段**（已由调用方按类型筛过）——
     *                    ⚠️ <strong>不含</strong>相对时间与人读措辞
     */
    public record DiffableResource(
            String naturalKey, String displayName, Map<String, String> keyFields) {
    }

    /**
     * 一个字段的变化。
     *
     * @param from 原值
     * @param to   新值
     */
    public record FieldChange(String from, String to) {
    }

    /**
     * 一条差异。
     *
     * @param resourceType  资源类型
     * @param changeType    变化类型
     * @param naturalKey    自然键
     * @param displayName   展示名
     * @param changedFields {@code CHANGED} 时的字段变化；{@code ADDED} / {@code REMOVED} 时为 {@code null}
     */
    public record Change(
            ResourceType resourceType,
            DiscoveryChangeType changeType,
            String naturalKey,
            String displayName,
            Map<String, FieldChange> changedFields) {
    }

    /**
     * 计算差异。
     *
     * @param resourceType 资源类型
     * @param previous     上一轮的快照（自然键 → 快照）
     * @param current      本轮的快照
     * @return 差异列表（顺序稳定：先 ADDED、再 REMOVED、最后 CHANGED）
     */
    public static List<Change> diff(
            ResourceType resourceType,
            Map<String, DiffableResource> previous,
            Map<String, DiffableResource> current) {
        Map<String, DiffableResource> before = previous == null ? Map.of() : previous;
        Map<String, DiffableResource> after = current == null ? Map.of() : current;

        List<Change> changes = new ArrayList<>();

        // ── ADDED：本轮有、上轮没有 ───────────────────────────────
        for (Map.Entry<String, DiffableResource> entry : after.entrySet()) {
            if (!before.containsKey(entry.getKey())) {
                changes.add(new Change(
                        resourceType, DiscoveryChangeType.ADDED,
                        entry.getKey(), entry.getValue().displayName(), null));
            }
        }

        // ── REMOVED：上轮有、本轮没有 ─────────────────────────────
        for (Map.Entry<String, DiffableResource> entry : before.entrySet()) {
            if (!after.containsKey(entry.getKey())) {
                changes.add(new Change(
                        resourceType, DiscoveryChangeType.REMOVED,
                        entry.getKey(), entry.getValue().displayName(), null));
            }
        }

        // ── CHANGED：两边都有但关键字段变了 ───────────────────────
        for (Map.Entry<String, DiffableResource> entry : after.entrySet()) {
            DiffableResource oldOne = before.get(entry.getKey());
            if (oldOne == null) {
                continue;
            }
            DiffableResource newOne = entry.getValue();
            Map<String, FieldChange> fieldChanges = compareFields(oldOne, newOne);
            if (!fieldChanges.isEmpty()) {
                changes.add(new Change(
                        resourceType, DiscoveryChangeType.CHANGED,
                        entry.getKey(), newOne.displayName(), fieldChanges));
            }
        }

        return changes;
    }

    /**
     * 比较两个快照的<strong>关键字段</strong>。
     *
     * <p>⚠️ 只比较 <strong>本轮快照里出现的</strong>字段 ——
     * 这样「上一轮有的字段本轮不再采集」不会产生一个假变化
     * （它只表现为「不再比较该字段」）。
     *
     * @param oldOne 上一轮
     * @param newOne 本轮
     * @return 变化的字段；无变化时为空 Map
     */
    private static Map<String, FieldChange> compareFields(
            DiffableResource oldOne, DiffableResource newOne) {
        Map<String, FieldChange> changes = new LinkedHashMap<>();
        for (Map.Entry<String, String> field : newOne.keyFields().entrySet()) {
            String newValue = field.getValue();
            String oldValue = oldOne.keyFields().get(field.getKey());
            if (!Objects.equals(oldValue, newValue)) {
                changes.put(field.getKey(), new FieldChange(oldValue, newValue));
            }
        }
        return changes;
    }
}
