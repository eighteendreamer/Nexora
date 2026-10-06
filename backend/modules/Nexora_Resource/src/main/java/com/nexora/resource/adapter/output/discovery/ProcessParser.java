package com.nexora.resource.adapter.output.discovery;

import com.nexora.resource.domain.model.ProcessEntry;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@code ps -eo pid,user,%cpu,%mem,args --no-headers} 的解析器（纯函数）。
 *
 * <h2>⚠️⚠️ 它与其它解析器有一处根本差异：<u>它不落库</u></h2>
 * <p>{@code 00-scope} D6：进程是<strong>按需拉取</strong>的即时快照。
 * 本解析器因此<strong>没有对应的实体与表</strong> ——
 * 它的产物直接进接口响应（{@code 04-api-contract} §3.7）。
 *
 * <h2>⚠️⚠️ 为什么必须选 {@code %cpu} 与 {@code %mem} 两列</h2>
 * <p>{@code 07-ui-pages} §2.4 的表格是
 * <strong>PID / 用户 / 命令 / CPU% / 内存%</strong> ——
 * 前 4 项之外的两列<strong>必须由命令输出</strong>。
 * <p>⚠️ 初稿的命令是 {@code ps -eo pid,user,comm,args}：
 * 它<strong>按 CPU 排序却不输出 CPU</strong>，因此那两列<strong>永远填不上</strong>，
 * 而界面不会报错，只会显示空白。
 *
 * <h2>⚠️⚠️ 列的顺序即协议</h2>
 * <p>{@code ps} 按 {@code -o} 里的顺序输出，因此「第 1 列是 pid」是
 * <strong>本解析器与命令之间的契约</strong>。改命令的列顺序会让这里<strong>静默错位</strong> ——
 * 例如把 {@code user} 与 {@code %cpu} 对调，会得到「用户名叫 2.1」。
 * <p>因此 {@link com.nexora.resource.application.ResourceOperationService}
 * <strong>不自己拼命令</strong>，而是调
 * {@link DiscoveryCommandCatalog#processesCommand(int)} —— 命令只有一处定义。
 *
 * <h2>⚠️ 单行失败不让整节失败</h2>
 * <p>与其它解析器同源：解析不出的行<strong>跳过并记 WARN</strong>，
 * 保留其余 —— 否则一行异常（例如某个进程的 args 里有换行）会让整页空白。
 */
public final class ProcessParser {

    private static final Logger log = LoggerFactory.getLogger(ProcessParser.class);

    /** 固定列数（pid / user / %cpu / %mem），之后全是 args。 */
    private static final int FIXED_COLUMNS = 4;

    /** {@code split} 的分段数：4 个固定列 + 1 段「其余」。 */
    private static final int SPLIT_LIMIT = FIXED_COLUMNS + 1;

    /** 工具类，不实例化。 */
    private ProcessParser() {
    }

    /**
     * 解析一节输出。
     *
     * @param sectionOutput {@code ps} 的输出（可为 {@code null}）
     * @return 进程列表；**解析不出的行被跳过**
     */
    public static List<ProcessEntry> parse(String sectionOutput) {
        if (sectionOutput == null || sectionOutput.isBlank()) {
            return List.of();
        }
        List<ProcessEntry> entries = new ArrayList<>();
        for (String line : sectionOutput.split("\\R")) {
            toEntry(line).ifPresent(entries::add);
        }
        return List.copyOf(entries);
    }

    /**
     * 一行 → 进程。
     *
     * @param line 行
     * @return 进程；形状不符时为空
     */
    private static java.util.Optional<ProcessEntry> toEntry(String line) {
        if (line == null || line.isBlank()) {
            return java.util.Optional.empty();
        }
        // ⚠️ 必须 limit：args 里含空格，不 limit 会把命令行切成很多段
        String[] parts = line.trim().split("\\s+", SPLIT_LIMIT);
        if (parts.length < SPLIT_LIMIT) {
            // 列数不足 —— 也可能是「没带 --no-headers 时的表头」，一并跳过
            log.debug("进程行字段不足，已跳过：{}", line);
            return java.util.Optional.empty();
        }
        Long pid = parseLong(parts[0]);
        if (pid == null) {
            log.debug("进程行 pid 不是数字，已跳过：{}", line);
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(new ProcessEntry(
                pid,
                parts[1],
                parts[FIXED_COLUMNS],
                parseDouble(parts[2]),
                parseDouble(parts[3])));
    }

    /**
     * 解析整数。
     *
     * @param raw 原串
     * @return 数值；解析失败时为 {@code null}
     */
    private static Long parseLong(String raw) {
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * 解析小数。
     *
     * <p>⚠️ <strong>解析失败返回 {@code null} 而不是 0</strong> ——
     * 「采不到」与「是 0%」在界面上是两件事（{@code 01-module-design} D2）。
     *
     * @param raw 原串
     * @return 数值；解析失败时为 {@code null}
     */
    private static Double parseDouble(String raw) {
        try {
            return Double.valueOf(raw.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
