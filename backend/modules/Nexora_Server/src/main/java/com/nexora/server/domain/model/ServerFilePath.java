package com.nexora.server.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.domain.ServerErrorCode;

/**
 * 被管服务器上的一个文件路径（{@code 00-scope.md} D8）。
 *
 * <h2>⚠️ 本值对象只校验<u>形状</u>，不校验<u>白名单</u></h2>
 * <p>「目标目录在不在允许上传的范围内」是<strong>依赖配置的判定</strong>，
 * 因此它属于应用层（{@code ServerFilePathPolicy} + 配置项）。
 * <p>判据与 {@code CommandText} 同源：<em>依赖配置的判定不属于值对象</em>。
 *
 * <h2>⚠️ 三条形状约束</h2>
 * <ol>
 *   <li><strong>必须是绝对路径</strong> —— 相对路径的语义取决于<strong>登录用户的 home</strong>，
 *       而那是我们控制不了的（改一下 SSH 用户，同一个路径就指向别处）；</li>
 *   <li><strong>不得含 {@code ..} 段</strong> —— 它能让「白名单前缀」被绕过：
 *       {@code /tmp/../../etc/passwd} 以 {@code /tmp} 开头，却指向 {@code /etc}。
 *       <strong>白名单校验放在本校验之后，因此这一步不能被省掉</strong>；</li>
 *   <li><strong>不得含 {@code NUL}</strong> —— 某些底层调用在 {@code NUL} 处截断，
 *       于是「校验的字符串」与「实际打开的路径」可以不同。</li>
 * </ol>
 *
 * @param value 绝对路径
 */
public record ServerFilePath(String value) {

    /** 长度上限。 */
    public static final int MAX_LENGTH = 4096;

    /**
     * 构造并校验。
     *
     * @param value 绝对路径
     * @throws NexoraException 为空 / 相对路径 / 含 {@code ..} / 含 {@code NUL} / 超长
     */
    public ServerFilePath {
        if (value == null || value.isBlank()) {
            throw new NexoraException(ServerErrorCode.SERVER_FILE_PATH_INVALID, "文件路径不能为空");
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_FILE_PATH_INVALID,
                    "文件路径不能超过 " + MAX_LENGTH + " 个字符");
        }
        if (trimmed.indexOf('\0') >= 0) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_FILE_PATH_INVALID, "文件路径不得包含空字符");
        }
        if (!trimmed.startsWith("/")) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_FILE_PATH_INVALID, "文件路径必须是绝对路径：" + trimmed);
        }
        for (String segment : trimmed.split("/", -1)) {
            if ("..".equals(segment)) {
                throw new NexoraException(
                        ServerErrorCode.SERVER_FILE_PATH_INVALID,
                        "文件路径不得包含 .. 段（会绕过目录白名单）：" + trimmed);
            }
        }
        value = trimmed;
    }

    /**
     * 取父目录（用于列目录时判断）。
     *
     * @return 父目录路径；根目录时返回 {@code /}
     */
    public String parent() {
        if ("/".equals(value)) {
            return "/";
        }
        int slash = value.lastIndexOf('/');
        return slash <= 0 ? "/" : value.substring(0, slash);
    }
}
