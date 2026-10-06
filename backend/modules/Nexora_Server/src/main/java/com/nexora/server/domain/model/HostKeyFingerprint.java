package com.nexora.server.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.domain.ServerErrorCode;
import java.time.Instant;
import java.util.Base64;

/**
 * 主机密钥指纹（{@code 02-domain-model.md} §4.5）。
 *
 * <p><strong>⚠️ 只存指纹，不存公钥。</strong>
 * 指纹是<strong>单向的</strong>，即使库被读也无法伪造主机密钥；
 * 而存公钥虽然也能校验，但会让「密钥材料」多一份副本。
 * <p>（{@code known_hosts} 存的是公钥，因为它要<strong>用于校验</strong>；
 * 我们存指纹即可 —— 校验由 SSH 库在连接时做，我们只负责<strong>比对结果</strong>。）
 *
 * <h2>⚠️ 本值对象是 TOFU 的存储形态，不是策略本身</h2>
 * <p>策略（{@code accept-new} + <strong>变更必须显式确认</strong>）在
 * {@code Server} 的 {@code confirmHostKeyChange} 方法里。
 * <p><strong>最关键的一条：指纹绝不静默更新</strong> ——
 * 若变更时自动接受并覆盖，{@code accept-new} 就<strong>退化为「不校验」</strong>
 * （MITM 只要在第二次连接时冒充即可）。
 * <p>TOFU 的价值<strong>全部</strong>在「变更时拒绝」这一条上。
 *
 * @param algorithm   算法名（{@code ssh-ed25519} / {@code rsa-sha2-512} / {@code ecdsa-sha2-nistp256} …）
 * @param sha256      SHA-256 的 Base64（<strong>不含</strong> {@code SHA256:} 前缀）
 * @param firstSeenAt 首次见到的时间
 */
public record HostKeyFingerprint(String algorithm, String sha256, Instant firstSeenAt) {

    /**
     * OpenSSH 指纹的 Base64 长度。
     *
     * <p>⚠️ <strong>是 43 而不是 44</strong> —— 这个数字是<strong>用
     * {@code ssh-keygen -lf} 实测校准</strong>出来的，不是推的：
     * <pre>
     *   $ ssh-keygen -lf id_ed25519.pub
     *   256 SHA256:1hI8EVsLFPmYs/yTfVpeUIp7WDIDYKish4f6tJ1MrEU calibrate (ED25519)
     * </pre>
     * 43 = 32 字节的 SHA-256 → Base64 的 44 字符<strong>去掉末尾的 '=' 填充</strong>。
     *
     * <p><strong>OpenSSH 的 {@code SHA256:} 格式不保留填充</strong>
     * （RFC 4648 §3.2 的 base64url 风格，但没有替换 {@code +/}）。
     *
     * <p>⚠️ <strong>本常量曾是 44（错的）</strong>，而当时的单元测试
     * 用 {@code Base64.getEncoder().encodeToString(new byte[32])} 构造期望值 ——
     * 它<strong>也产出 44</strong>，于是<strong>测试与实现共享了同一个错误假设，
     * 测试全绿而真实指纹会被拒</strong>。
     * 这与 MEMORY §1.3「两处写同样的内容不构成交叉验证」是同一形态。
     */
    private static final int SHA256_BASE64_LENGTH = 43;

    /** 带填充时的长度（用户可能粘贴带 '=' 的形式）。 */
    private static final int SHA256_BASE64_LENGTH_PADDED = 44;

    /**
     * 构造并校验。
     *
     * @param algorithm   算法名
     * @param sha256      Base64 指纹
     * @param firstSeenAt 首次见到时间
     * @throws NexoraException 字段为空或形状非法
     */
    public HostKeyFingerprint {
        if (algorithm == null || algorithm.isBlank()) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_HOST_KEY_UNKNOWN, "主机密钥算法不能为空");
        }
        if (sha256 == null || sha256.isBlank()) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_HOST_KEY_UNKNOWN, "主机密钥指纹不能为空");
        }
        if (firstSeenAt == null) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_HOST_KEY_UNKNOWN, "主机密钥首次见到时间不能为空");
        }
        String trimmed = sha256.trim();
        // ⚠️ 归一化只有**一处实现**（下面的静态方法）——
        //    SSH 传输层与主机密钥校验器都调用它（MEMORY §1.12：同一规则一个实现）
        String unpadded = canonicalSha256(trimmed);
        if (unpadded.length() != SHA256_BASE64_LENGTH) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_HOST_KEY_UNKNOWN,
                    "主机密钥指纹长度不对（SHA-256 的 Base64 应为 "
                            + SHA256_BASE64_LENGTH + " 字符，去填充后），实际：" + unpadded.length());
        }
        try {
            // 补回填充再解码（Base64.getDecoder 要求长度是 4 的倍数）
            byte[] decoded = Base64.getDecoder().decode(unpadded + "=");
            if (decoded.length != 32) {
                throw new NexoraException(
                        ServerErrorCode.SERVER_HOST_KEY_UNKNOWN, "主机密钥指纹不是 32 字节的 SHA-256");
            }
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_HOST_KEY_UNKNOWN, "主机密钥指纹不是合法的 Base64");
        }
        algorithm = algorithm.trim();
        sha256 = unpadded;
    }

    /**
     * 归一化一个 SHA-256 指纹串（<strong>本规则在全仓的唯一实现</strong>）。
     *
     * <p>两步：
     * <ol>
     *   <li>去掉 {@code SHA256:} 前缀（用户从 {@code ssh-keyscan} 输出里粘过来时会带它）；</li>
     *   <li>去掉 Base64 的 {@code =} 填充（OpenSSH 的格式不保留填充）。</li>
     * </ol>
     *
     * <p>⚠️ <strong>为什么必须归一化才能比较</strong>：
     * MINA 的 {@code KeyUtils.getFingerPrint} 用 {@code Base64.getEncoder()}，
     * 产出<strong>带 {@code =} 的 44 字符</strong>；而 OpenSSH 与
     * {@link #display()} 用<strong>不带填充的 43 字符</strong>。
     * 若直接比较字符串，两者<strong>永远不相等</strong> ——
     * 表现为「每次连接都报主机密钥已变更」。
     *
     * <p>⚠️ <strong>本方法曾有两份实现</strong>（{@code NexoraServerKeyVerifier} 里一份私有方法、
     * 构造器里一段内联逻辑）。两处都写对，但**任何一处改错都会让比较失效**，
     * 因此合并到这里 —— 它是「什么才算同一个指纹」这条规则的唯一出处。
     *
     * @param raw 原始指纹串，可为 {@code null}
     * @return 归一化后的纯 Base64（无前缀、无填充）；{@code null} 输入返回空串
     */
    public static String canonicalSha256(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.regionMatches(true, 0, "SHA256:", 0, 7)) {
            trimmed = trimmed.substring(7);
        }
        while (trimmed.endsWith("=")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    /**
     * 是否是「用户可读」的形式（带 {@code SHA256:} 前缀）。
     *
     * <p>用于界面显示 —— 让用户能与 {@code ssh-keyscan -t ed25519 host}
     * 的输出<strong>逐字比对</strong>。
     *
     * @return 形如 {@code SHA256:AbCd...}
     */
    public String display() {
        return "SHA256:" + sha256;
    }

    /**
     * 是否与另一个指纹等价。
     *
     * <p>⚠️ <strong>比较时忽略算法</strong>：服务器换了算法
     * （比如从 {@code ssh-rsa} 换成 {@code ssh-ed25519}）
     * 会让算法不同而指纹也不同 —— 但那是<strong>同一次「密钥变更」</strong>，
     * 应当触发同一个「需要确认」流程，而不是被当成两件事。
     *
     * @param other 另一个指纹，可为 {@code null}
     * @return {@code true} 表示指纹相同
     */
    public boolean matches(HostKeyFingerprint other) {
        return other != null && sha256.equals(other.sha256);
    }
}
