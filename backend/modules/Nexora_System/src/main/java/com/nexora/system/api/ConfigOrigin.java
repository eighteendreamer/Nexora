package com.nexora.system.api;

/**
 * 两级配置的取值来源（对外契约）。
 *
 * <p>必须与取值一起返回，不能只返回裸值：调用方要能区分
 * 「这个值是租户自己设的」与「这个值是继承平台默认的」。
 * 没有这个标记，管理界面改完租户配置后无法判断哪些是覆盖、哪些是继承，
 * 也就<strong>无法安全地「恢复默认」</strong>——他只能删掉再猜原来的值是什么。
 *
 * <p>本枚举与 {@code com.nexora.system.domain.model.ConfigOrigin} 一一对应，
 * 但刻意独立定义：api 包是对外契约，不允许把领域内部类型泄漏给其它模块。
 */
public enum ConfigOrigin {

    /** 命中了租户级配置。 */
    TENANT,

    /** 租户未配置，回落到平台默认。 */
    PLATFORM_DEFAULT
}
