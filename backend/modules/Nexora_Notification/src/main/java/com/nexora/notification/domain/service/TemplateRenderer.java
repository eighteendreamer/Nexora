package com.nexora.notification.domain.service;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 模板渲染（{@code 02-domain-model.md} §五 第 1 条 / {@code 01-module-design} D104）。
 *
 * <h2>⚠️ 只做变量替换，<u>不做模板语言</u></h2>
 * <p>占位符固定为 {@code ${name}}，<strong>只做字符串替换</strong>。
 *
 * <p>❌ <strong>不做</strong>：条件、循环、函数调用、表达式求值
 * （Thymeleaf / FreeMarker / SpEL）。
 *
 * <blockquote>
 * ⚠️ <strong>判据：模板<u>由租户管理员编辑</u>，而表达式求值等于「把模板变成代码」。</strong>
 * </blockquote>
 *
 * <h2>⚠️ 未声明的占位符<u>原样保留</u>（不报错、不替换成空）</h2>
 * <p>报错会让「模板里多写了一个 {@code $}」变成<strong>投递失败</strong>；
 * 替换成空会让用户看到「尊敬的 」这样的<strong>残句</strong>。
 *
 * <p>⚠️ 但<strong>聚合必须拦住残留的 {@code ${}}</strong>（{@code 02} §2.4 第 4 条）——
 * 两者<strong>不矛盾</strong>：渲染器不报错是为了给出<strong>可读的 400</strong>
 * （而不是「发出去了但内容是坏的」）。
 * 调用方用 {@link Rendered#missingVariables()} 构造那条 400 的消息。
 *
 * <h2>⚠️ 本类是纯函数：不做 I/O、不读配置、不依赖 Spring</h2>
 * <p>与 {@code ObjectKeyPolicy} 同形（{@code domain/service} 里的工具类）。
 *
 * <h2>⚠️⚠️ 一个真实的坑：{@code $} 与 {@code \} 在替换串里是特殊字符</h2>
 * <p>{@link Matcher#appendReplacement} 会把替换串里的 {@code $1} 当作<strong>分组引用</strong>、
 * {@code \} 当作转义 —— 因此「变量值里含 {@code $}」（例如价格 {@code $100}）
 * 会<strong>抛 {@code IllegalArgumentException} 或产出错乱的文本</strong>。
 * 必须用 {@link Matcher#quoteReplacement} 转义。
 */
public final class TemplateRenderer {

    /**
     * 占位符形状：{@code ${name}}，名字是标识符（字母/下划线开头）。
     *
     * <p>⚠️ 与 {@code 09-test-plan} 用例 165 的守卫<strong>同源</strong> ——
     * 那条守卫断言本常量就是这个形状（放宽它 = 悄悄支持了表达式）。
     */
    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([A-Za-z_][A-Za-z0-9_]*)}");

    /** 工具类，不实例化。 */
    private TemplateRenderer() {
        throw new AssertionError("工具类不可实例化");
    }

    /**
     * 渲染模板。
     *
     * @param template  模板正文
     * @param variables 变量表（<strong>值不可为 {@code null}</strong> —— 传空串表达「空值」）
     * @return 渲染结果（文本 + 未声明的变量名）
     * @throws NullPointerException 模板或变量表为 {@code null}
     */
    public static Rendered render(String template, Map<String, String> variables) {
        Objects.requireNonNull(template, "模板正文不可为空");
        Objects.requireNonNull(variables, "变量表不可为空");

        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuilder out = new StringBuilder(template.length());
        // ⚠️ 用 LinkedHashSet：缺失变量的报告顺序与它们在模板里出现的顺序一致（便于定位）
        Set<String> missing = new LinkedHashSet<>();

        while (matcher.find()) {
            String name = matcher.group(1);
            String value = variables.get(name);
            if (value == null) {
                // ⚠️ 未声明 → **原样保留**（D104）。注意要 quoteReplacement：
                //    `matcher.group(0)` 是 `${name}`，本身含 `$`
                matcher.appendReplacement(out, Matcher.quoteReplacement(matcher.group(0)));
                missing.add(name);
            } else {
                // ⚠️⚠️ quoteReplacement 不能省：值里可能有 `$`（价格）或 `\`（Windows 路径）
                matcher.appendReplacement(out, Matcher.quoteReplacement(value));
            }
        }
        matcher.appendTail(out);

        return new Rendered(out.toString(), missing);
    }

    /**
     * 渲染结果。
     *
     * <p>⚠️ 用一个结果对象而不是两个方法：文本与「缺了哪些变量」来自<strong>同一次扫描</strong>，
     * 分成两个方法会让调用方扫两遍，且两次扫描的参数必须一致
     * （不一致时会出现「文本里有残留但缺失列表是空的」这种自相矛盾的结果）。
     *
     * @param text             渲染后的文本（可能仍含未替换的占位符）
     * @param missingVariables 未声明的变量名（可能为空集）
     */
    public record Rendered(String text, Set<String> missingVariables) {

        /**
         * 紧凑构造器：防御性不可变。
         *
         * @param text             渲染后的文本
         * @param missingVariables 未声明的变量名
         */
        public Rendered {
            Objects.requireNonNull(text, "渲染结果不可为空");
            Objects.requireNonNull(missingVariables, "缺失变量集合不可为空");
            // ⚠️⚠️ **不能用 `Set.copyOf`** —— 它返回的是**哈希序**，
            //    会让「按出现顺序报告缺失变量」这条承诺静默失效
            //    （消息与界面提示的顺序每次运行都可能不同）。
            //    要保留顺序必须包一层 LinkedHashSet。
            missingVariables = Collections.unmodifiableSet(new LinkedHashSet<>(missingVariables));
        }

        /**
         * 是否全部变量都替换成功。
         *
         * @return 没有缺失变量时返回 {@code true}
         */
        public boolean complete() {
            return missingVariables.isEmpty();
        }

        /**
         * 缺失变量的逗号连接串（供 400 的消息使用）。
         *
         * @return 如 {@code name, content}；没有缺失时返回空串
         */
        public String missingSummary() {
            return String.join(", ", missingVariables);
        }
    }

    /**
     * 解析一段模板，取出它声明的全部变量名（供界面提示用）。
     *
     * @param template 模板正文
     * @return 变量名（按出现顺序，去重）
     */
    public static Set<String> declaredVariables(String template) {
        Objects.requireNonNull(template, "模板正文不可为空");
        Matcher matcher = PLACEHOLDER.matcher(template);
        Map<String, Boolean> ordered = new LinkedHashMap<>();
        while (matcher.find()) {
            ordered.putIfAbsent(matcher.group(1), Boolean.TRUE);
        }
        // ⚠️ 同 Rendered：**不用 Set.copyOf**（哈希序），要保留出现顺序
        return Collections.unmodifiableSet(ordered.keySet());
    }
}
