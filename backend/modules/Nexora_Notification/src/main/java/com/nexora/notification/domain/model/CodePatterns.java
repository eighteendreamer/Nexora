package com.nexora.notification.domain.model;

import java.util.regex.Pattern;

/**
 * 「点分小写标识符」的形状定义（<strong>本模块唯一的一份</strong>）。
 *
 * <h2>⚠️ 为什么要有这个类</h2>
 * <p>同一条形状被<strong>三个</strong>值对象与<strong>两条</strong>库层 CHECK 使用：
 *
 * <table border="1">
 *   <caption>使用方</caption>
 *   <tr><th>使用方</th><th>用什么</th><th>库层对应</th></tr>
 *   <tr><td>{@link TemplateCode}</td><td>{@link #DOTTED}</td>
 *       <td>{@code ck_notification_template_code_format}</td></tr>
 *   <tr><td>{@link EventCode}</td><td>{@link #DOTTED}</td>
 *       <td>{@code ck_notification_workflow_event_format}</td></tr>
 *   <tr><td>{@link PreferenceCategory}</td><td>{@link #SEGMENT}</td>
 *       <td>{@code ck_notification_preference_category_format}</td></tr>
 * </table>
 *
 * ⚠️ 若三处各写一份正则，会在某天不一致 —— 而那时的症状是
 * 「<strong>模板建得出来、工作流存不进去</strong>」这类**跨表**的怪现象（{@code MEMORY.md} 1.12）。
 *
 * <p>⚠️ 本类是 <strong>package-private</strong>：它<strong>不是</strong>领域概念，
 * 只是「同一个形状」的家 —— 对外暴露它会让调用方以为它是一个值对象。
 *
 * <h2>⚠️ 与库层的关系</h2>
 * <p>库层的两条 CHECK 用的是<strong>逐字相同</strong>的正则。两层都要有，且<strong>不是重复</strong>：
 * 库层挡住「绕过领域层直接写库」，领域层给出<strong>可读的 400</strong>。
 */
final class CodePatterns {

    /**
     * 单段形状：小写字母开头，只含小写字母 / 数字 / 连字符。
     *
     * <p>⚠️ 不用 {@code \w}：它会放进下划线与大写 —— 而库层 CHECK 不放。
     */
    static final String SEGMENT = "[a-z][a-z0-9-]*";

    /**
     * 点分形状：<strong>至少两段</strong>（如 {@code task.assigned}）。
     *
     * <p>⚠️ 「至少两段」是刻意的：单段会让「模块」与「事件」无法区分，
     * 而 {@link PreferenceCategory} 恰恰<strong>只</strong>要单段 ——
     * 因此两者是<strong>两条</strong>规则，不是一个。
     */
    static final String DOTTED = SEGMENT + "(\\." + SEGMENT + ")+";

    /** 编译后的单段正则。 */
    static final Pattern SEGMENT_PATTERN = Pattern.compile("^" + SEGMENT + "$");

    /** 编译后的点分正则。 */
    static final Pattern DOTTED_PATTERN = Pattern.compile("^" + DOTTED + "$");

    /** 工具类，不实例化。 */
    private CodePatterns() {
        throw new AssertionError("工具类不可实例化");
    }
}
