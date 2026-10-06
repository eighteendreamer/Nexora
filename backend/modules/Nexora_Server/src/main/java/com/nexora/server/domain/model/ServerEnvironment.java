package com.nexora.server.domain.model;

/**
 * 服务器环境（<strong>三值</strong>）。
 *
 * <p>依据 {@code 02-domain-model.md} §2.1 与 {@code 00-scope.md} D5。
 *
 * <p><strong>⚠️ 它是 {@code Server} 的一个字段，不是独立聚合。</strong>
 * 「环境」是<strong>服务器的属性</strong>（dev / staging / prod），
 * 不是可以跨服务器复用的实体。
 * 做成聚合会让「改一个环境名要更新 N 台服务器」成为一次<strong>批量写</strong> ——
 * 而 §20 没有这个需求。
 *
 * <p><strong>⚠️ 它是单值，不是多值</strong>：
 * 列表查询的 {@code environment} 参数<strong>不接受逗号分隔的多值</strong>
 * （{@code 04-api-contract.md} §2.1）。多值会返回 400 ——
 * 与 M09 的 {@code status} 同一处理。
 *
 * <p><strong>取值是暂定的</strong>：实施文档 §20 只说「Environment」，
 * 没给取值集合。本枚举取 {@code DEV} / {@code STAGING} / {@code PROD}
 * （{@code 00-scope.md} §7.3 的需确认项 2）。
 * <strong>改取值需要同步改库层的 {@code ck_server_environment}</strong>。
 */
public enum ServerEnvironment {

    /** 开发环境。 */
    DEV,

    /** 预发 / 灰度环境。 */
    STAGING,

    /** 生产环境。<strong>删除这类服务器需要二次确认。</strong> */
    PROD;

    /**
     * 是否是生产环境。
     *
     * <p>用于「删除需要二次确认」与界面的醒目配色。
     *
     * <p>⚠️ <strong>本方法刻意只有一处调用点</strong>（{@code ServerWriteSupport}
     * 的删除确认）。若在多处各写一遍 {@code == PROD}，
     * 「生产环境要额外小心」这条规则就有了<strong>多份实现</strong> ——
     * 而它们会在某次「顺手给 STAGING 也加上」时<strong>分叉且不报错</strong>。
     *
     * @return {@code true} 表示生产环境
     */
    public boolean isProduction() {
        return this == PROD;
    }

    /**
     * 从库层的字符串还原。
     *
     * @param code 库层字符串
     * @return 枚举值
     * @throws IllegalArgumentException 取值未知
     */
    public static ServerEnvironment fromCode(String code) {
        for (ServerEnvironment environment : values()) {
            if (environment.name().equals(code)) {
                return environment;
            }
        }
        throw new IllegalArgumentException("未知的服务器环境：" + code);
    }
}
