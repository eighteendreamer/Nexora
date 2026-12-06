package com.nexora.log.application;

import com.nexora.log.domain.model.LogLine;
import com.nexora.log.domain.model.LogSource;
import com.nexora.log.domain.service.CursorAdvance;
import com.nexora.log.domain.service.LogCompositeParser;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 「一节原始输出 → 行 + 新游标」的装配器 —— <strong>采集编排与「立即采集」共用</strong>。
 *
 * <h2>⚠️ 三类的行时间戳来源不同（逐一登记）</h2>
 * <table border="1">
 *   <caption>时间戳</caption>
 *   <tr><th>类型</th><th>来源</th></tr>
 *   <tr><td>{@code SYSTEMD}</td><td>JSON 的 {@code __REALTIME_TIMESTAMP}（微秒 —— journald 的原生精度）</td></tr>
 *   <tr><td>{@code DOCKER}</td><td>行首的 {@code --timestamps} 前缀（纳秒）</td></tr>
 *   <tr><td>{@code FILE}</td><td>⚠️ <strong>合成</strong>：采集时刻 + 行序（+1ns/行）—— 日志正文里没有可靠的时间戳
 *       （不解析正文是 v1 的既定取舍）。合成值保证<strong>批内严格递增</strong>，
 *       于是「同纳秒翻页」在 FILE 源上不会发生（DOCKER/SYSTEMD 才可能）</td></tr>
 * </table>
 *
 * <h2>⚠️ 已知不完美（如实登记，不装作没有）</h2>
 * <ul>
 *   <li>{@code FILE} 的<strong>未完成行</strong>：{@code head -c} 截断时最后一行可能是半行，
 *       且它的字节已计入游标 —— 下一轮会把<strong>残段</strong>作为新行推上去（两段碎片）。
 *       选择「片段」而不是「丢弃」因为：正常的「末行无换行」是<strong>完整行</strong>，
 *       丢弃它才是真正的丢数据（登记，{@code 02} §九 同族）；</li>
 *   <li>{@code SYSTEMD} 的 {@code MESSAGE} 二进制字段（journald 的数组形态）<strong>跳过</strong>
 *       并计入 {@code malformedLines}；</li>
 *   <li>{@code DOCKER} 的边界行按 {@code CursorAdvance.afterDockerCursor}
 *       <strong>丢弃 {@code ts ≤ 游标}</strong>（E6 实测：{@code --since} 含边界）。</li>
 * </ul>
 */
@Component("logReadAssembler")
public class LogReadAssembler {

    /** 单条合并后日志的最大字符上限（防异常正则把整批日志无界拼成单行）。 */
    static final int MAX_MULTILINE_CHARS = 16 * 1024;

    private final JsonMapper jsonMapper;

    /**
     * 构造。
     *
     * @param jsonMapper JSON 解析器（journald 的 JSON 行）
     */
    public LogReadAssembler(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    /**
     * 装配结果。
     *
     * @param lines         行（按时间递增；可能为空）
     * @param nextCursor    新游标（推 Loki <strong>成功后</strong>才落库 —— 由调用方执行）
     * @param malformedLines 解析失败被跳过的行数（> 0 时应记 WARN）
     */
    public record Assembly(List<LogLine> lines, String nextCursor, int malformedLines) {
    }

    /**
     * 装配一节。
     *
     * @param source  源
     * @param cursor  旧游标
     * @param section 解析出的节
     * @param now     采集时刻（FILE 的合成时间戳基准）
     * @return 装配结果
     */
    public Assembly assemble(
            LogSource source, String cursor, LogCompositeParser.SectionResult section,
            Instant now) {
        Assembly raw = switch (source.kind()) {
            case FILE -> assembleFile(source, cursor, section, now);
            case SYSTEMD -> assembleSystemd(source, cursor, section);
            case DOCKER -> assembleDocker(source, cursor, section);
        };
        if (source.multilinePattern() == null || raw.lines().size() <= 1) {
            return raw;
        }
        return new Assembly(
                foldMultiline(raw.lines(), source.multilinePattern()),
                raw.nextCursor(),
                raw.malformedLines());
    }

    /**
     * 按首行正则合并多行日志（例如 Java/Python/Go 异常堆栈续行）。
     *
     * <p>命中正则的行开启新日志条目，未命中的续行用换行符追加至前一条日志，
     * 并在超过 {@value #MAX_MULTILINE_CHARS} 字符时强制截断开启新条以保障内存有界。
     *
     * @param lines       已解析的原始日志行
     * @param patternText 首行匹配正则
     * @return 合并后的日志行列表
     */
    static List<LogLine> foldMultiline(List<LogLine> lines, String patternText) {
        if (lines.size() <= 1 || patternText == null || patternText.isBlank()) {
            return lines;
        }
        Pattern startPattern;
        try {
            startPattern = Pattern.compile(patternText);
        } catch (PatternSyntaxException ignored) {
            return lines;
        }
        List<LogLine> folded = new ArrayList<>();
        LogLine first = lines.get(0);
        Instant currentTimestamp = first.timestamp();
        long currentSourceId = first.sourceId();
        StringBuilder buffer = new StringBuilder(first.line());

        for (int i = 1; i < lines.size(); i++) {
            LogLine next = lines.get(i);
            boolean startsNewEntry = startPattern.matcher(next.line()).find();
            boolean exceedsCap = buffer.length() + 1 + next.line().length() > MAX_MULTILINE_CHARS;
            if (startsNewEntry || exceedsCap) {
                folded.add(new LogLine(currentTimestamp, buffer.toString(), currentSourceId));
                currentTimestamp = next.timestamp();
                currentSourceId = next.sourceId();
                buffer = new StringBuilder(next.line());
            } else {
                buffer.append('\n').append(next.line());
            }
        }
        folded.add(new LogLine(currentTimestamp, buffer.toString(), currentSourceId));
        return folded;
    }

    /**
     * {@code FILE}：正文原样成行；游标取节的 {@code cursor=} 回显（缺失时保持不变）。
     *
     * @param source  源
     * @param cursor  旧游标
     * @param section 节
     * @param now     合成时间戳基准
     * @return 装配结果
     */
    private static Assembly assembleFile(
            LogSource source, String cursor, LogCompositeParser.SectionResult section,
            Instant now) {
        List<LogLine> lines = new ArrayList<>();
        String output = section.output();
        if (!output.isEmpty()) {
            String[] parts = output.split("\n", -1);
            int last = parts.length;
            // ⚠️ 只剥「末尾换行产生的空尾巴」；中间的空白行是真实日志行，保留。
            if (last > 0 && parts[last - 1].isEmpty()) {
                last--;
            }
            for (int i = 0; i < last; i++) {
                // ⚠️ 合成时间戳：采集时刻 + 行序（+1ns/行）—— 批内严格递增。
                lines.add(new LogLine(now.plusNanos(i), parts[i], source.id()));
            }
        }
        String nextCursor = section.cursorEcho() != null ? section.cursorEcho() : cursor;
        return new Assembly(lines, nextCursor, 0);
    }

    /**
     * {@code SYSTEMD}：逐行 JSON；{@code __CURSOR} 取最后一条解析成功者。
     *
     * @param source  源
     * @param cursor  旧游标
     * @param section 节
     * @return 装配结果
     */
    private Assembly assembleSystemd(
            LogSource source, String cursor, LogCompositeParser.SectionResult section) {
        List<LogLine> lines = new ArrayList<>();
        int malformed = 0;
        String lastCursor = null;
        for (String part : section.output().split("\n", -1)) {
            if (part.isEmpty()) {
                continue;
            }
            try {
                JsonNode node = jsonMapper.readTree(part);
                JsonNode messageNode = node.get("MESSAGE");
                JsonNode microsNode = node.get("__REALTIME_TIMESTAMP");
                if (messageNode == null || microsNode == null) {
                    malformed++;
                    continue;
                }
                long micros = Long.parseLong(microsNode.asString());
                Instant timestamp = Instant.ofEpochSecond(
                        Math.floorDiv(micros, 1_000_000L),
                        Math.floorMod(micros, 1_000_000L) * 1_000L);
                lines.add(new LogLine(timestamp, messageNode.asString(), source.id()));
                String entryCursor = node.path("__CURSOR").asString();
                if (!entryCursor.isEmpty()) {
                    lastCursor = entryCursor;
                }
            } catch (JacksonException | NumberFormatException ex) {
                // ⚠️ 单行坏掉不炸整节 —— 只捕**具体的**解析类异常
                //    （checkstyle IllegalCatch 禁 catch RuntimeException/Exception）。
                malformed++;
            }
        }
        return new Assembly(
                lines, CursorAdvance.advanceJournalCursor(cursor, lastCursor), malformed);
    }

    /**
     * {@code DOCKER}：行首时间戳 + 内容；边界行（{@code ts ≤ 游标}）丢弃。
     *
     * @param source  源
     * @param cursor  旧游标
     * @param section 节
     * @return 装配结果
     */
    private static Assembly assembleDocker(
            LogSource source, String cursor, LogCompositeParser.SectionResult section) {
        List<LogLine> lines = new ArrayList<>();
        int malformed = 0;
        String lastTimestamp = null;
        for (String part : section.output().split("\n", -1)) {
            if (part.isEmpty()) {
                continue;
            }
            int space = part.indexOf(' ');
            if (space <= 0) {
                malformed++;
                continue;
            }
            String timestampText = part.substring(0, space);
            String content = part.substring(space + 1);
            try {
                Instant timestamp = Instant.parse(timestampText);
                if (!CursorAdvance.afterDockerCursor(cursor, timestampText)) {
                    continue;
                }
                lines.add(new LogLine(timestamp, content, source.id()));
                lastTimestamp = timestampText;
            } catch (DateTimeParseException ex) {
                // ⚠️ 具体类型（checkstyle IllegalCatch）。
                malformed++;
            }
        }
        return new Assembly(
                lines, CursorAdvance.advanceDockerCursor(cursor, lastTimestamp), malformed);
    }
}
