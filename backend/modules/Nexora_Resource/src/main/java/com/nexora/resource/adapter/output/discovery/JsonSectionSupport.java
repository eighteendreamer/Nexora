package com.nexora.resource.adapter.output.discovery;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@code {{json .}}} 输出的<strong>共用解析支持</strong>（纯函数工具类）。
 *
 * <h2>⚠️⚠️ 为什么需要它</h2>
 * <p>{@code docker images} / {@code volume ls} / {@code network ls} 的
 * {@code --format '{{json .}}'} 输出<strong>形状相同</strong>：
 * <strong>每行一个 JSON 对象，且所有值都是字符串</strong>（{@code "Containers":"1"}）。
 *
 * <p>若每个解析器各写一遍「按行切 + 逐行 parse + 单行失败跳过」，
 * <strong>容错行为会分叉</strong>（一个跳过一个抛错）。
 * <p><strong>判据：同一条规则只能有一个实现</strong>（AGENTS.md 硬约束 ②）。
 *
 * <h2>⚠️ 用<u>组合</u>而不是继承</h2>
 * <p>初稿把它写成抽象基类，让三个解析器 {@code extends} 它 ——
 * 而子类要调 {@code super()}，因此基类的构造器<strong>不能是 private</strong>，
 * 于是 Checkstyle 的 {@code HideUtilityClassConstructor} 会红
 * （「一个只有静态成员的类不该有公开构造器」）。
 * <p>→ 改成 <strong>final 工具类 + 静态方法</strong>，三个解析器<strong>调用</strong>它。
 * <p><strong>判据：这里没有「多态」的需求（三个解析器不共享实例状态），
 * 因此继承只带来约束，不带来能力。</strong>
 *
 * <h2>⚠️ 值全是字符串 —— 所以解析成 {@code Map<String,String>}</h2>
 * <p><strong>实测</strong>：{@code {"Containers":"1","Size":"1.92GB","Tag":"latest",…}} ——
 * 连数字也是字符串。因此不做类型推断，需要数字的地方由调用方转。
 *
 * <h2>⚠️ 单行失败<u>不</u>让整节失败</h2>
 * <p>跳过那一行并记 WARN —— 一行坏数据不该让整类资源为空。
 */
final class JsonSectionSupport {

    private static final Logger log = LoggerFactory.getLogger(JsonSectionSupport.class);

    /** ⚠️ {@code ObjectMapper} 的读写是线程安全的（配置完成后）。 */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 工具类，不实例化。 */
    private JsonSectionSupport() {
    }

    /**
     * 按行解析成「字段 → 值」的映射。
     *
     * @param sectionOutput 该节输出
     * @return 每行的字段映射（**解析失败的行被跳过**）
     */
    static List<Map<String, String>> parseLines(String sectionOutput) {
        if (sectionOutput == null || sectionOutput.isBlank()) {
            return List.of();
        }
        return sectionOutput.lines()
                .map(String::trim)
                .filter(line -> !line.isEmpty())
                .flatMap(line -> parseLine(line).stream())
                .toList();
    }

    /**
     * 解析一行 JSON。
     *
     * @param line 一行
     * @return 字段映射；解析失败时为空
     */
    private static Optional<Map<String, String>> parseLine(String line) {
        try {
            return Optional.of(MAPPER.readValue(line, new TypeReference<Map<String, String>>() {}));
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            log.warn("JSON 行解析失败，已跳过：{}",
                    line.length() > 120 ? line.substring(0, 120) + "…" : line);
            return Optional.empty();
        }
    }

    /**
     * 取一个字段（**去掉 {@code <none>} 这类占位值**）。
     *
     * <p>⚠️ <strong>实测</strong>：{@code docker images} 的 {@code Digest} 在无摘要时是
     * {@code "<none>"}（<strong>带尖括号</strong>，不是空串）。
     * 直接展示会让界面出现 {@code <none>}。
     *
     * @param row  字段映射
     * @param name 字段名
     * @return 值；缺失 / 空 / 占位时为 {@code null}
     */
    static String value(Map<String, String> row, String name) {
        String value = row.get(name);
        if (value == null || value.isBlank() || "<none>".equals(value)) {
            return null;
        }
        return value.trim();
    }
}
