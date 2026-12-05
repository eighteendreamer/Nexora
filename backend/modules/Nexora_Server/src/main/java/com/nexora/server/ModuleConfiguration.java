package com.nexora.server;

import com.nexora.core.security.secret.AesGcmSecretCipher;
import com.nexora.core.security.secret.SecretCipher;
import com.nexora.core.security.secret.SecretCipherProperties;
import com.nexora.server.domain.service.CommandPolicy;
import com.nexora.server.infrastructure.ServerFileProperties;
import com.nexora.server.infrastructure.ServerOutboundProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Nexora_Server 模块装配。
 *
 * <h2>⚠️ 本类是本模块<u>唯一</u>会影响到已交付 9 个模块的地方（{@code 00-scope.md} D1）</h2>
 * <p>{@code SecretCipher} 的实现在 Core，但<strong>Core 刻意不把它做成自动装配的 bean</strong> ——
 * 由<strong>消费模块</strong>显式声明。
 *
 * <p><strong>为什么</strong>：若 Core 自动装配它，那么
 * 「新增一个 {@code @Configuration}」会让<strong>所有模块</strong>的启动都要求主密钥
 * （{@code AesGcmSecretCipher} 的构造器在主密钥缺失时 fail-fast）——
 * 而 M10 未交付时，其余 9 个模块<strong>不该受任何影响</strong>。
 *
 * <p>判据：<em>在共享层（Core）加东西时，先问「它会不会让不相关的模块多一个启动前提」。
 * 会 → 做成<strong>显式引入</strong>而不是<strong>自动装配</strong>。</em>
 *
 * <h2>⚠️ {@code @EnableConfigurationProperties} 也在这里</h2>
 * <p>{@code SecretCipherProperties} 的 {@code @ConfigurationProperties} 注解
 * 由<strong>本类</strong>启用（Core 不启用）—— 同理：
 * 启用它等于「要求主密钥」，而那不该是全局的。
 *
 * <h2>⚠️ 显式指定 bean 名</h2>
 * <p>每个模块都有一个 {@code ModuleConfiguration} 放在模块根包，
 * 默认 bean 名都是 {@code moduleConfiguration}，在同一应用上下文里会抛
 * {@code ConflictingBeanDefinitionException} 导致启动失败
 * （M02–M08 接入时都踩过）。因此这里显式写成 {@code serverModuleConfiguration}。
 *
 * <p>{@code proxyBeanMethods = false}：本类不调用自身的 {@code @Bean} 方法。
 *
 * <h2>⚠️ 本类只声明「需要被注入的」东西</h2>
 * <p>领域服务（{@code ServerCredentialPolicy}）是<strong>纯静态方法</strong>，
 * 不需要 bean。
 *
 * <p>⚠️ <strong>{@code CommandPolicy} 需要一个 bean</strong>，理由不是「它需要被注入」，
 * 而是<strong>它必须是一份共享的实例</strong>：
 * {@code 09-test-plan.md} 用例 223 断言「危险命令判定只有一处实现」，
 * 若每个调用方各自 {@code CommandPolicy.defaultPolicy()}，
 * 「平台与 Agent 策略同源」（{@code 00-scope.md} §2.3）就退化成了一句约定。
 *
 * <p>⚠️ <strong>「先声明 {@code @Bean}、后写实现」会让应用上下文启动失败</strong>
 * （M08 的 {@code ModuleConfiguration} 类注释逐字记录）——
 * 因此本类<strong>只声明已经存在的实现</strong>。
 */
@Configuration(value = "serverModuleConfiguration", proxyBeanMethods = false)
@EnableConfigurationProperties({
    SecretCipherProperties.class,
    ServerFileProperties.class,
    ServerOutboundProperties.class
})
@EnableScheduling
public class ModuleConfiguration {

    /**
     * 凭据加解密实现（<strong>平台唯一的 SecretCipher bean</strong>）。
     *
     * <p>⚠️ <strong>bean 名固定为 {@code nexoraSecretCipher}</strong> ——
     * M14（CI/CD 的 {@code pipeline_secret}）与 M17（{@code database_credential}）
     * 交付时<strong>复用这一个 bean</strong>，不各建一份。
     * 它们只需要在自己的配置类里注入它即可（Core 已经提供实现类）。
     *
     * <p>⚠️ <strong>主密钥缺失时本 bean 的创建会抛错</strong>（fail-fast），
     * 从而<strong>整个应用起不来</strong> —— 这是刻意的：
     * 降级为明文会让「忘记配密钥」变成一个<strong>静默的明文存储</strong>，
     * 而那是 §57 的第一条禁令。
     *
     * @param properties 凭据配置（主密钥来自环境变量 {@code NEXORA_SECRET_MASTER_KEY}）
     * @return 加解密实现
     */
    @Bean(name = "nexoraSecretCipher")
    public SecretCipher nexoraSecretCipher(SecretCipherProperties properties) {
        return new AesGcmSecretCipher(properties);
    }

    /**
     * 危险命令策略（<strong>平台唯一的 {@code CommandPolicy} 实例</strong>）。
     *
     * <p>⚠️ <strong>为什么它是 bean 而不是各处调用静态工厂</strong>：
     * 见类注释 —— 共享一个实例才能让「策略同源」成为<strong>可断言的事实</strong>
     * （{@code 09-test-plan.md} 用例 223）。
     *
     * <p>⚠️ <strong>它是<u>不可变</u>的</strong>（record + 不可变 {@code List}）——
     * 因此共享不会有并发问题。平台下发「收紧策略」时<strong>换的是这个 bean</strong>，
     * 而不是去改它的内容。
     *
     * @return 内置默认策略（§58 的九条，全部 {@code CONFIRM}）
     */
    @Bean(name = "nexoraCommandPolicy")
    public CommandPolicy nexoraCommandPolicy() {
        return CommandPolicy.defaultPolicy();
    }
}
