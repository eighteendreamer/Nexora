package com.nexora.server.domain.model;

/**
 * 凭据类型（<strong>只有两种</strong>）。
 *
 * <p>依据 {@code 02-domain-model.md} D1 与 §20 的业务清单。
 *
 * <table border="1">
 *   <caption>§20 的原文与取值</caption>
 *   <tr><th>§20 原文</th><th>取值</th></tr>
 *   <tr><td>「SSH Key」</td><td>{@code SSH_KEY}</td></tr>
 *   <tr><td>「密码凭据」</td><td>{@code PASSWORD}</td></tr>
 * </table>
 *
 * <h2>⚠️ 为什么不加 {@code SSH_CERTIFICATE}</h2>
 * <p>短时证书（从 CA 签发）也是「连服务器的方式」，现代运维平台多有支持 ——
 * 但它需要<strong>「CA 私钥托管 + 签发 + 续期」一整条链路</strong>，
 * 那是<strong>另一个模块的工作量</strong>。
 * <p>§20 <strong>没有列它</strong>，且它不是本模块的最小闭环。
 * <strong>不因为「现代运维平台都有」就加</strong> —— 登记为待办。
 *
 * <h2>⚠️ 为什么不加 {@code AGENT_TOKEN}</h2>
 * <p>Agent 的鉴权用<strong>平台下发的 token</strong>，方向是<strong>反的</strong>：
 * 平台发给 Agent（Agent 用它自证身份），而不是平台拿它去连服务器。
 * <p>因此它不属于「服务器凭据」这个概念。
 * （{@code 06-event-contract.md} §1.3 登记了它的设计，供 M05 补 {@code AGENT}
 * 的 {@code actorType} 时有出处。）
 *
 * <p><strong>判据</strong>：<em>凭据类型应当等于「平台用它去连服务器的方式」。</em>
 */
public enum CredentialType {

    /** SSH 私钥（含公钥指纹）。 */
    SSH_KEY,

    /** 密码。 */
    PASSWORD;

    /**
     * 是否需要用公钥指纹。
     *
     * <p>库层 {@code ck_server_credential_fingerprint_by_type} 与它同源：
     * {@code SSH_KEY} <strong>必须有</strong>指纹，{@code PASSWORD}
     * <strong>必须没有</strong>。
     *
     * <p>⚠️ 「{@code PASSWORD} 带指纹」与「{@code SSH_KEY} 不带指纹」都是
     * <strong>部分状态</strong> —— 它们能存进去，只在界面渲染时才暴露。
     *
     * @return {@code true} 表示需要指纹
     */
    public boolean requiresFingerprint() {
        return this == SSH_KEY;
    }

    /**
     * 从库层的字符串还原。
     *
     * @param code 库层字符串
     * @return 枚举值
     * @throws IllegalArgumentException 取值未知
     */
    public static CredentialType fromCode(String code) {
        for (CredentialType type : values()) {
            if (type.name().equals(code)) {
                return type;
            }
        }
        throw new IllegalArgumentException("未知的凭据类型：" + code);
    }
}
