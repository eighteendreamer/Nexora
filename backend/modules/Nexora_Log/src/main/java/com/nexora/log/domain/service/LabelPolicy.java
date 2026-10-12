package com.nexora.log.domain.service;

import com.nexora.log.domain.model.SourceKind;
import java.util.Map;
import java.util.Set;

/**
 * 标签策略（{@code 02-domain-model.md} §七）—— <strong>读写同源，一处定义</strong>。
 *
 * <h2>⚠️⚠️ v1 的白名单只有<u>三个</u>标签</h2>
 * <p>标签 = Loki 的<strong>索引</strong>。把「行内容」（租户日志的任意字段）变成标签 =
 * 把<strong>租户的字段基数</strong>灌进平台索引（一个 {@code requestId} 就能打爆）。
 * 因此：
 * <ul>
 *   <li>JSON 字段一律<strong>查询侧</strong> {@code | json} 解析（v1 不做）；</li>
 *   <li>{@code unit}/{@code path}/{@code container} <strong>不做标签</strong>——
 *       它们已由 {@code source_id} 唯一决定，展示时回查源配置即可（一次批量查询）；</li>
 *   <li>⚠️ {@code application} 标签 v1 <strong>不打</strong>：M11 没有 {@code api} 包，
 *       平台拿不到「容器属于哪个应用」——<strong>不打一个自己算不准的标签</strong>。</li>
 * </ul>
 *
 * <p>⚠️ 写入侧（采集推 Loki 时打标签）与查询侧（翻译 LogQL 时用标签）都从这里取常量 ——
 * 「同一个规则只有一个可信实现」。
 */
public final class LabelPolicy {

    /** 服务器 id。 */
    public static final String LABEL_SERVER_ID = "server_id";

    /** 源 id。 */
    public static final String LABEL_SOURCE_ID = "source_id";

    /** 源类型（{@code SYSTEMD}/{@code FILE}/{@code DOCKER}）。 */
    public static final String LABEL_KIND = "kind";

    /** 白名单（**恰好三个** —— 守卫测试断言，见 {@code 09} 用例 747）。 */
    public static final Set<String> ALLOWED_LABELS =
            Set.of(LABEL_SERVER_ID, LABEL_SOURCE_ID, LABEL_KIND);

    private LabelPolicy() {
    }

    /**
     * 构造一条日志流的标签集（<strong>写入侧</strong>——推 Loki 时用）。
     *
     * <p>⚠️ 值一律用字符串（Loki 的标签值都是字符串；数字在查询侧按字符串匹配）。
     *
     * @param serverId 服务器 id
     * @param sourceId 源 id
     * @param kind     源类型
     * @return 标签集（恰好三个键）
     */
    public static Map<String, String> streamLabels(long serverId, long sourceId, SourceKind kind) {
        return Map.of(
                LABEL_SERVER_ID, String.valueOf(serverId),
                LABEL_SOURCE_ID, String.valueOf(sourceId),
                LABEL_KIND, kind.name());
    }
}
