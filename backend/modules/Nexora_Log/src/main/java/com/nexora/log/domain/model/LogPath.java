package com.nexora.log.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.log.domain.LogErrorCode;

/**
 * 目标机上的日志文件路径（{@code 02-domain-model.md} §3.3；{@code 01} D103 的落点）。
 *
 * <h2>⚠️ 三条规则（逐条都有理由）</h2>
 * <ol>
 *   <li><strong>绝对路径</strong>（以 {@code /} 开头）—— 相对路径取决于远端 shell 的
 *       <em>当前目录</em>，而那是「平台不知道也没承诺的东西」；</li>
 *   <li><strong>不含控制字符</strong>（{@code \u0000-\u001F}、{@code \u007F}）——
 *       ⚠️ **换行能把一条命令变成两条**（{@code 01} D103 第 3 条）；</li>
 *   <li><strong>长度 ≤ 512</strong>（与库层列宽一致）。</li>
 * </ol>
 *
 * <h2>⚠️ 允许空格与中文 —— 这是<u>刻意的</u>，不是漏了</h2>
 * <p>真实路径会有空格（`/var/log/my app/x.log`）；单引号包裹 + {@code '\''} 转义
 * 能处理**任意可见字符**（{@code 01} D103 第 2 条）。
 *
 * <p>⚠️ 也**不做**「路径必须存在」之类需要远端配合的校验 —— 那是采集时的事，
 * 而这里的职责是「形状」（{@code 02} §3.3 逐字）。
 *
 * @param value 绝对路径（以 {@code /} 开头、无控制字符、≤ 512）
 */
public record LogPath(String value) {

    /** 长度上限（与库层 {@code varchar(512)} 一致）。 */
    public static final int MAX_LENGTH = 512;

    /**
     * 构造（校验绝对路径 / 控制字符 / 长度）。
     *
     * @param value 路径
     * @throws NexoraException 形状非法（400 {@code LOG_SOURCE_TARGET_INVALID}）
     */
    public LogPath {
        if (value == null || !value.startsWith("/")) {
            throw new NexoraException(
                    LogErrorCode.LOG_SOURCE_TARGET_INVALID, "日志路径必须是绝对路径（以 / 开头）：" + value);
        }
        if (value.length() > MAX_LENGTH) {
            throw new NexoraException(
                    LogErrorCode.LOG_SOURCE_TARGET_INVALID,
                    "日志路径超长（最长 " + MAX_LENGTH + " 字符）：" + value.length());
        }
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch <= '\u001F' || ch == '\u007F') {
                // ⚠️ 不把字符本身拼进消息（控制字符会污染日志）——只说**位置**。
                throw new NexoraException(
                        LogErrorCode.LOG_SOURCE_TARGET_INVALID,
                        "日志路径含控制字符（位置 " + i + "）——换行会把一条命令变成两条");
            }
        }
    }
}
