package com.nexora.project.application.query;

/**
 * 项目自定义字段读模型（定义 + 取值合并）。
 *
 * <p>对应 {@code 04-api-contract.md} §2.3 / §7.1。由 M04 的
 * {@code CustomFieldFacade.definitions(...)} 与 {@code .values(...)} 合并而成：
 * <strong>定义是权威、取值是数据</strong>，两者分开存（M04 的模型），合并只在读时做。
 *
 * <p><strong>只返回启用中的字段定义</strong>（§2.3）：停用的定义不再展示，
 * 但<strong>历史取值不删</strong>——删掉会让「这个项目曾经填过什么」无从追溯。
 * 因此停用字段的取值在本读模型里<strong>不出现</strong>，但它在库里仍在。
 *
 * <p><strong>{@code value} 是字符串</strong>：M04 只存不解释（决策 D14），
 * 类型语义由 {@code fieldType} + 调用方决定。转成数字 / 日期会让「类型定义改了之后
 * 老值解析失败」变成读接口的故障——而读不该因为一个字段的类型问题整体失败。
 *
 * @param fieldId  字段标识
 * @param code     字段编码
 * @param label    字段显示名
 * @param fieldType 字段类型（M04 的外部小写名，如 {@code decimal} / {@code user}）
 * @param value    取值，未填时为 {@code null}
 * @param required 是否必填
 * @param enabled  是否启用（当前读模型只含启用字段，保留该字段是为了让调用方
 *                 在将来「含停用字段」的变体里不必改结构）
 * @param sortOrder 排序序号
 */
public record ProjectCustomFieldView(
        long fieldId,
        String code,
        String label,
        String fieldType,
        String value,
        boolean required,
        boolean enabled,
        int sortOrder) {
}
