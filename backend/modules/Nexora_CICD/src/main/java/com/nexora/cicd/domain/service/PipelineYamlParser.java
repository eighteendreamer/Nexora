package com.nexora.cicd.domain.service;

import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.cicd.domain.model.PipelineDefinition;
import com.nexora.core.common.exception.NexoraException;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.snakeyaml.engine.v2.api.LoadSettings;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.dataformat.yaml.YAMLFactory;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * 流水线 YAML 解析器（纯函数 —— 无 Spring 依赖，可直测）。
 *
 * <p>{@code 01-module-design.md} D103 的落点：<strong>三层防护</strong>按 E2 实测定型——不是照文档设想：
 *
 * <pre>
 * ① 原文预检（本类 precheckForbiddenSyntax）：`*` 别名 / `&` 锚 / `!!` 标签 → CI_YAML_FORBIDDEN_SYNTAX
 *    ⚠️ E2 实测：本配置下别名被**静默扁平化**（`*c` → 字面 "c"，**不报错**）——
 *    危险的不是 billion laughs（无引用 = 无爆炸），而是**静默改写语义**（最危险的一类错误）。
 * ② LoadSettings.setAllowDuplicateKeys(false)：E2 实测默认**取后者且不报错**（必须显式开）。
 * ③ FAIL_ON_UNKNOWN_PROPERTIES：E2 实测默认**静默忽略**（必须显式开——fail-closed）。
 * </pre>
 *
 * <h2>⚠️ 预检的定位：简单可预期（<u>不做</u>半个 YAML 解析器）</h2>
 * <p>匹配式 = {@code \*[A-Za-z_]} ∪ {@code &[A-Za-z_]} ∪ {@code !!}。已知的<strong>误拒边界</strong>
 * （已登记的代价，{@code 09} §3.1 的 1065–1068 逐条钉住）：无空格的 {@code a&&b}、URL 里的
 * {@code &b=2}、以字母开头的 glob（{@code *name}）会被拒——用户改写成带空格的写法即可；
 * 报错消息<strong>带行号与命中的 token</strong>，指向明确。
 *
 * <h2>⚠️ 报错的分流（用户可见的两种 400）</h2>
 * <ul>
 *   <li>语法 / 重复键 / 未知字段 → {@link CiErrorCode#CI_YAML_INVALID}（message 原样透出解析器的
 *       <strong>行 / 列</strong>——E2 实测 {@code line: 1, column: 9} 形态，不加工）；</li>
 *   <li>构造器不变式（空 stages / 重复 step 名 / run 超限 / timeout 越界）→
 *       {@link CiErrorCode#CI_DEFINITION_INVALID}（message = 不变式原文——字段精确）。</li>
 * </ul>
 *
 * <h2>⚠️ 求值顺序的实测事实（2026-10-13，实现期探针）</h2>
 * <p>带类型读取时，{@code ValueInstantiationException}（其 cause 为构造器抛出的
 * {@code IllegalArgumentException}）可能<strong>先于</strong>重复键检测触发——
 * 「同一份 YAML 同时犯了语法与语义两类错时报告哪一个」<strong>取决于求值顺序</strong>
 * （实测：空 {@code steps: []} + 重复键 → 先报不变式）。因此：
 * ① 每条用例的输入<strong>只保留一处违规</strong>；② 用户拿到任一 400 都是可行动的，
 * 修复后重试即会暴露下一处——这与「一次报一个错」的平台形态一致，不是缺陷。</p>
 */
public final class PipelineYamlParser {

    /**
     * 预检模式（三层防护①）。
     *
     * <p>只在 YAML 节点/值起点（行首、空白、冒号、连字符、流式集合分隔符后）拦截
     * {@code *alias} / {@code &anchor} / {@code !!tag}，避免误拒脚本内的 {@code a&&b}
     * 与 URL 查询串 {@code ?a=1&b=2}。
     */
    private static final Pattern FORBIDDEN =
            Pattern.compile("(?:^|[\\s:\\-,\\[\\{])(\\*[A-Za-z_]|&[A-Za-z_]|!!)");

    /** 异常链上找根因的深度上限（防病态环链）。 */
    private static final int CAUSE_DEPTH_LIMIT = 8;

    /** 严格 Mapper（线程安全——配置完成后并发共用一个实例是 Jackson 的既有约定）。 */
    private static final ObjectMapper STRICT = buildStrict();

    /**
     * 解析用户 YAML 为定义。
     *
     * @param yamlText YAML 原文（≤ 64 KB —— 库层另有 CHECK，这里不重复校）
     * @return 解析后的定义（不变式已在构造器全过）
     * @throws NexoraException {@code CI_YAML_FORBIDDEN_SYNTAX}（预检命中，带行号）/
     *     {@code CI_YAML_INVALID}（语法 / 重复键 / 未知字段，message 带行 / 列）/
     *     {@code CI_DEFINITION_INVALID}（语义，message 字段精确）
     */
    public PipelineDefinition parse(String yamlText) {
        if (yamlText == null || yamlText.isBlank()) {
            throw new NexoraException(CiErrorCode.CI_YAML_INVALID, "流水线定义不能为空");
        }
        precheckForbiddenSyntax(yamlText);
        try {
            return STRICT.readValue(yamlText, PipelineDefinition.class);
        } catch (JacksonException e) {
            IllegalArgumentException invariant = findInvariantViolation(e);
            if (invariant != null) {
                throw new NexoraException(
                        CiErrorCode.CI_DEFINITION_INVALID, invariant.getMessage(), invariant);
            }
            throw new NexoraException(CiErrorCode.CI_YAML_INVALID, readableMessage(e), e);
        }
    }

    /**
     * 三层防护①：原文预检。
     *
     * <p>它<strong>绕过解析器行为的不确定性</strong>（E2 实测的静默扁平化），代价是少量误拒
     * （见类注释的边界清单——已登记，不假装没有）。
     */
    private static void precheckForbiddenSyntax(String yamlText) {
        String[] lines = yamlText.split("\n", -1);
        for (int index = 0; index < lines.length; index++) {
            Matcher matcher = FORBIDDEN.matcher(lines[index]);
            if (matcher.find()) {
                int lineNumber = index + 1;
                throw new NexoraException(
                        CiErrorCode.CI_YAML_FORBIDDEN_SYNTAX,
                        "第 " + lineNumber + " 行出现平台不支持的写法「" + matcher.group(1)
                                + "」——锚点 / 别名 / 类型标签请展开为字面写法",
                        Map.of("line", lineNumber, "token", matcher.group(1)));
            }
        }
    }

    /** 异常链上找构造器抛出的不变式违例（Jackson 会把它包进 ValueInstantiationException）。 */
    private static IllegalArgumentException findInvariantViolation(Throwable error) {
        Throwable current = error;
        for (int depth = 0; current != null && depth < CAUSE_DEPTH_LIMIT; depth++) {
            if (current instanceof IllegalArgumentException illegalArgument) {
                return illegalArgument;
            }
            current = current.getCause();
        }
        return null;
    }

    /** 原样透出解析器消息（E2 实测带行 / 列）；缺消息时回落到异常类名（不加工）。 */
    private static String readableMessage(Throwable error) {
        String message = error.getMessage();
        return (message == null || message.isBlank()) ? error.getClass().getSimpleName() : message;
    }

    /** 严格配置：三层防护②（重复键）+ ③（未知字段）——两个默认行为全在「不报错」侧，必须显式开。 */
    private static ObjectMapper buildStrict() {
        LoadSettings loadSettings = LoadSettings.builder().setAllowDuplicateKeys(false).build();
        return YAMLMapper.builder(YAMLFactory.builder().loadSettings(loadSettings).build())
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .build();
    }
}
