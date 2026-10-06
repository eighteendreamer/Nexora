package com.nexora.server.domain.model;

/**
 * 凭据状态（<strong>本模块唯一的状态机</strong>）。
 *
 * <pre>
 *   ACTIVE ──retire()──▶ RETIRED
 * </pre>
 *
 * <p>依据 {@code 02-domain-model.md} §3.3。
 * 合法边 <strong>1 条</strong>，非法组合 <strong>3 种</strong>（2 × 2 − 1，含自环）。
 *
 * <h2>⚠️ 没有反向边（{@code RETIRED → ACTIVE}）</h2>
 * <p>退役是<strong>不可逆</strong>的。
 * 「重新启用一个退役凭据」的语义是「我改主意了」——
 * 而正确做法是<strong>新建一个凭据</strong>，
 * 因为退役通常伴随「这个密钥可能已泄漏」的判断。
 * <p>允许反向边会让「退役」从<strong>一个决定</strong>退化成
 * <strong>一个开关</strong> —— 而审计里看到的那次退役就失去了意义。
 *
 * <h2>⚠️ 退役的前置条件：无 {@code ACTIVE} 的服务器引用</h2>
 * <p>若允许「有引用时退役」，那些服务器会在<strong>下一次连接时失败</strong> ——
 * 而失败发生在<strong>心跳任务里</strong>（后台、无人看着），
 * 表现为「服务器莫名变成 {@code OFFLINE}」，
 * 用户<strong>不会联想到是自己退役了凭据</strong>。
 * <p>因此 {@code ServerCredential.retire()} 在有引用时抛
 * {@code SERVER_CREDENTIAL_IN_USE}，且错误信息<strong>列出引用的服务器名</strong>
 * （而不是数量）—— 让用户知道要先去哪几台改。
 */
public enum CredentialStatus {

    /** 可用。可以被服务器引用，可以用于连接。 */
    ACTIVE,

    /** 已退役。<strong>终态</strong>，不可逆。 */
    RETIRED;

    /**
     * 是否可用于连接。
     *
     * <p>用 {@code ACTIVE} 的凭据去连服务器是<strong>必然失败</strong>的
     * （密钥可能已泄漏），因此写路径应当<strong>提前拒绝</strong>
     * （{@code SERVER_CREDENTIAL_RETIRED}），而不是等 SSH 认证失败 ——
     * 后者的报错是「认证失败」，看起来像「密码错了」。
     *
     * @return {@code true} 表示可用
     */
    public boolean isUsable() {
        return this == ACTIVE;
    }

    /**
     * 是否是终态。
     *
     * <p>{@code RETIRED} 是唯一的终态 —— 与 M09 的 {@code ARCHIVED} 同一形态。
     *
     * @return {@code true} 表示终态
     */
    public boolean isTerminal() {
        return this == RETIRED;
    }

    /**
     * 从库层的字符串还原。
     *
     * @param code 库层字符串
     * @return 枚举值
     * @throws IllegalArgumentException 取值未知
     */
    public static CredentialStatus fromCode(String code) {
        for (CredentialStatus status : values()) {
            if (status.name().equals(code)) {
                return status;
            }
        }
        throw new IllegalArgumentException("未知的凭据状态：" + code);
    }
}
