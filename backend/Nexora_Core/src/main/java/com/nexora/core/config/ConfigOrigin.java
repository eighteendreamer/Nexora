package com.nexora.core.config;

/**
 * 两级配置的取值来源（跨模块共享契约）。
 *
 * <p>必须与取值一起返回，不能只返回裸值：调用方要能区分
 * 「这个值是租户自己设的」与「这个值是继承平台默认的」。
 * 否则管理界面改完租户配置后，无法判断哪些是覆盖、哪些是继承，
 * 也就<strong>无法安全地「恢复默认」</strong>——他只能删掉再猜原来的值是什么。
 *
 * <p><strong>为什么放在 Core</strong>：「租户覆盖 / 平台默认」是<strong>全平台的两级配置语义</strong>，
 * 而不是某一个模块的内部概念。任何模块只要读取带回落语义的配置，就需要这个标记；
 * 放在业务模块里，其它模块要么依赖它的内部实现（破坏模块边界），
 * 要么各自复制一份同名枚举——后者一旦两份取值集合出现差异
 * （例如某一侧新增了「环境变量」来源），同一个值在不同模块就会被归到不同类别。
 * 因此本枚举与 {@link ResolvedConfig} 一并作为共享契约放在 Core。
 *
 * <p>本类型曾被 Nexora_System（M04）重复定义两份：
 * {@code com.nexora.system.domain.model.ConfigOrigin}（领域内部）
 * 与 {@code com.nexora.system.api.ConfigOrigin}（对外契约）。
 * 后者是为「api 包只依赖 JDK 类型」而自建的副本，两份实现完全相同、
 * 只能靠全限定名区分。上提 Core 后两份副本已删除，
 * api 与 domain 一律引用本类型——Core 是所有模块都能依赖的平台基础层，
 * api 包引用它不违反模块边界。
 */
public enum ConfigOrigin {

    /** 命中了租户级配置。 */
    TENANT,

    /** 租户未配置，回落到平台默认。 */
    PLATFORM_DEFAULT
}
