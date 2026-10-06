package com.nexora.server.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.domain.ServerErrorCode;
import com.nexora.server.domain.model.CredentialType;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * 凭据策略（<strong>纯函数，不碰数据库、不碰网络</strong>）。
 *
 * <p>依据 {@code 02-domain-model.md} §6.1。
 *
 * <h2>⚠️ 为什么它是领域服务，而不是值对象的不变式</h2>
 * <p>它需要<strong>解析 SSH 公钥格式</strong>（{@code ssh-ed25519 AAAA... comment}），
 * 而那是<strong>格式解析</strong>，不是「某个值自身的性质」。
 *
 * <p><strong>与 M09 的刻意对照</strong>：
 * <table border="1">
 *   <caption>判据相同、结论相反</caption>
 *   <tr><th></th><th>M09 {@code TestCaseStepsPolicy}</th><th>M10 本类</th></tr>
 *   <tr><td>落点</td><td><strong>聚合的构造器</strong></td><td><strong>领域服务</strong></td></tr>
 *   <tr><td>理由</td><td>它是聚合的<strong>不变式</strong> →
 *       构造器是唯一无法绕过的位置</td>
 *       <td>凭据明文<strong>校验完就丢弃</strong>，
 *       它<strong>不是聚合的字段</strong></td></tr>
 * </table>
 * <p><strong>判据不变</strong>：<em>是聚合不变式的进构造器；不是的做成服务。</em>
 *
 * <h2>⚠️ 指纹算法是<u>用 {@code ssh-keygen} 实测校准</u>的</h2>
 * <p>不是凭记忆写的：
 * <pre>
 *   $ ssh-keygen -lf id_ed25519.pub
 *   256 SHA256:1hI8EVsLFPmYs/yTfVpeUIp7WDIDYKish4f6tJ1MrEU calibrate (ED25519)
 * </pre>
 * <p>算法：{@code SHA256:} + {@code base64(sha256(公钥 blob))}，
 * <strong>去掉 Base64 的 '=' 填充</strong>（43 字符，不是 44）。
 *
 * <p>⚠️ <strong>这个数字曾经写错（44）</strong>，而当时的测试用了
 * {@code Base64.getEncoder()}（也产出 44）——
 * <strong>测试与实现共享了同一个错误假设，测试全绿而真实指纹会被拒</strong>。
 * 校准用的 {@code ssh-keygen} 输出是唯一独立于两者的证据。
 */
public final class ServerCredentialPolicy {

    /** SSH 公钥行的形状：{@code <算法> <Base64> [注释]}。 */
    private static final Pattern PUBLIC_KEY_LINE =
            Pattern.compile("^\\s*(\\S+)\\s+([A-Za-z0-9+/]+={0,2})\\s*(.*)$");

    /** 支持的算法白名单。 */
    private static final java.util.Set<String> SUPPORTED_ALGORITHMS = java.util.Set.of(
            "ssh-ed25519", "ssh-ed448", "ssh-rsa",
            "ecdsa-sha2-nistp256", "ecdsa-sha2-nistp384", "ecdsa-sha2-nistp521",
            "sk-ssh-ed25519@openssh.com", "sk-ecdsa-sha2-nistp256@openssh.com");

    /** PEM 私钥的起始标记。 */
    private static final String PEM_PRIVATE_KEY_HEADER = "-----BEGIN";

    /** 密码的最小长度。 */
    private static final int PASSWORD_MIN_LENGTH = 1;

    /** 密码的最大长度（防超长输入打满内存）。 */
    private static final int PASSWORD_MAX_LENGTH = 512;

    private ServerCredentialPolicy() {
    }

    /**
     * 校验凭据的<strong>明文</strong>格式。
     *
     * <p>⚠️ 调用方必须在<strong>加密之前</strong>调用它，且<strong>校验完立刻丢弃明文</strong> ——
     * 本方法<strong>不返回也不保存</strong>任何东西。
     *
     * @param type      凭据类型
     * @param plaintext 明文
     * @throws NexoraException 格式不合法
     */
    public static void requireValidPlaintext(CredentialType type, String plaintext) {
        if (type == null) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID, "凭据类型不能为空");
        }
        if (plaintext == null || plaintext.isEmpty()) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID, "凭据内容不能为空");
        }
        if (type == CredentialType.SSH_KEY) {
            requirePrivateKey(plaintext);
        } else {
            requirePassword(plaintext);
        }
    }

    /**
     * 校验私钥格式。
     *
     * <p>⚠️ 只校验<strong>形状</strong>（含 PEM 头），
     * <strong>不校验它能不能解析</strong> ——
     * 解析是 MINA SSHD 的事（它支持 OpenSSH / PEM / PuTTY / OpenPGP 多种格式），
     * 而领域层<strong>不依赖 SSH 库</strong>。
     *
     * <p>真正解析不了时，失败发生在<strong>第一次连接</strong>，
     * 报错是「认证失败」—— 因此这里的形状校验是<strong>提前发现明显错误</strong>，
     * 不是完整校验。
     *
     * @param plaintext 私钥内容
     * @throws NexoraException 形状不对
     */
    private static void requirePrivateKey(String plaintext) {
        if (!plaintext.contains(PEM_PRIVATE_KEY_HEADER)) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID,
                    "SSH 私钥必须包含 PEM 头（-----BEGIN ...）");
        }
        if (!plaintext.contains("PRIVATE KEY")) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID,
                    "这不是一个私钥（看起来像公钥或证书）");
        }
    }

    /**
     * 校验密码格式。
     *
     * @param plaintext 密码
     * @throws NexoraException 长度不合法
     */
    private static void requirePassword(String plaintext) {
        if (plaintext.length() < PASSWORD_MIN_LENGTH) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID, "密码不能为空");
        }
        if (plaintext.length() > PASSWORD_MAX_LENGTH) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID,
                    "密码不能超过 " + PASSWORD_MAX_LENGTH + " 个字符");
        }
    }

    /**
     * 从 SSH 公钥行计算指纹。
     *
     * <p>输入形如：{@code ssh-ed25519 AAAAC3Nza... user@host}
     * （注释可省略）。
     *
     * @param publicKeyLine 公钥行
     * @return <strong>43 字符</strong>的 Base64 指纹（<strong>无 '=' 填充</strong>，与 OpenSSH 一致）
     * @throws NexoraException 格式不合法 / 算法不在白名单 / 解码后不是合法 blob
     */
    public static String fingerprintOf(String publicKeyLine) {
        if (publicKeyLine == null || publicKeyLine.isBlank()) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID, "公钥不能为空");
        }
        java.util.regex.Matcher matcher = PUBLIC_KEY_LINE.matcher(publicKeyLine.trim());
        if (!matcher.matches()) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID,
                    "公钥格式不合法（应为「算法 Base64 [注释]」）");
        }
        String algorithm = matcher.group(1);
        if (!SUPPORTED_ALGORITHMS.contains(algorithm)) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID,
                    "不支持的公钥算法：" + algorithm);
        }
        byte[] blob;
        try {
            blob = Base64.getDecoder().decode(matcher.group(2));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID, "公钥不是合法的 Base64");
        }
        if (blob.length == 0) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID, "公钥内容为空");
        }
        return fingerprintOfBlob(blob);
    }

    /**
     * 从已解码的 blob 计算指纹（<strong>OpenSSH 的算法</strong>）。
     *
     * <p>{@code base64(sha256(blob))} <strong>去 '=' 填充</strong>。
     *
     * @param blob 公钥 blob
     * @return 43 字符的 Base64
     */
    public static String fingerprintOfBlob(byte[] blob) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(blob);
            // ⚠️ 去填充 —— OpenSSH 的 SHA256: 格式不保留 '='（实测校准）
            return Base64.getEncoder().encodeToString(digest).replace("=", "");
        } catch (NoSuchAlgorithmException ex) {
            // JDK 必然提供 SHA-256；走不到这里
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID, "JVM 不支持 SHA-256", ex);
        }
    }
}
