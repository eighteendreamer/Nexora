package com.nexora.core.common.response;

import java.util.Objects;

/**
 * 降级记录：说明本次响应<strong>因某个依赖模块不可用而降低了一部分能力</strong>。
 *
 * <p>对应 {@code Nexora_Project/04-api-contract.md} §1.6 的 {@code degradations} 数组元素。
 * 它描述的是<strong>一次成功的响应里缺失了哪部分数据、为什么缺失</strong>，
 * 而不是一个错误——请求本身成功了（{@code code = SUCCESS}），只是某几列为 {@code null}
 * 或某几项没渲染。
 *
 * <p><strong>为什么必须显式返回而不是只记日志</strong>：静默降级会让
 * 「组织模块挂了」表现为「企业名都是数字 / 全是 null」，而没有人知道为什么。
 * 前端拿到本记录才能给出「组织模块当前不可用」这类提示，
 * 而不是让用户以为「企业本来就没填名字」（{@code 01-module-design.md} §4.6.3）。
 *
 * <p><strong>三个字段的分工</strong>：
 *
 * <table border="1">
 *   <caption>字段语义</caption>
 *   <tr><th>字段</th><th>作用</th><th>示例</th></tr>
 *   <tr><td>{@code dependency}</td><td><strong>机器可读</strong>：哪个依赖不可用，供前端按模块聚合提示</td>
 *       <td>{@code organization}</td></tr>
 *   <tr><td>{@code impact}</td><td><strong>机器可读</strong>：降级影响了什么，取值是稳定常量（可被测试断言）</td>
 *       <td>{@code ORGANIZATION_NAME_UNAVAILABLE}</td></tr>
 *   <tr><td>{@code hint}</td><td><strong>面向用户</strong>：可直接展示的文案</td>
 *       <td>「组织模块当前不可用，企业名与成员姓名暂时无法解析」</td></tr>
 * </table>
 *
 * <p>{@code impact} 刻意用常量而不是自由文案：前端需要按它决定「提示还是隐藏」，
 * 而文案会随润色变化，用它做判定会在某次改文案时静默失效。
 *
 * @param dependency 不可用的依赖模块标识（如 {@code organization}），不可为空
 * @param impact     降级影响的稳定标识（如 {@code ORGANIZATION_NAME_UNAVAILABLE}），不可为空
 * @param hint       面向用户的提示文案，可为 {@code null}（前端自行按 {@code impact} 生成文案时）
 */
public record Degradation(String dependency, String impact, String hint) {

    /**
     * 构造降级记录并校验机器可读的两个标识。
     *
     * @throws NullPointerException 依赖标识或影响标识为空
     */
    public Degradation {
        Objects.requireNonNull(dependency, "依赖模块标识不能为空");
        Objects.requireNonNull(impact, "降级影响标识不能为空");
    }

    /**
     * 构造降级记录。
     *
     * @param dependency 依赖模块标识
     * @param impact     降级影响标识
     * @param hint       提示文案，可为 {@code null}
     * @return 降级记录
     */
    public static Degradation of(String dependency, String impact, String hint) {
        return new Degradation(dependency, impact, hint);
    }
}
