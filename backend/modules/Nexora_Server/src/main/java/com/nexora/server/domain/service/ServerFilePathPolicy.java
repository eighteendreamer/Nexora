package com.nexora.server.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.domain.ServerErrorCode;
import com.nexora.server.domain.model.ServerFilePath;
import java.util.Collection;

/**
 * 文件路径策略（{@code 00-scope.md} D8）。
 *
 * <h2>⚠️ 只有「上传」需要白名单，读不需要</h2>
 * <p>D8 的判据：<strong>「文件管理的写操作」与「命令执行」是同一个安全等级的两种入口。</strong>
 * <p>若文件管理能往任意路径写，而命令执行要审计与策略，那么策略就被<strong>绕过</strong>了。
 * 读则不同：能读文件的人本来就能通过命令执行读（且那样有审计）——
 * 限制读只会降低可用性，不会提高安全性。
 *
 * <h2>⚠️ 白名单为空时<u>拒绝一切</u>上传（fail-closed）</h2>
 * <p>这与「权限点缺失时拒绝」同源：
 * 一个空白的白名单最可能意味着<strong>配置漏了</strong>，
 * 而「配置漏了就允许一切」是最坏的失败方向。
 *
 * <h2>⚠️ 前缀匹配必须按<u>目录边界</u>，不能裸 {@code startsWith}</h2>
 * <p>{@code "/tmpfoo".startsWith("/tmp")} 为 {@code true} ——
 * 裸前缀匹配会让 {@code /tmpfoo} 被当成 {@code /tmp} 下的路径。
 * 因此匹配的是 {@code prefix} 本身或 {@code prefix + "/"} 开头。
 */
public final class ServerFilePathPolicy {

    /**
     * 工具类，不实例化。
     */
    private ServerFilePathPolicy() {
    }

    /**
     * 校验上传目标在白名单内。
     *
     * @param path             目标路径（**已经过 {@link ServerFilePath} 的形状校验**）
     * @param allowedPrefixes  允许的目录前缀（来自配置），可为空
     * @throws NexoraException 不在白名单内（403）
     */
    public static void requireUploadable(ServerFilePath path, Collection<String> allowedPrefixes) {
        if (allowedPrefixes == null || allowedPrefixes.isEmpty()) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_FILE_PATH_FORBIDDEN,
                    "未配置允许上传的目录，已拒绝上传（fail-closed）");
        }
        for (String prefix : allowedPrefixes) {
            if (prefix == null || prefix.isBlank()) {
                continue;
            }
            String normalized = normalizePrefix(prefix.trim());
            if (path.value().equals(normalized) || path.value().startsWith(normalized + "/")) {
                return;
            }
        }
        throw new NexoraException(
                ServerErrorCode.SERVER_FILE_PATH_FORBIDDEN,
                "目标目录不在允许上传的范围内：" + path.value());
    }

    /**
     * 归一化白名单前缀（去掉末尾的 {@code /}，保证比较形态一致）。
     *
     * <p>⚠️ 配置项写成 {@code /tmp/} 或 {@code /tmp} 都应当生效 ——
     * 让用户因为「多写了一个斜杠」而发现上传被拒，是最没必要的一类故障。
     *
     * @param prefix 配置里的前缀
     * @return 去掉末尾斜杠后的前缀
     */
    private static String normalizePrefix(String prefix) {
        String result = prefix;
        while (result.length() > 1 && result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }
}
