package com.nexora.iam.infrastructure;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 平台管理员引导期的<strong>一次性</strong>初始密码生成器。
 *
 * <p>只在 {@code nexora.iam.bootstrap.admin-password} 未配置时使用（O-17）。
 * 生成结果不落库、不落文件、不进审计，唯一出口是引导日志的一次性输出——
 * 因此它必须是<strong>密码学安全</strong>的随机值：{@link SecureRandom} 而非
 * {@code Random}（后者是可预测的线性同余序列，凭日志时间戳即可复现）。
 *
 * <p><strong>为什么固定 24 位且四类字符各至少一个</strong>：本类的产出会被人从终端
 * 抄到密码管理器里，也可能被人工输入一次。长度 24 位给足熵（远超
 * {@code PasswordPolicy} 的 12 位下限），四类字符各保底一个则让生成结果在任何
 * 更严格的密码策略（大小写 + 数字 + 符号）下都不会被拒——
 * 若只做「从合并字符集里随机取 24 位」，仍有极小概率取不到符号位。
 *
 * <p><strong>为什么剔除 {@code 0/O/o/1/l/I}</strong>：这些字符在等宽终端里几乎无法区分，
 * 而这份密码的传递方式正是「人眼看终端、手动抄录」，一次抄错就等于引导失败，
 * 且失败现象是「密码错误」而非「抄错了」，排查成本远高于多留几个字符的收益。
 */
public final class BootstrapPasswordGenerator {

    /** 生成密码长度。 */
    public static final int LENGTH = 24;

    private static final char[] UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ".toCharArray();

    private static final char[] LOWER = "abcdefghijkmnopqrstuvwxyz".toCharArray();

    private static final char[] DIGIT = "23456789".toCharArray();

    /** 符号集刻意不含引号、反斜杠与空格：便于在终端、配置项与 shell 之间原样复制。 */
    private static final char[] SYMBOL = "!@#$%^&*-_=+".toCharArray();

    private static final char[] ALL = mergeAll();

    private static final SecureRandom RANDOM = new SecureRandom();

    private BootstrapPasswordGenerator() {
    }

    /**
     * 生成一次性初始密码。
     *
     * @return 长度 {@value #LENGTH}、含大小写字母 / 数字 / 符号的随机密码
     */
    public static String generate() {
        List<Character> chars = new ArrayList<>(LENGTH);
        chars.add(pick(UPPER));
        chars.add(pick(LOWER));
        chars.add(pick(DIGIT));
        chars.add(pick(SYMBOL));
        while (chars.size() < LENGTH) {
            chars.add(pick(ALL));
        }
        // 打乱位置：否则「第 1 位必是大写、第 4 位必是符号」成为可预测的结构
        Collections.shuffle(chars, RANDOM);

        StringBuilder password = new StringBuilder(LENGTH);
        for (char c : chars) {
            password.append(c);
        }
        return password.toString();
    }

    private static char pick(char[] source) {
        return source[RANDOM.nextInt(source.length)];
    }

    private static char[] mergeAll() {
        StringBuilder all = new StringBuilder();
        all.append(UPPER).append(LOWER).append(DIGIT).append(SYMBOL);
        return all.toString().toCharArray();
    }
}
