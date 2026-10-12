package com.nexora.log.domain.service;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Optional;

/**
 * 游标推进规则（{@code 02-domain-model.md} §4.3；{@code 01} D104 的落点）—— <strong>纯函数</strong>。
 *
 * <h2>⚠️⚠️ 四条规则（全部在 E4/E5 实测过原语）</h2>
 * <table border="1">
 *   <caption>规则</caption>
 *   <tr><th>情形</th><th>判定</th><th>动作</th></tr>
 *   <tr><td>正常</td><td>{@code inode} 相同且 {@code size ≥ offset}</td>
 *       <td>从 offset 继续读</td></tr>
 *   <tr><td><strong>轮转</strong></td><td>{@code inode} 变了</td>
 *       <td>从<strong>新文件开头</strong>读；⚠️ 老文件未读的尾部<strong>丢了</strong>（登记）</td></tr>
 *   <tr><td><strong>收缩</strong></td><td>{@code inode} 相同且 {@code size < offset}</td>
 *       <td>从 0 读；⚠️ <strong>不能靠 {@code tail} 的 rc</strong>（E5 实测：offset 超出时它 rc=0 且无输出）</td></tr>
 *   <tr><td>{@code SYSTEMD}/{@code DOCKER}</td><td>——</td>
 *       <td>取本批<strong>最后一行</strong>的 {@code __CURSOR}/时间戳；⚠️ <strong>空批不动游标</strong></td></tr>
 * </table>
 *
 * <h2>⚠️ 一处如实说明：判定在<u>目标机的脚本</u>里执行，本类是与它同源的<u>平台侧实现</u></h2>
 * <p>平台没有远端 {@code stat}（一轮只有一次复合命令，见 {@code 01} D102）——
 * 因此生成的文件节脚本里**自带**与 {@link #decideFileAction} 同一套判定
 * （旧 inode/offset 字面化进脚本，与远端 {@code stat} 对比）。
 * ⚠️ 两处**必须保持一致**：单元测试钉住本类；生成脚本的**行为**由 sh 级测试钉住
 * （把生成的节真的跑一遍）。这与「值对象字符集 + 命令构造器转义」同族：
 * 两处不是重复实现，而是「同一个规则的两种执行环境」。
 */
public final class CursorAdvance {

    /** 文件游标（{@code offset} 单位：字节）。 */
    public record FileCursor(long offset, long inode) {
    }

    /** 文件读取的决策（与生成脚本里的 if 分支一一对应）。 */
    public enum FileAction {

        /** 首次采集：从**文件末尾**开始（不回填历史 —— 安全侧：不把存量打爆）。 */
        FIRST_FROM_END,

        /** 正常续读（从游标 offset 开始）。 */
        CONTINUE,

        /** 轮转（inode 变）：从新文件开头读。 */
        RESET_ROTATED,

        /** 收缩（size < offset）：从 0 读。 */
        RESET_TRUNCATED
    }

    private CursorAdvance() {
    }

    /**
     * 解析文件游标（{@code "<offset>:<inode>"}）。
     *
     * <p>空串（从未成功采集）与**解析失败**都返回 {@code Optional.empty()} ——
     * 后者按「首次」处理（从末尾开始）：游标只由本模块写，解析不了说明状态异常，
     * 而从末尾开始是**不丢不错**的一侧（最坏是重复一段）。
     *
     * @param cursor 游标原文
     * @return 解析结果
     */
    public static Optional<FileCursor> parseFileCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return Optional.empty();
        }
        int separator = cursor.indexOf(':');
        if (separator <= 0 || separator == cursor.length() - 1) {
            return Optional.empty();
        }
        try {
            long offset = Long.parseLong(cursor.substring(0, separator));
            long inode = Long.parseLong(cursor.substring(separator + 1));
            if (offset < 0 || inode < 0) {
                return Optional.empty();
            }
            return Optional.of(new FileCursor(offset, inode));
        } catch (NumberFormatException ex) {
            return Optional.empty();
        }
    }

    /**
     * 格式化文件游标。
     *
     * @param offset 已消费到的字节偏移
     * @param inode  文件 inode
     * @return {@code "<offset>:<inode>"}
     */
    public static String formatFileCursor(long offset, long inode) {
        return offset + ":" + inode;
    }

    /**
     * 决定本轮从哪读（**与生成脚本的 if 同源**）。
     *
     * <p>⚠️ 收缩判定**只看 {@code size} 与 {@code offset} 的关系，不看 {@code tail} 的 rc**
     * （E5 的坑：offset 超出 EOF 时 {@code tail} rc=0 且无输出 —— 靠 rc 的实现会
     * 「既不收缩也不读」，静默丢数据）。
     *
     * @param cursor        旧游标（可空）
     * @param currentSize   远端当前文件大小
     * @param currentInode  远端当前 inode
     * @return 决策
     */
    public static FileAction decideFileAction(String cursor, long currentSize, long currentInode) {
        Optional<FileCursor> parsed = parseFileCursor(cursor);
        if (parsed.isEmpty()) {
            return FileAction.FIRST_FROM_END;
        }
        FileCursor previous = parsed.get();
        if (previous.inode() != currentInode) {
            return FileAction.RESET_ROTATED;
        }
        if (currentSize < previous.offset()) {
            return FileAction.RESET_TRUNCATED;
        }
        return FileAction.CONTINUE;
    }

    /**
     * {@code SYSTEMD} 游标推进：本批**最后一条** JSON 的 {@code __CURSOR}；
     * ⚠️ <strong>空批（没有新行）不动游标</strong>——不能把「没有新行」写成「读到此刻」。
     *
     * @param current       旧游标
     * @param lastInBatch   本批最后一行的 {@code __CURSOR}（空批为 {@code null}/空白）
     * @return 新游标
     */
    public static String advanceJournalCursor(String current, String lastInBatch) {
        if (lastInBatch == null || lastInBatch.isBlank()) {
            return current == null ? "" : current;
        }
        return lastInBatch;
    }

    /**
     * {@code DOCKER} 游标推进：本批**最后一行**的时间戳（丢弃边界行之后）；
     * ⚠️ 空批不动游标。
     *
     * @param current       旧游标
     * @param lastInBatch   本批最后一行的 ts（空批为 {@code null}/空白）
     * @return 新游标
     */
    public static String advanceDockerCursor(String current, String lastInBatch) {
        if (lastInBatch == null || lastInBatch.isBlank()) {
            return current == null ? "" : current;
        }
        return lastInBatch;
    }

    /**
     * {@code DOCKER} 边界判定：该行是否<strong>晚于</strong>游标（应保留）。
     *
     * <p>⚠️ <strong>E6 修正（2026-10-12 实测）</strong>：{@code docker logs --since}
     * 按<strong>纳秒</strong>过滤且<strong>含边界</strong>——下一轮必然重读游标那一行，
     * 因此规则是「<strong>丢弃 {@code ts ≤ 游标} 的行</strong>」。
     * <p>⚠️ 用 {@link Instant} 比较而不是字符串比较：Docker 的 {@code --timestamps}
     * 是 Go 的 {@code RFC3339Nano} 格式（**尾随零被去掉**，小数位不定长），
     * 字符串比较在 `…:06.24Z` 与 `…:06.242Z` 上会给出<strong>相反</strong>的结论。
     * <p>解析不了的时间戳一律<strong>保留</strong>（宁重复不丢；不真实的 ts 也不会成为游标）。
     *
     * @param cursor        游标（可空 = 无边界，全部保留）
     * @param lineTimestamp 行时间戳
     * @return {@code true} = 保留
     */
    public static boolean afterDockerCursor(String cursor, String lineTimestamp) {
        if (cursor == null || cursor.isBlank()) {
            return true;
        }
        if (lineTimestamp == null || lineTimestamp.isBlank()) {
            return true;
        }
        try {
            Instant boundary = Instant.parse(cursor);
            Instant line = Instant.parse(lineTimestamp);
            return line.isAfter(boundary);
        } catch (DateTimeParseException ex) {
            return true;
        }
    }
}
