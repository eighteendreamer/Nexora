package com.nexora.core.security.secret;

/**
 * 对称加解密端口（<strong>平台唯一的凭据加密实现</strong>）。
 *
 * <p>存在理由（实施文档 §57）：{@code server_credential}（M10）、
 * {@code pipeline_secret}（M14）、{@code database_credential}（M17）
 * 三类凭据必须走<strong>统一</strong>的 Secret Service。
 * 若各模块各写一份，「统一」就只是时间上的巧合 —— 谁先做谁拥有。
 *
 * <p><strong>为什么在 Core 而不是某个业务模块</strong>：
 * 三个消费方本来就依赖 Core，因此建在 Core 让「统一」在<strong>结构上</strong>成立；
 * 建在 M10 会让 M14（CI/CD）依赖 M10（服务器管理），<strong>方向错误</strong>。
 * 判据：<em>Core 里能放「所有人都需要且与业务无关的东西」</em> ——
 * 加解密符合（它不知道什么是「服务器」），业务模型不符合。
 *
 * <p><strong>⚠️ 本接口的实现<u>不做成自动生效的 Bean</u></strong>：
 * 由各消费模块的配置类<strong>显式声明</strong>。
 * 否则「新增一个 {@code @Configuration}」会让<strong>所有模块</strong>的启动
 * 都要求主密钥 —— 而 M10 未交付时，其余 9 个模块不该受任何影响。
 * 判据：<em>在共享层加东西时，先问「它会不会让不相关的模块多一个启动前提」</em>。
 *
 * <p><strong>实现约束</strong>（OWASP Cryptographic Storage Cheat Sheet）：
 * <ul>
 *   <li>必须用<strong>认证加密</strong>（GCM 或 CCM 为首选）；</li>
 *   <li>IV/nonce 必须由 {@code SecureRandom} 生成（<strong>禁用</strong>
 *       {@code Math.random()} / {@code java.util.Random}）；</li>
 *   <li>密钥必须与密文<strong>分离存储</strong>（密钥在环境变量，密文在库）；</li>
 *   <li>轮换时为每条数据标记密钥版本，并保留旧密钥以便解密旧数据。</li>
 * </ul>
 */
public interface SecretCipher {

    /**
     * 加密。
     *
     * <p>返回的密文是<strong>单一自包含串</strong>（格式见 {@link SecretFormat}）——
     * 而不是「nonce / 密文 / tag 三列」。
     * 理由（OWASP 原文）：三者封装成单块能<strong>减少「忘记存某一部分」的错误</strong>，
     * 且 nonce 与 tag <strong>不是机密</strong>，可与密文同处一地。
     *
     * @param plaintext 明文（非空）
     * @return 密文，形如 {@code v1:base64(nonce||ciphertext||tag)}
     * @throws SecretCipherException 明文为空，或加密失败
     */
    String encrypt(String plaintext);

    /**
     * 解密。
     *
     * @param ciphertext 密文（由 {@link #encrypt(String)} 产出）
     * @return 明文
     * @throws SecretCipherException 格式非法、密钥版本未知、认证失败（被篡改）
     */
    String decrypt(String ciphertext);

    /**
     * 当前主密钥的版本号。
     *
     * <p>调用方把它与密文一起存（{@code key_version} 列）——
     * 那是「查哪些行还用旧密钥」的依据，也是密钥轮换的前提。
     *
     * @return 形如 {@code v1} 的版本号
     */
    String currentKeyVersion();
}
