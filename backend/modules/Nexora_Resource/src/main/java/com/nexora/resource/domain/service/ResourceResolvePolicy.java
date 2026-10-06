package com.nexora.resource.domain.service;

import com.nexora.resource.domain.model.ApplicationKey;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * 「应用 → 项目」的<strong>建议</strong>规则（{@code 02-domain-model.md} §6）。
 *
 * <h2>⚠️⚠️ 它产出的是<u>建议</u>，不是决定</h2>
 * <p>「这个容器属于哪个项目」是一个<strong>业务判断</strong> ——
 * 平台无法从 {@code docker ps} 的输出了解「这是哪个团队在做的哪个项目」。
 * 试图自动推（比如按名字前缀匹配）会得到<strong>看起来对但偶尔错</strong>的结果，
 * 而「偶尔错」比「不推」更坏：<strong>用户会信任它</strong>。
 *
 * <p>因此本类只产出建议，<strong>用户的确认才是决定</strong>
 * （{@code ResourceApplication.confirmLink}）。
 *
 * <h2>⚠️⚠️ 它是<u>读时</u>被调用的（不是发现时）</h2>
 * <p>因为建议需要「<strong>用户可见的</strong>项目」—— 而发现跑在
 * <strong>没有用户上下文的后台线程</strong>上（{@code 04-api-contract} §1.3）。
 * <p>⚠️ 这也是「建议<strong>不落库</strong>」的直接原因
 * （{@code 02-domain-model} §3.1）：
 * <strong>存下来的 = 用户的决定；算出来的 = 平台的推断。</strong>
 *
 * <h2>⚠️ 规则的<u>顺序</u>有意义（先匹配先返回）</h2>
 * <p>与 M10 的 {@code CommandPolicy} 同形 —— 规则是 {@code List} 不是 {@code Set}。
 * <p>一个应用名同时等于项目 A 的 {@code code} 与项目 B 的 {@code name} 时，
 * <strong>返回规则 1 的结果（A）</strong>。
 *
 * <h2>⚠️ 本类是纯函数</h2>
 * <p>不碰数据库、不读线程上下文 —— 因此可以被<strong>逐条断言</strong>。
 */
public final class ResourceResolvePolicy {

    /** 工具类，不实例化。 */
    private ResourceResolvePolicy() {
    }

    /** 建议的可信度。 */
    public enum Confidence {
        /** 精确匹配（规则 1 / 2）。 */
        HIGH,
        /** 规范化匹配或域名匹配（规则 3 / 4）。 */
        MEDIUM,
        /** 推不出来 —— **不产出建议**。 */
        NONE
    }

    /**
     * 一个候选项目（**已经按可见性过滤过**）。
     *
     * @param id   项目标识
     * @param code 项目编码
     * @param name 项目名称
     */
    public record ProjectBrief(long id, String code, String name) {
    }

    /**
     * 一条建议。
     *
     * @param suggestedProjectId 建议的项目
     * @param reason             <strong>必须可读</strong> ——
     *                           它是用户能否<strong>信任</strong>这条建议的唯一依据
     * @param confidence         可信度
     */
    public record ResolveSuggestion(long suggestedProjectId, String reason, Confidence confidence) {
    }

    /**
     * 产出一条建议。
     *
     * @param key         应用身份（{@code compose:<名>} / {@code container:<名>}）
     * @param serverNames 该应用下的 Nginx {@code server_name}（可为空列表）
     * @param candidates  候选项目（**已按可见性过滤**）
     * @return 建议；推不出来时为空
     */
    public static Optional<ResolveSuggestion> suggest(
            ApplicationKey key, List<String> serverNames, List<ProjectBrief> candidates) {
        if (key == null || candidates == null || candidates.isEmpty()) {
            return Optional.empty();
        }
        String applicationName = key.namePart();

        // ── 规则 1：应用名 **等于** 项目 code（精确）────────────────
        for (ProjectBrief project : candidates) {
            if (applicationName.equals(project.code())) {
                return Optional.of(new ResolveSuggestion(
                        project.id(),
                        "应用名与项目编码「" + project.code() + "」完全相同",
                        Confidence.HIGH));
            }
        }

        // ── 规则 2：应用名 **等于** 项目 name（精确）────────────────
        for (ProjectBrief project : candidates) {
            if (applicationName.equals(project.name())) {
                return Optional.of(new ResolveSuggestion(
                        project.id(),
                        "应用名与项目名称「" + project.name() + "」完全相同",
                        Confidence.HIGH));
            }
        }

        // ── 规则 3：规范化后相同（**只在这一条做规范化**）──────────
        String normalized = normalize(applicationName);
        if (!normalized.isEmpty()) {
            for (ProjectBrief project : candidates) {
                if (normalized.equals(normalize(project.code()))) {
                    return Optional.of(new ResolveSuggestion(
                            project.id(),
                            "应用名「" + applicationName + "」与项目编码「" + project.code()
                                    + "」规范化后相同",
                            Confidence.MEDIUM));
                }
            }
        }

        // ── 规则 4：域名的**第一个标签**与项目 code 相同 ────────────
        if (serverNames != null) {
            for (String serverName : serverNames) {
                String label = firstLabel(serverName);
                if (label == null || label.isEmpty()) {
                    continue;
                }
                for (ProjectBrief project : candidates) {
                    if (label.equals(project.code())) {
                        return Optional.of(new ResolveSuggestion(
                                project.id(),
                                "域名「" + serverName + "」的第一个标签与项目编码「"
                                        + project.code() + "」相同",
                                Confidence.MEDIUM));
                    }
                }
            }
        }

        // ── 规则 5：推不出来 → **不产出建议** ───────────────────────
        // ⚠️ 空建议比错建议好：用户会把一条「没有建议」当成「系统认为没有」
        return Optional.empty();
    }

    /**
     * 规范化：转小写并去掉 {@code -} 与 {@code _}。
     *
     * <p>⚠️ <strong>只用于规则 3</strong>，不用于规则 1 / 2（那两条是精确匹配）——
     * 否则「{@code a-b} 与 {@code ab} 相同」这条宽松规则会渗透到精确匹配上，
     * 而那会让规则 1 的「完全相同」这个理由<strong>变成假的</strong>。
     *
     * @param value 原值（可为 {@code null}）
     * @return 规范化结果
     */
    public static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return value.trim().toLowerCase(Locale.ROOT).replace("-", "").replace("_", "");
    }

    /**
     * 取域名的<strong>第一个标签</strong>。
     *
     * <p>⚠️ 本稿初稿把这一步写成「一级域名」，那是<strong>用词不准</strong>：
     * {@code app.example.com} 的第一个标签是 {@code app}（不是 {@code example}）。
     * <p>用词不准会让两个人实现出两种 —— 与 M09 的「15 个权限点」同源。
     *
     * <p>⚠️ 对通配符（{@code *.example.com}）与正则返回 {@code null} ——
     * <strong>它们不参与匹配</strong>：通配符的第一个标签是 {@code *}（无信息量）。
     *
     * @param serverName server_name
     * @return 第一个标签；不是普通域名时返回 {@code null}
     */
    public static String firstLabel(String serverName) {
        if (serverName == null || serverName.isBlank()) {
            return null;
        }
        String trimmed = serverName.trim();
        // 通配符与正则不参与匹配
        if (trimmed.startsWith("*") || trimmed.startsWith("~") || trimmed.equals("_")) {
            return null;
        }
        int dot = trimmed.indexOf('.');
        String label = dot < 0 ? trimmed : trimmed.substring(0, dot);
        return label.toLowerCase(Locale.ROOT);
    }
}
