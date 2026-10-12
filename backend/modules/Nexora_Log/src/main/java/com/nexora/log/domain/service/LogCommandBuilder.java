package com.nexora.log.domain.service;

import com.nexora.log.domain.model.LogSource;
import com.nexora.log.domain.model.SourceKind;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * 复合命令构造器（{@code 01-module-design.md} D102/D103）—— <strong>纯函数</strong>，
 * 本模块<strong>最高危面</strong>（用户参数进目标机 shell）的<u>第二道</u>防线。
 *
 * <h2>⚠️⚠️ 每服务器一条复合命令 —— 不是「每源一次调用」</h2>
 * <p>实测证据（M11 的 {@code DiscoveryCommandCatalog} 逐字）：{@code ServerTransport.execute}
 * <strong>每次调用都新建一条 SSH 会话</strong>（顺利 1.8–9s、机器半死不活时最坏 9×超时）——
 * 「N 个源 = N 次调用」不可接受。分节前缀复用 M11 的 {@code ==NEXORA:}（同一手法的同一记号）。
 *
 * <pre>
 * ==NEXORA:S7==
 * &lt;该源的读取命令&gt;
 * rc=$?
 * cursor=&lt;供下一轮使用的游标回显&gt;   （仅 FILE —— SYSTEMD/DOCKER 的游标来自内容）
 * ==NEXORA:S8==
 * …
 * </pre>
 *
 * <h2>⚠️⚠️ 安全边界（D103 四条纪律的落点）</h2>
 * <ol>
 *   <li><strong>参数白名单在值对象</strong>（{@code UnitName}/{@code LogPath}/{@code ContainerName}）——
 *       本类只负责「放进命令」；</li>
 *   <li><strong>单引号包裹 + {@code '} → {@code '\''}</strong>（POSIX 标准转义）——
 *       远端是 <strong>shell 解释执行</strong>，不转义 = 任意命令注入；</li>
 *   <li><strong>不接受控制字符</strong>（值对象已挡）；</li>
 *   <li><strong>不依赖 {@code CommandPolicy} 兜底</strong>——策略是黑名单，是第二道纵深。</li>
 * </ol>
 *
 * <h2>⚠️ 公平轮转（{@code 01} D102 的登记）</h2>
 * <p>一条复合命令受 {@link #MAX_COMMAND_LENGTH} 限制，超出的源<strong>下一轮再采</strong>。
 * 「下一轮先采谁」由<strong>调用方按 {@code lastSuccessAt} 升序排序</strong>保证
 * （从未成功的排最前）——本类只做「装不下就不装」。
 */
public final class LogCommandBuilder {

    /**
     * 复合命令硬上限 —— 与 M10 的 {@code CommandText.MAX_LENGTH} <strong>同值</strong>。
     *
     * <p>⚠️ 跨模块<strong>不能 import</strong>那个常量（它在 M10 的 {@code domain} 包，
     * 不在 {@code api} 里）——因此这里复制值 + 由守卫测试断言两处一致（{@code 09} 用例 567）。
     */
    public static final int MAX_COMMAND_LENGTH = 4096;

    /** 每个源的输出上限（字节）。超出的部分被 {@code head -c} 截断（见 {@code 02} §九 的登记）。 */
    public static final int MAX_BYTES_PER_SOURCE = 1024 * 1024;

    /** {@code journalctl} 每次最多取多少条。 */
    public static final int JOURNAL_MAX_LINES = 2000;

    /** 分节记号前缀（复用 M11 —— 同一手法的同一记号）。 */
    public static final String SECTION_PREFIX = "==NEXORA:S";

    /** 游标字面量的长度上限：超过它按「首次」处理（游标是不可信的外部状态，见 {@link #safeCursor}）。 */
    private static final int MAX_CURSOR_LITERAL = 2048;

    private LogCommandBuilder() {
    }

    /**
     * 一轮里要包含的一个源。
     *
     * @param source 源
     * @param cursor 该源的当前游标（空串 = 从未成功采集）
     * @param now    本轮的时刻（用于 {@code --since}/{@code --until} 的字面量）
     */
    public record SourceRequest(LogSource source, String cursor, Instant now) {
    }

    /**
     * 构造结果。
     *
     * @param command  复合命令（≤ {@link #MAX_COMMAND_LENGTH}）
     * @param included 装进本轮的源 id（**顺序 = 请求顺序**）
     * @param deferred 装不下的源 id（下一轮——调用方排序保证「先采最旧的」）
     */
    public record BuiltCommand(String command, List<Long> included, List<Long> deferred) {
    }

    /**
     * 构造一条复合命令（贪心装入，直到再加一节会超限）。
     *
     * @param requests 本轮候选（**已按 lastSuccessAt 升序** —— 公平轮转由调用方排序保证）
     * @return 结果
     */
    public static BuiltCommand build(List<SourceRequest> requests) {
        List<String> sections = new ArrayList<>();
        List<Long> included = new ArrayList<>();
        List<Long> deferred = new ArrayList<>();
        int length = 0;
        for (SourceRequest request : requests) {
            String section = section(request);
            int extra = section.length() + (length == 0 ? 0 : 1); // 节间换行
            if (length + extra > MAX_COMMAND_LENGTH) {
                deferred.add(request.source().id());
                continue;
            }
            sections.add(section);
            included.add(request.source().id());
            length += extra;
        }
        return new BuiltCommand(String.join("\n", sections), included, deferred);
    }

    /**
     * 渲染一个节。
     *
     * @param request 源请求
     * @return 节文本（不含末尾换行）
     */
    private static String section(SourceRequest request) {
        LogSource source = request.source();
        return switch (source.kind()) {
            case FILE -> fileSection(source, request);
            case SYSTEMD -> systemdSection(source, request);
            case DOCKER -> dockerSection(source, request);
        };
    }

    /**
     * {@code FILE} 节：远端自带「轮转/收缩/首次」判定（与 {@link CursorAdvance#decideFileAction} 同源）。
     *
     * <p>⚠️ 判定必须在远端：平台没有远端的 {@code stat}（一轮只有一次往返）。
     */
    private static String fileSection(LogSource source, SourceRequest request) {
        String path = shellQuote(source.logPath().value());
        int maxBytes = MAX_BYTES_PER_SOURCE;
        var parsed = CursorAdvance.parseFileCursor(request.cursor());
        if (parsed.isEmpty()) {
            // 首次：从**文件末尾**开始（不回填历史）——把「窗口内追加」也读掉，
            // 但 offset 记为 stat 的 size ⇒ 下轮重读 ⇒ 重复（安全侧：宁可重复不丢）。
            return SECTION_PREFIX + source.id() + "==\n"
                    + "before=$(stat -c '%s' " + path + " 2>/dev/null || echo 0)\n"
                    + "tail -c +$((before + 1)) " + path + " | head -c " + maxBytes + "\n"
                    + "rc=$?\n"
                    + "echo cursor=$before:$(stat -c '%i' " + path + " 2>/dev/null || echo 0)";
        }
        CursorAdvance.FileCursor cursor = parsed.get();
        long offset = cursor.offset();
        long inode = cursor.inode();
        return SECTION_PREFIX + source.id() + "==\n"
                + "before=$(stat -c '%s' " + path + " 2>/dev/null || echo 0)\n"
                + "inode=$(stat -c '%i' " + path + " 2>/dev/null || echo 0)\n"
                + "if [ \"$inode\" = '" + inode + "' ] && [ \"$before\" -ge " + offset
                + " ]; then start=" + offset + "; else start=0; fi\n"
                + "tail -c +$((start + 1)) " + path + " | head -c " + maxBytes + "\n"
                + "rc=$?\n"
                + "cnt=$((before - start))\n"
                + "echo cursor=$((cnt > " + maxBytes + " ? start + " + maxBytes
                + " : (cnt > 0 ? before : start))):$inode";
    }

    /**
     * {@code SYSTEMD} 节：{@code journalctl} 输出 JSON（每行一条，含 {@code __CURSOR}）。
     *
     * <p>⚠️ 游标用 {@code --after-cursor}；首次用 {@code --since '@<epoch>'}（当前时刻，
     * 不回填历史）。用 {@code @epoch} 而不是 ISO 字符串：journalctl 的
     * {@code @} 前缀是**文档化的**写法，与时区/格式无关。
     */
    private static String systemdSection(LogSource source, SourceRequest request) {
        String unit = shellQuote(source.unitName().value());
        String cursor = safeCursor(request.cursor());
        String boundary = cursor.isEmpty()
                ? "--since '@" + request.now().getEpochSecond() + "'"
                : "--after-cursor " + shellQuote(cursor);
        return SECTION_PREFIX + source.id() + "==\n"
                + "journalctl -u " + unit + " -o json --no-pager " + boundary
                + " --lines=" + JOURNAL_MAX_LINES
                + " | head -c " + MAX_BYTES_PER_SOURCE + "\n"
                + "rc=$?";
    }

    /**
     * {@code DOCKER} 节：{@code docker logs --timestamps}，把 stdout+stderr 合流
     * （容器日志两个流都要）。
     *
     * <p>⚠️ {@code --since} <strong>含边界</strong>（E6 实测）：游标那一行会被重读，
     * 由平台侧按 {@link CursorAdvance#afterDockerCursor} <strong>丢弃 {@code ts ≤ 游标}</strong>。
     */
    private static String dockerSection(LogSource source, SourceRequest request) {
        String name = shellQuote(source.containerName().value());
        String cursor = safeCursor(request.cursor());
        String since = cursor.isEmpty() ? request.now().toString() : cursor;
        return SECTION_PREFIX + source.id() + "==\n"
                + "docker logs --timestamps --since " + shellQuote(since)
                + " --until " + shellQuote(request.now().toString())
                + " " + name + " 2>&1"
                + " | head -c " + MAX_BYTES_PER_SOURCE + "\n"
                + "rc=$?";
    }

    /**
     * POSIX shell 单引号转义（{@code '} → {@code '\''}）。
     *
     * <p>⚠️ 值对象的白名单已经限制了字符集；这里是<strong>纵深</strong>——
     * 即使将来放宽某个白名单，转义仍然成立（{@code 01} D103 第 2 条）。
     *
     * @param value 原始值
     * @return 可直接放进 sh 脚本的带引号字面量
     */
    static String shellQuote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }

    /**
     * 游标字面量的防御性夹取。
     *
     * <p>⚠️ 游标是**外部状态**（存在库里、可能被异常数据污染）——超长/含换行的游标
     * 会破坏命令结构。本方法只放行「短且无控制字符」的游标；否则按「首次」处理
     * （本轮从当前时刻开始，最坏是丢一轮窗口 —— 而**不让污染破坏整条命令**）。
     *
     * @param cursor 游标原文
     * @return 可安全字面化的游标（或空串）
     */
    private static String safeCursor(String cursor) {
        if (cursor == null || cursor.isEmpty() || cursor.length() > MAX_CURSOR_LITERAL) {
            return "";
        }
        for (int i = 0; i < cursor.length(); i++) {
            if (cursor.charAt(i) < '\u0020') {
                return "";
            }
        }
        return cursor;
    }
}
