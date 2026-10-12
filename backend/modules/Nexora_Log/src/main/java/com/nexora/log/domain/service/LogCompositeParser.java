package com.nexora.log.domain.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 复合输出的分节解析（{@link LogCommandBuilder} 的逆操作）—— <strong>纯函数</strong>。
 *
 * <h2>⚠️ 解析规则（{@code 09} 用例 569–576 逐条钉住）</h2>
 * <ol>
 *   <li>只有「<strong>独占一行且完全匹配</strong> {@code ==NEXORA:S<digits>== } 且 id
 *       <strong>在本次请求的预期 id 集合里</strong>」的行才当节头 ——
 *       日志正文里出现的同形行（含**不在预期里的** id）都当内容；</li>
 *   <li>节结构<strong>从节尾锚定</strong>：{@code FILE} 节的最后两行是
 *       {@code cursor=…} 与 {@code rc=…}；其余类型最后一行是 {@code rc=…}。
 *       ⚠️ 不全文搜索 {@code rc=}（正文里可能有）；</li>
 *   <li>节缺失（一半命令没跑）→ <strong>该节不在返回的 map 里</strong>（不是「空节」）；</li>
 *   <li>{@code rc=} 行缺失 → {@code exitCode = null}（但节<strong>在</strong> —— 与 M11 语义一致）。</li>
 * </ol>
 *
 * <h2>⚠️ 一处如实登记的概率折衷（与 M11 逐字同款）</h2>
 * <p>正文里若出现「独占一行、完全匹配、且 id 恰在预期集合里」的节头 ——
 * 仍会被误判为节头。<strong>这不是「绝对安全」的设计，是概率足够低的折衷</strong>
 * （{@code 09} 用例 574：断言「至少不崩」+ 登记）。
 * ⚠️ 而 {@code rc=}/{@code cursor=} 的锚定在**节尾**：正文最后一行恰好是 {@code rc=数字}
 * 时会被吃掉一行（同族折衷）。
 */
public final class LogCompositeParser {

    /** 节头：独占一行、完全匹配。 */
    private static final Pattern SECTION_HEADER = Pattern.compile("^==NEXORA:S(\\d+)==$");

    /** {@code rc=<数字>}（含负号：信号退出）。 */
    private static final Pattern RC_LINE = Pattern.compile("^rc=(-?\\d+)$");

    private LogCompositeParser() {
    }

    /**
     * 一个节的结果。
     *
     * @param sourceId   源 id
     * @param exitCode   退出码（**标记存在但没读到 {@code rc=} 时为 {@code null}**）
     * @param output     这一节的输出（**不含** {@code rc=} / {@code cursor=} 行；
     *                   行尾换行已被拆分，调用方按行再分）
     * @param cursorEcho {@code cursor=} 的回显（仅 FILE 节有；缺失为 {@code null}）
     */
    public record SectionResult(long sourceId, Integer exitCode, String output, String cursorEcho) {
    }

    /**
     * 切分复合输出。
     *
     * @param stdout 复合脚本的完整 stdout
     * @param expectedSourceIds 本次请求包含的源 id（**不在其中的节头不当节头**）
     * @return 源 id → 节结果（**没有出现的节不在 map 里**）
     */
    public static Map<Long, SectionResult> parse(String stdout, Collection<Long> expectedSourceIds) {
        Map<Long, SectionResult> result = new HashMap<>();
        if (stdout == null || stdout.isEmpty()) {
            return result;
        }
        Set<Long> expected = Set.copyOf(expectedSourceIds);
        List<String> lines = List.of(stdout.split("\n", -1));
        Long currentId = null;
        List<String> buffer = new ArrayList<>();
        for (String line : lines) {
            Matcher header = SECTION_HEADER.matcher(line);
            if (header.matches()) {
                long id = Long.parseLong(header.group(1));
                if (expected.contains(id)) {
                    finishSection(result, currentId, buffer);
                    currentId = id;
                    buffer.clear();
                    continue;
                }
                // ⚠️ 不在预期集合里的同形行 = 内容（用例 573）
            }
            if (currentId != null) {
                buffer.add(line);
            }
        }
        finishSection(result, currentId, buffer);
        return result;
    }

    /**
     * 收尾一个节（从节尾锚定解析 {@code cursor=} / {@code rc=}）。
     *
     * @param result  结果收集器
     * @param sourceId 节 id（可空 = 还没遇到任何节）
     * @param lines   节的原始行（**会被消费** —— 从尾部摘掉结构行）
     */
    private static void finishSection(
            Map<Long, SectionResult> result, Long sourceId, List<String> lines) {
        if (sourceId == null) {
            return;
        }
        // 尾部可能是：…[cursor=…][rc=…][尾随空行]。先剥尾随空行（split(-1) 会留一个）。
        int end = lines.size();
        while (end > 0 && lines.get(end - 1).isEmpty()) {
            end--;
        }
        String cursorEcho = null;
        if (end > 0 && lines.get(end - 1).startsWith("cursor=")) {
            cursorEcho = lines.get(end - 1).substring("cursor=".length());
            end--;
        }
        Integer exitCode = null;
        if (end > 0) {
            Matcher rc = RC_LINE.matcher(lines.get(end - 1));
            if (rc.matches()) {
                exitCode = Integer.parseInt(rc.group(1));
                end--;
            }
        }
        String output = String.join("\n", lines.subList(0, Math.max(0, end)));
        result.put(sourceId, new SectionResult(sourceId, exitCode, output, cursorEcho));
    }

    /**
     * 便捷：取某节的游标回显。
     *
     * @param sections 解析结果
     * @param sourceId 源 id
     * @return 游标回显（没有节 / 没有回显时为空）
     */
    public static Optional<String> cursorEchoOf(Map<Long, SectionResult> sections, long sourceId) {
        SectionResult section = sections.get(sourceId);
        if (section == null || section.cursorEcho() == null) {
            return Optional.empty();
        }
        return Optional.of(section.cursorEcho());
    }
}
