package com.nexora.server.api;

/**
 * 服务器的对外快照（<strong>其它模块只能看到这个形状</strong>）。
 *
 * <h2>⚠️ 本快照<u>不含</u>任何凭据信息</h2>
 * <p>既不含 {@code encryptedSecret}（密文），也不含明文 ——
 * 连 {@code credentialId} 都只给标识（它是外键，不是秘密）。
 *
 * <p><strong>为什么消费方拿不到凭据是对的</strong>：
 * M11 / M12 / M13 / M15 都需要「连到那台机器」，但它们<strong>不应该自己解密凭据</strong> ——
 * 那会让「明文在哪」变成<strong>不可枚举的</strong>（每个消费方各有一份解密代码）。
 * <p>正确的路径是：消费方调用 M10 的<strong>执行类 facade</strong>
 * （{@code ServerCommandFacade}，第一版预留、随 M11 交付），
 * 由 M10 内部取明文、建连接、执行。
 *
 * <p>判据：<em>跨模块给「能做某件事的能力」，而不是给「做那件事的原料」。</em>
 *
 * @param id            服务器标识
 * @param tenantId      租户标识
 * @param name          服务器名称
 * @param host          地址（IPv4 / IPv6 / 域名）
 * @param port          SSH 端口
 * @param sshUser      SSH 用户名
 * @param environment  环境（{@code DEV} / {@code STAGING} / {@code PROD}）
 * @param onlineStatus  在线状态（{@code ONLINE} / {@code OFFLINE} / {@code UNKNOWN}）
 * @param groupId       分组标识，可为 {@code null}
 * @param credentialId  凭据标识（**只是标识，不是凭据**），可为 {@code null}
 * @param hasCredential 是否已配置凭据
 */
public record ServerSnapshot(
        long id,
        long tenantId,
        String name,
        String host,
        int port,
        String sshUser,
        String environment,
        String onlineStatus,
        Long groupId,
        Long credentialId,
        boolean hasCredential) {

    /**
     * 是否是生产环境。
     *
     * <p>⚠️ 消费方<strong>不应当自己写 {@code "PROD".equals(environment)}</strong> ——
     * 那会让「生产环境要额外小心」这条规则出现第二份实现。
     *
     * @return {@code true} 表示生产环境
     */
    public boolean isProduction() {
        return "PROD".equals(environment);
    }

    /**
     * 是否在线。
     *
     * <p>⚠️ {@code UNKNOWN} <strong>不是</strong>「离线」——
     * 「还没测」与「测了，失败」是两个不同的答案。
     *
     * @return {@code true} 仅当状态是 {@code ONLINE}
     */
    public boolean isOnline() {
        return "ONLINE".equals(onlineStatus);
    }

    /**
     * 是否已探测过（{@code UNKNOWN} 时为 {@code false}）。
     *
     * @return {@code true} 表示状态是 {@code ONLINE} 或 {@code OFFLINE}
     */
    public boolean isProbed() {
        return !"UNKNOWN".equals(onlineStatus);
    }
}
