package com.nexora.core.security.secret;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 凭据加解密的配置。
 *
 * <p>对应 {@code application.yml} 的：
 * <pre>
 *   nexora:
 *     secret:
 *       master-key: ${NEXORA_SECRET_MASTER_KEY}
 *       key-version: v1
 * </pre>
 *
 * <p><strong>⚠️ 主密钥只从环境变量读，且没有默认值</strong>（{@code 00-scope} §2.5）：
 * <ul>
 *   <li>放 {@code application.yml} 会<strong>直接违反 §57「不放 Git」</strong>（yml 在仓库里）；</li>
 *   <li>放数据库是<strong>循环</strong> —— 保护 A 的密钥存在 A 保护的库里；</li>
 *   <li>外部 KMS / Vault 最正确，但<strong>第一阶段不引入新基础设施</strong>
 *       （§66 的 MVP 不含它）—— {@link SecretCipher} 只有三个方法，
 *       将来换成 Vault 不需要改任何调用方。</li>
 * </ul>
 *
 * <p><strong>⚠️ 缺失时应用启动失败（fail-fast），不降级为明文。</strong>
 * 降级会让「忘记配密钥」变成一个<strong>静默的明文存储</strong> ——
 * 而那是 §57 的第一条禁令。
 *
 * <p>⚠️ <strong>本类不做成自动生效的配置</strong>：
 * {@code @EnableConfigurationProperties(SecretCipherProperties.class)}
 * 由<strong>消费模块</strong>（M10）的配置类声明。
 * 否则「Core 新增一个配置类」会让所有模块的启动都要求主密钥。
 *
 * @see SecretCipher
 */
@ConfigurationProperties(prefix = "nexora.secret")
public class SecretCipherProperties {

    /**
     * 主密钥（Base64 编码的 32 字节）。
     *
     * <p>无默认值 —— 由 {@link AesGcmSecretCipher} 的构造器校验并 fail-fast。
     */
    private String masterKey;

    /**
     * 当前密钥版本，默认 {@code v1}。
     *
     * <p>轮换时改成 {@code v2} 并配置新的 {@code master-key}；
     * 旧密钥需<strong>保留</strong>以便解密旧数据（本阶段不做多密钥，
     * 但密文头已带版本，因此轮换在将来是<strong>数据迁移</strong>而不是<strong>结构变更</strong>）。
     */
    private String keyVersion = "v1";

    /**
     * 取主密钥。
     *
     * @return 主密钥（可能为 {@code null}）
     */
    public String getMasterKey() {
        return masterKey;
    }

    /**
     * 设主密钥。
     *
     * @param masterKey 主密钥
     */
    public void setMasterKey(String masterKey) {
        this.masterKey = masterKey;
    }

    /**
     * 取当前密钥版本。
     *
     * @return 版本号
     */
    public String getKeyVersion() {
        return keyVersion;
    }

    /**
     * 设当前密钥版本。
     *
     * @param keyVersion 版本号
     */
    public void setKeyVersion(String keyVersion) {
        this.keyVersion = keyVersion;
    }
}
