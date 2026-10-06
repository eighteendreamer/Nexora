package com.nexora.server.domain.repository;

import com.nexora.server.domain.model.CredentialType;

/**
 * 凭据明文的<strong>取用端口</strong>（领域层与加解密之间的边界）。
 *
 * <h2>⚠️ 为什么需要这个端口，而不是直接调 Core 的 {@code SecretCipher}</h2>
 * <p>领域层<strong>不依赖加解密实现</strong>（{@code 01-module-design.md} 的分层）。
 * 若领域层直接调 {@code SecretCipher}，它会依赖 Core 的
 * {@code security.secret} 包 —— 那是<strong>基础设施能力</strong>，
 * 而不是领域概念。
 *
 * <p>更重要的理由：<strong>这个接口让「明文只在一处出现」成为结构上的事实</strong>。
 * 全仓只有<strong>一个</strong>实现类（在 {@code infrastructure} 层），
 * 它内部调 {@code SecretCipher.decrypt}。
 * 因此「明文在哪」这个问题的答案是<strong>可枚举的</strong>。
 *
 * <h2>⚠️ 本端口的方法返回明文 —— 调用方必须立刻用掉并丢弃</h2>
 * <p>三条纪律（{@code 00-scope.md} §2.2）：
 * <ol>
 *   <li><strong>不写日志</strong>：明文的 {@code toString()} 不可信，
 *       因此本端口返回的是 {@code String}，调用方<strong>不得</strong>把它拼进日志；</li>
 *   <li><strong>不进响应</strong>：响应 DTO 里<strong>没有</strong>承载明文的字段
 *       （「不存在」比「置空」强）；</li>
 *   <li><strong>不进审计</strong>：审计载荷里只有凭据的<em>标识与类型</em>。</li>
 * </ol>
 *
 * <p><strong>为什么要写成接口而不是「一个工具方法」</strong>：
 * 接口的形状让「谁可以取明文」成为<strong>可被架构测试断言的</strong>事实 ——
 * 见 {@code 09-test-plan.md} 的架构测试（只有 {@code infrastructure} 层能 import 本接口的实现）。
 */
public interface ServerSecretPort {

    /**
     * 解密凭据，返回明文。
     *
     * <p>⚠️ <strong>调用方必须在最短的生命周期内用掉并丢弃返回值。</strong>
     * 本方法<strong>不做缓存</strong> —— 缓存明文会让「明文在内存里活了多久」
     * 变成不可控的。
     *
     * @param ciphertext 密文（来自 {@code ServerCredential.encryptedSecret()}）
     * @param keyVersion 主密钥版本（用于校验密文与当前密钥是否匹配）
     * @return 明文
     * @throws com.nexora.core.common.exception.NexoraException 解密失败（密文损坏 / 密钥版本不匹配）
     */
    String decrypt(String ciphertext, String keyVersion);

    /**
     * 加密明文，返回密文。
     *
     * <p>⚠️ 调用方<strong>必须在调用后立刻丢弃明文</strong>。
     *
     * @param plaintext 明文
     * @return 加密结果（密文 + 主密钥版本，<strong>两者必须一起写库</strong>）
     */
    EncryptedSecret encrypt(String plaintext);

    /**
     * 校验凭据明文的格式（在加密之前）。
     *
     * <p>⚠️ 本方法存在的理由：<strong>加密是不可逆的</strong> ——
     * 把一个格式错误的私钥加密存进去之后，
     * 失败要到<strong>第一次连接</strong>才会暴露（报错是「认证失败」，
     * 看起来像密码错了）。
     *
     * @param type      凭据类型
     * @param plaintext 明文
     */
    void requireValidPlaintext(CredentialType type, String plaintext);

    /**
     * 加密结果。
     *
     * <p>⚠️ <strong>两个字段必须一起写库</strong>（{@code 03-database-design.md} §4.5）：
     * 密文头里有版本（自描述），{@code keyVersion} 列用于运维查「哪些行还用旧密钥」。
     * 这处冗余<strong>是安全的</strong>，因为两者由<strong>同一个返回值</strong>写入 ——
     * 它们<strong>不可能分叉</strong>（分叉需要有人绕过 {@link #encrypt(String)} 手工拼 SQL）。
     *
     * @param ciphertext 密文（{@code v<版本>:base64(...)}）
     * @param keyVersion 主密钥版本
     */
    record EncryptedSecret(String ciphertext, String keyVersion) {
    }
}
