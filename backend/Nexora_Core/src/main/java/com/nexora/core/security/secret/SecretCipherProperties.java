package com.nexora.core.security.secret;

import java.util.LinkedHashMap;
import java.util.Map;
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
     * <p>轮换时改成 {@code v2}、把新密钥配到 {@code master-key}，
     * 并把<strong>旧密钥挪进 {@link #previousKeys}</strong>（用它的原版本号）。
     * 于是「旧密文用旧密钥解、新密文用新密钥加密」同时成立，<strong>不需要停机重加密</strong>。
     *
     * <p>⚠️ 只改 {@code master-key} 而<strong>不配</strong> {@code previous-keys} 时，
     * 所有旧密文都会解不开（GCM 认证失败）—— 这正是 O-70 的现场形态。
     */
    private String keyVersion = "v1";

    /**
     * 旧密钥（**只用于解密**），键 = 版本号，值 = Base64 密钥。
     *
     * <p>轮换流程：把当前 {@code master-key} 的值挪到这里（用<u>它原本的版本号</u>），
     * 再把 {@code master-key} 换成新密钥、{@code key-version} 改成新版本号。
     * 于是「旧密文用旧密钥解、新密文用新密钥加密」同时成立，<b>不需要停机重加密</b>。
     *
     * <pre>
     *   nexora:
     *     secret:
     *       master-key: ${NEXORA_SECRET_MASTER_KEY}      # 新密钥
     *       key-version: v2
     *       previous-keys:
     *         v1: ${NEXORA_SECRET_MASTER_KEY_V1}          # 旧密钥，只解密
     * </pre>
     *
     * <p>⚠️ 为空时行为与「单密钥」完全一致（向后兼容）。
     */
    private Map<String, String> previousKeys = new LinkedHashMap<>();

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

    /**
     * 取旧密钥表（只用于解密）。
     *
     * @return 版本号 → Base64 密钥
     */
    public Map<String, String> getPreviousKeys() {
        return previousKeys;
    }

    /**
     * 设旧密钥表。
     *
     * @param previousKeys 版本号 → Base64 密钥
     */
    public void setPreviousKeys(Map<String, String> previousKeys) {
        this.previousKeys = previousKeys == null ? new LinkedHashMap<>() : previousKeys;
    }
}
