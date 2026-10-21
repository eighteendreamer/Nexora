package com.nexora.plugin.domain.model;

/**
 * 扩展点（{@code 02} §4.1 —— <b>只读目录</b>）。
 *
 * <h2>⚠️ 没有 {@code create} 工厂</h2>
 * <p>加一个扩展点 = 有模块**声明**了它 = 改代码 + 改文档（{@code 02} §一）。
 * → 领域对象**不提供**创建路径，比「提供了再在注释里说别用」可靠（{@code MEMORY.md} 1.8④）。
 *
 * <p>⚠️ {@code builtin} 恒 {@code true}（v1 只有内置 7 个）；保留这个字段是为了
 * 将来能区分「用户新增的扩展点」，而 v1 没有那条路径。
 *
 * @param code        编码（如 {@code payment.provider}）
 * @param name        名称
 * @param description 说明
 * @param builtin     是否内置
 */
public record PluginExtensionPoint(
        ExtensionPointCode code, String name, String description, boolean builtin) {

    /** 名称/说明的长度上限（与库层列宽一致）。 */
    public static final int MAX_NAME_LENGTH = 100;

    /** 说明长度上限。 */
    public static final int MAX_DESCRIPTION_LENGTH = 500;

    /**
     * 从持久化恢复。
     *
     * @param code        编码
     * @param name        名称
     * @param description 说明
     * @param builtin     是否内置
     * @return 扩展点
     */
    public static PluginExtensionPoint restore(
            String code, String name, String description, boolean builtin) {
        return new PluginExtensionPoint(
                ExtensionPointCode.of(code),
                name == null ? "" : name,
                description == null ? "" : description,
                builtin);
    }
}
