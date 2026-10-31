package com.nexora.notification.domain.model;

/**
 * Provider 的凭据<strong>密文</strong>（{@code OPEN-DECISIONS.md} O-49）。
 *
 * <h2>⚠️⚠️ 它装的是<u>密文</u>，不是明文，也<u>不进</u> {@link ProviderConfig}</h2>
 * <p>{@code ProviderConfig} 的分量被守卫钉死为<strong>两个</strong>
 * （{@code settings} + {@code credentialRef}，见 {@code 02} §七 第 5 条的反射守卫）——
 * 那条不变式的本意是「配置对象里不许出现凭据」，而不是「凭据不许存在」。
 * 凭据以<strong>密文</strong>的形式独立传递：聚合不持有它，配置不携带它，
 * 只有「真正要连出去的那一刻」（{@code SmtpChannelTransport}）才解一次。
 *
 * <h2>⚠️ 为什么单独包一个 record 而不是传 {@code String}</h2>
 * <p>因为要重写 {@link #toString()}：凭据材料<strong>绝不能</strong>因为
 * 「有人打了条日志 / 断言失败打印了对象」而出现在日志里（{@code 02} §2.2）。
 * 传裸 {@code String} 做不到这一点 —— 任何 {@code log.debug("...{}", secret)} 都会泄漏。
 *
 * <h2>⚠️ 解密失败不能降级成「当作没有凭据」</h2>
 * <p>主密钥轮换 / 密文损坏时，降级会让「配置了认证」变成<strong>匿名裸连</strong>，
 * 而投递结果是<strong>成功</strong>的 —— 看起来一切正常。
 * 因此调用方必须把解密失败转成 {@code unavailable}（不重试，等运维修），
 * 见 {@code SmtpChannelTransport}。
 *
 * @param ciphertext 密文（{@code SecretCipher} 产出）；{@code null} 表示<strong>没有配置凭据</strong>
 */
public record ProviderSecret(String ciphertext) {

    /**
     * 「没有凭据」。
     *
     * @return 空凭据
     */
    public static ProviderSecret none() {
        return new ProviderSecret(null);
    }

    /**
     * 由密文构造。
     *
     * @param ciphertext 密文；空白串按「没有凭据」处理
     * @return 凭据
     */
    public static ProviderSecret ofNullable(String ciphertext) {
        if (ciphertext == null || ciphertext.isBlank()) {
            return none();
        }
        return new ProviderSecret(ciphertext);
    }

    /**
     * 是否配置了凭据。
     *
     * @return 有密文时返回 {@code true}
     */
    public boolean configured() {
        return ciphertext != null && !ciphertext.isBlank();
    }

    /**
     * ⚠️ <strong>刻意不输出密文</strong>：日志、断言失败信息、异常链都会调用它。
     *
     * @return 不含密文的描述
     */
    @Override
    public String toString() {
        return configured() ? "ProviderSecret[已配置]" : "ProviderSecret[无]";
    }
}
