package com.nexora.resource.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.resource.domain.ResourceErrorCode;

/**
 * Docker 对象名的<strong>唯一校验实现</strong>。
 *
 * <h2>⚠️⚠️ 为什么要有它（而不是让 4 个值对象各写一遍）</h2>
 * <p>容器名 / 卷名 / 网络名 / Compose 项目名在 Docker 里遵循**同一条命名规则**，
 * 而它们**都会进命令**（`docker stop <name>`）。
 * 若四个值对象各写一遍白名单，<strong>任何一处改错都会让「注入防护」出现缺口</strong> ——
 * 而那个缺口只在「有人用了带空格的容器名」时才暴露。
 *
 * <p><strong>判据：同一条规则只能有一个实现</strong>（AGENTS.md 硬约束 ②）。
 * 类型安全由 4 个薄 record 提供，规则本身由本类提供。
 *
 * <h2>⚠️⚠️ 为什么是<u>白名单</u>而不是「转义」</h2>
 * <p>若容器名是 {@code a b}（Docker **允许**这个名字），
 * 直接拼接会得到 {@code docker stop a b} —— <strong>它会停掉两个容器</strong>。
 *
 * <table border="1">
 *   <caption>两种做法的失败方向</caption>
 *   <tr><th>做法</th><th>失败方向</th></tr>
 *   <tr><td>转义（{@code a b} → {@code 'a b'}）</td>
 *       <td>⚠️ 引号本身也可能出现 → 要**层层转义**；漏一层就是**命令注入，且没人发现**</td></tr>
 *   <tr><td><strong>白名单</strong>（拒绝 {@code a b}）</td>
 *       <td>✅ **用户不能操作一个名字奇怪的容器** —— 失败得更响</td></tr>
 * </table>
 *
 * <p><strong>判据：两种失败都不可接受时，选失败得更响的那个。</strong>
 *
 * <h2>⚠️ 代价（如实写明）</h2>
 * <p>用户**真的**有一个叫 {@code my app} 的容器时，平台**不能操作它** ——
 * 他只能去**终端**里手动操作。
 * <p>这是刻意的取舍（与 M10 的 D8「文件管理不做删除」同一判据：
 * <strong>不让操作绕过审计</strong>）。
 */
public final class DockerName {

    /**
     * 白名单：字母或数字开头，其后允许字母 / 数字 / {@code -} / {@code _} / {@code .}。
     *
     * <p>⚠️ 这与 Docker 自己的命名规则**不完全一致**（Docker 允许更多字符）——
     * 但**更严**是安全的：我们拒绝的是「无法安全拼进 shell 命令」的那一小部分。
     */
    private static final java.util.regex.Pattern SAFE =
            java.util.regex.Pattern.compile("^[a-zA-Z0-9][a-zA-Z0-9_.-]{0,254}$");

    /** 工具类，不实例化。 */
    private DockerName() {
    }

    /**
     * 校验一个 Docker 对象名。
     *
     * @param value 名字（可为 {@code null}）
     * @param label 字段的中文标签（用于错误信息，如「容器名」）
     * @return 去除首尾空白后的名字
     * @throws NexoraException 为空 / 超长 / 不匹配白名单
     */
    public static String require(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new NexoraException(
                    ResourceErrorCode.RESOURCE_UNSAFE_NAME, label + "不能为空");
        }
        String trimmed = value.trim();
        if (!SAFE.matcher(trimmed).matches()) {
            // ⚠️ **不回显用户输入的原值** —— 它可能含控制字符，
            //    而错误信息会进日志与响应体（与 M10 的 ServerName 同一处理）
            throw new NexoraException(
                    ResourceErrorCode.RESOURCE_UNSAFE_NAME,
                    label + "含不允许的字符（只允许字母、数字、-、_、.，且以字母或数字开头，"
                            + "最长 255 字符）。"
                            + "⚠️ 若这台机器上真的有这样一个名字，请在终端里手动操作它。");
        }
        return trimmed;
    }

    /**
     * 判断一个名字是否安全（**不抛异常**，供解析层过滤用）。
     *
     * <p>⚠️ 与 {@link #require} <strong>共用同一个正则</strong> ——
     * 「能过校验」与「这里判安全」必须是同一个答案。
     *
     * @param value 名字
     * @return 安全返回 {@code true}
     */
    public static boolean isSafe(String value) {
        return value != null && SAFE.matcher(value.trim()).matches();
    }
}
