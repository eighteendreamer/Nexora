package com.nexora.server.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.domain.ServerErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * 待执行的命令文本。
 *
 * <p>依据 {@code 02-domain-model.md} §5 与 {@code 09-test-plan.md} 用例 21–22。
 *
 * <h2>⚠️ 长度上限 4096 是<u>防绕过正则</u>，不只是防滥用</h2>
 * <p>危险命令的正则匹配在超长输入上可能退化
 * （回溯爆炸），且**把危险命令藏在一段 10 万字符的填充后面**是一个
 * 现实的绕过手法（若匹配用了「只检查前 N 字符」这类优化）。
 *
 * <p>因此上限<strong>必须在进入 {@code CommandPolicy} 之前</strong>生效 ——
 * 本值对象是那个位置。
 *
 * <h2>⚠️ 空命令被拒，但「只有空白」也被拒</h2>
 * <p>空白命令在 shell 里是 no-op，但它会：① 消耗一次 SSH 往返；
 * ② 在命令日志里留下一条<strong>无意义的记录</strong>。
 *
 * <p><strong>本值对象不做「危险命令判定」</strong> ——
 * 那是 {@code CommandPolicy} 的职责，且它<strong>需要读配置</strong>
 * （属应用层）。判据：<em>依赖配置的判定不属于值对象</em>。
 *
 * @param value 命令文本
 */
public record CommandText(String value) {

    /** 长度上限（{@code 02-domain-model.md} §5）。 */
    public static final int MAX_LENGTH = 4096;

    /**
     * 构造并校验。
     *
     * @param value 命令文本
     * @throws NexoraException 为空 / 仅空白 / 超长
     */
    public CommandText {
        if (value == null || value.isBlank()) {
            throw new NexoraException(ServerErrorCode.SERVER_COMMAND_INVALID, "命令不能为空");
        }
        if (value.length() > MAX_LENGTH) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_COMMAND_INVALID,
                    "命令不能超过 " + MAX_LENGTH + " 个字符，实际：" + value.length());
        }
        // ⚠️ 刻意**不 trim**：命令里的前导空格可能有意义
        //    （比如 heredoc 的缩进），而 trim 会静默改变它的语义。
        //    「空或全空白」的判定用 isBlank()，但保存原值。
    }

    /**
     * 生成脱敏摘要（用于审计与命令日志）。
     *
     * <p>规则（{@code 06-event-contract.md} §3.2 禁令 1）：
     * 取<strong>前 32 字符</strong>，并把<strong>疑似凭据</strong>替换为 {@code ***}。
     *
     * <p>⚠️ <strong>摘要不是安全边界</strong>：它拦不住所有凭据形态
     * （比如密码出现在第 40 个字符之后）。它的作用是
     * <strong>让「随手把密码写在命令行里」这个高频失误不落进审计</strong>，
     * 而完整的防护是「不存全文」（只存 SHA-256）。
     *
     * @return 脱敏摘要，长度 <= 128
     */
    public String digest() {
        String head = value.length() <= 32 ? value : value.substring(0, 32);
        String masked = head
                // -pXXX / --password=XXX / -p XXX
                .replaceAll("(?i)(-p|--password[= ])\\S+", "$1***")
                // token / secret / key 后跟 = 或 : 的值
                .replaceAll("(?i)(token|secret|api[_-]?key)([=:])\\S+", "$1$2***")
                // Authorization: Bearer XXX
                .replaceAll("(?i)(bearer)\\s+\\S+", "$1 ***");
        return value.length() <= 32 ? masked : masked + "...";
    }

    @Override
    public String toString() {
        // ⚠️ 刻意返回摘要而不是全文：toString() 会出现在日志与异常里，
        //    而 §57 禁止命令全文进日志
        return digest();
    }

    /**
     * 命令全文的 SHA-256（<strong>64 位小写十六进制</strong>）。
     *
     * <h2>⚠️ 为什么「摘要」之外还需要「哈希」</h2>
     * <p>两者回答的是<strong>不同的问题</strong>：
     * <table border="1">
     *   <caption>摘要与哈希的分工</caption>
     *   <tr><th>形态</th><th>回答的问题</th><th>能否反推</th></tr>
     *   <tr><td>{@link #digest()}（前 32 字符 + 脱敏）</td><td>「这条命令大致是什么」</td><td>部分可读</td></tr>
     *   <tr><td>{@code sha256()}（全文哈希）</td><td><strong>「这两条命令是不是同一条」</strong></td><td>否</td></tr>
     * </table>
     *
     * <p>摘要<strong>不能</strong>用来比对：两条不同的命令可以有相同的摘要
     * （都取前 32 字符），而一条命令的摘要会随脱敏规则变化。
     * <strong>哈希保证可比对，摘要保证可读</strong>
     * （{@code 01-module-design.md} §2.9）。
     *
     * <p>⚠️ <strong>本方法<u>不</u>用于「去重」</strong> ——
     * 同一条命令执行两次是两件事（时间、结果都不同），
     * 因此命令日志<strong>不去重</strong>，哈希只用于「事后比对」
     * （比如「用户说执行的是 A，日志里记的是不是 A」）。
     *
     * @return 64 位小写十六进制
     */
    public String sha256() {
        byte[] hash;
        try {
            hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException ex) {
            // SHA-256 是 JDK 必须实现的算法 —— 走到这里说明运行环境被裁剪过
            throw new IllegalStateException("运行环境不支持 SHA-256", ex);
        }
        StringBuilder hex = new StringBuilder(hash.length * 2);
        for (byte b : hash) {
            hex.append(Character.forDigit((b >> 4) & 0xF, 16))
                    .append(Character.forDigit(b & 0xF, 16));
        }
        return hex.toString();
    }
}
