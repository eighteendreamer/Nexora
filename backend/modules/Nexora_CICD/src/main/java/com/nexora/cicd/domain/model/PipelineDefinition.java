package com.nexora.cicd.domain.model;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 解析后的流水线定义（{@code 02-domain-model.md} §3.2 —— 也是 {@code parsed_json} 的读写形状）。
 *
 * <pre>
 * PipelineDefinition(stages: List&lt;Stage&gt;)
 *   Stage(name, steps: List&lt;Step&gt;)
 *     Step(name, run, timeoutSeconds?)
 * </pre>
 *
 * <h2>⚠️ 不变式放在<u>构造器</u>（唯一不可绕过处）</h2>
 * <p>两条路径都经过这里：① 解析器（用户 YAML → 本类型）；② jsonb 反序列化（{@code parsed_json} → 本类型）。
 * 构造器的检查是<strong>形状的最后一道</strong>——用户可见的报错消息由 {@code PipelineYamlParser} 的前置
 * 校验给出（它把 {@link IllegalArgumentException} 翻译成 {@code CI_DEFINITION_INVALID}），
 * 两条路径共用<strong>同一份</strong>不变式实现（不是两份）。
 *
 * <h2>⚠️ 硬上限（都是平台级常量，不是拍脑袋）</h2>
 * <ul>
 *   <li>{@code run} ≤ <strong>8 KB</strong>（UTF-8 字节口径——比 M10 命令通道的上限低得多，留足余量，
 *       {@code 02} §3.3 不变式 3）；</li>
 *   <li>{@code timeoutSeconds} ∈ [1, 600]（<strong>600 是 M10 门面的硬上限</strong>——{@code 01} D1；
 *       用户可以给更小值，不能给更大）；</li>
 *   <li>step 名在<strong>整条流水线内唯一</strong>（运行日志与状态都<strong>按名寻址</strong>——
 *       {@code 02} §3.3 不变式 2）。</li>
 * </ul>
 */
public record PipelineDefinition(List<Stage> stages) {

    /** 单个 step 的 run 长度上限（UTF-8 字节——与平台的字节口径一致）。 */
    public static final int MAX_RUN_BYTES = 8 * 1024;

    /** 单步超时的下界（秒）。 */
    public static final int MIN_TIMEOUT_SECONDS = 1;

    /** 单步超时的上界（秒）—— <strong>M10 门面的硬上限</strong>（{@code 01} D1）。 */
    public static final int MAX_TIMEOUT_SECONDS = 600;

    public PipelineDefinition {
        Objects.requireNonNull(stages, "stages 不能为空");
        if (stages.isEmpty()) {
            throw new IllegalArgumentException("stages 至少要有一个 stage");
        }
        stages = List.copyOf(stages);
        Set<String> stepNames = new HashSet<>();
        for (Stage stage : stages) {
            for (Step step : stage.steps()) {
                if (!stepNames.add(step.name())) {
                    throw new IllegalArgumentException(
                            "step 名「" + step.name() + "」在流水线内重复（日志与状态按名寻址）");
                }
            }
        }
    }

    /**
     * 一个 stage（{@code 02} §3.2）。
     *
     * @param name  stage 名（自由文本——平台不硬编码任何 stage 名）
     * @param steps 该 stage 的步骤（**串行**——它是列表）
     */
    public record Stage(String name, List<Step> steps) {

        public Stage {
            requireText(name, "stage 名");
            Objects.requireNonNull(steps, "stage「" + name + "」的 steps 不能为空");
            if (steps.isEmpty()) {
                throw new IllegalArgumentException("stage「" + name + "」至少要有一个 step");
            }
            steps = List.copyOf(steps);
        }
    }

    /**
     * 一个 step（{@code 02} §3.2）。
     *
     * @param name           step 名（流水线内唯一）
     * @param run            脚本原文（**单步的复合命令**——rc 看末条，见 {@code 09} §九）
     * @param timeoutSeconds 可选超时（[1, 600]；{@code null} = 用平台缺省）
     */
    public record Step(String name, String run, Integer timeoutSeconds) {

        public Step {
            requireText(name, "step 名");
            requireText(run, "step「" + name + "」的 run");
            int bytes = run.getBytes(StandardCharsets.UTF_8).length;
            if (bytes > MAX_RUN_BYTES) {
                throw new IllegalArgumentException(
                        "step「" + name + "」的 run 过长（" + bytes + " 字节 > 上限 " + MAX_RUN_BYTES + " 字节）");
            }
            if (timeoutSeconds != null
                    && (timeoutSeconds < MIN_TIMEOUT_SECONDS || timeoutSeconds > MAX_TIMEOUT_SECONDS)) {
                throw new IllegalArgumentException(
                        "step「" + name + "」的 timeoutSeconds 必须在 "
                                + MIN_TIMEOUT_SECONDS + "–" + MAX_TIMEOUT_SECONDS + " 秒之间");
            }
        }
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + "不能为空");
        }
    }
}
