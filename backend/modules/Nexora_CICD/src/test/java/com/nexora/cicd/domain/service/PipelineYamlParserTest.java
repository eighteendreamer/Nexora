package com.nexora.cicd.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.cicd.domain.model.PipelineDefinition;
import com.nexora.core.common.exception.NexoraException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * {@link PipelineYamlParser} 的单元测试（{@code 09-test-plan.md} §3.1 的落点，用例 1051–1075）。
 *
 * <p>三组：正例（1051–1058）/ 三层防护与误拒边界（1059–1074）/ 语义与位置（1075 及构造器）。
 * 所有期望值来自 <strong>E2 的实测矩阵</strong>（{@code 01-module-design.md} D103），不是照文档设想。
 */
class PipelineYamlParserTest {

    private final PipelineYamlParser parser = new PipelineYamlParser();

    @Nested
    @DisplayName("正例（051–1058 组）")
    class 正例 {

        @Test
        void 最小定义_单stage单step() {
            PipelineDefinition definition =
                    parser.parse("stages:\n  - name: build\n    steps:\n      - name: s\n        run: echo hi\n");

            assertThat(definition.stages()).hasSize(1);
            assertThat(definition.stages().get(0).name()).isEqualTo("build");
            assertThat(definition.stages().get(0).steps()).hasSize(1);
            assertThat(definition.stages().get(0).steps().get(0).run()).isEqualTo("echo hi");
            assertThat(definition.stages().get(0).steps().get(0).timeoutSeconds()).isNull();
        }

        @Test
        void 多stage多step_顺序保留() {
            PipelineDefinition definition =
                    parser.parse(
                            """
                            stages:
                              - name: build
                                steps:
                                  - name: compile
                                    run: mvn -q package
                                  - name: test
                                    run: mvn -q test
                              - name: publish
                                steps:
                                  - name: push
                                    run: echo done
                            """);

            assertThat(definition.stages()).extracting(PipelineDefinition.Stage::name)
                    .containsExactly("build", "publish");
            assertThat(definition.stages().get(0).steps())
                    .extracting(PipelineDefinition.Step::name)
                    .containsExactly("compile", "test");
        }

        @Test
        void timeoutSeconds可选_合法范围与边界值() {
            PipelineDefinition definition =
                    parser.parse(
                            """
                            stages:
                              - name: build
                                steps:
                                  - name: a
                                    run: echo 1
                                    timeoutSeconds: 1
                                  - name: b
                                    run: echo 2
                                    timeoutSeconds: 600
                            """);

            assertThat(definition.stages().get(0).steps().get(0).timeoutSeconds()).isEqualTo(1);
            assertThat(definition.stages().get(0).steps().get(1).timeoutSeconds()).isEqualTo(600);
        }

        @Test
        void 注释与空行() {
            PipelineDefinition definition =
                    parser.parse(
                            """
                            # 一条注释
                            stages:
                              # stage 前的注释

                              - name: build
                                steps:
                                  - name: s
                                    run: echo hi # 行尾注释
                            """);

            assertThat(definition.stages()).hasSize(1);
        }

        @Test
        void 多行run_块标量() {
            PipelineDefinition definition =
                    parser.parse(
                            """
                            stages:
                              - name: build
                                steps:
                                  - name: s
                                    run: |
                                      set -e
                                      echo one
                                      echo two
                            """);

            String run = definition.stages().get(0).steps().get(0).run();
            assertThat(run).contains("set -e").contains("echo one").contains("echo two");
        }

        @Test
        void 脚本里的冒号与常见符号不参与解析() {
            PipelineDefinition definition =
                    parser.parse(
                            """
                            stages:
                              - name: build
                                steps:
                                  - name: s
                                    run: ./run.sh --url http://x:8080/a
                            """);

            assertThat(definition.stages().get(0).steps().get(0).run())
                    .isEqualTo("./run.sh --url http://x:8080/a");
        }
    }

    @Nested
    @DisplayName("三层防护①：原文预检（1059–1064 组）")
    class 预检 {

        @Test
        void 拒绝别名_星号后紧跟字母() {
            assertCode(
                    "stages:\n  - name: *defaults\n    steps: []\n",
                    CiErrorCode.CI_YAML_FORBIDDEN_SYNTAX);
        }

        @Test
        void 拒绝锚_与号后紧跟字母() {
            assertCode(
                    "stages:\n  - name: &defaults build\n    steps: []\n",
                    CiErrorCode.CI_YAML_FORBIDDEN_SYNTAX);
        }

        @Test
        void 拒绝类型标签() {
            assertCode(
                    "stages: !!str x\n",
                    CiErrorCode.CI_YAML_FORBIDDEN_SYNTAX);
        }

        @Test
        void 预检消息带行号与token() {
            NexoraException error =
                    catchCode("stages:\n  - name: a\n    steps:\n      - name: *x\n        run: echo\n",
                            CiErrorCode.CI_YAML_FORBIDDEN_SYNTAX);

            assertThat(error.getMessage()).contains("第 4 行").contains("*x");
        }
    }

    @Nested
    @DisplayName("⚠️ 误拒边界（1065–1068 组——已登记的代价，钉住行为而不是假装没有）")
    class 误拒边界 {

        @Test
        void 放行_glob星号后非字母() {
            PipelineDefinition definition =
                    parser.parse(
                            "stages:\n  - name: build\n    steps:\n      - name: s\n        run: ls *.txt\n");

            assertThat(definition.stages().get(0).steps().get(0).run()).isEqualTo("ls *.txt");
        }

        @Test
        void 放行_带空格的与与号() {
            PipelineDefinition definition =
                    parser.parse(
                            "stages:\n  - name: build\n    steps:\n      - name: s\n        run: make && make install\n");

            assertThat(definition.stages().get(0).steps().get(0).run()).isEqualTo("make && make install");
        }

        @Test
        void 放行_双星号() {
            PipelineDefinition definition =
                    parser.parse(
                            "stages:\n  - name: build\n    steps:\n      - name: s\n        run: echo '**'\n");

            assertThat(definition.stages().get(0).steps().get(0).run()).isEqualTo("echo '**'");
        }

        @Test
        void 放行_无空格的与与号() {
            PipelineDefinition definition =
                    parser.parse(
                            "stages:\n  - name: build\n    steps:\n      - name: s\n        run: a&&b\n");

            assertThat(definition.stages().get(0).steps().get(0).run()).isEqualTo("a&&b");
        }

        @Test
        void 放行_URL里的参数与号() {
            PipelineDefinition definition =
                    parser.parse(
                            "stages:\n  - name: build\n    steps:\n      - name: s\n        run: curl http://x?a=1&b=2\n");

            assertThat(definition.stages().get(0).steps().get(0).run())
                    .isEqualTo("curl http://x?a=1&b=2");
        }
    }

    @Nested
    @DisplayName("三层防护②③：重复键与未知字段（1071–1074 组）")
    class 严格面 {

        @Test
        void 拒绝重复键() {
            // E2 实测：默认取后者且不报错 → 必须 allowDuplicateKeys(false)。
            // ⚠️ 输入要**只有这一处违规**：实验发现（2026-10-13）带类型读取时
            //    构造器不变式（如 steps: []）会在重复键检测**之前**触发——
            //    「两种违规并存时报告哪一个」取决于求值顺序，因此用例逐条单测。
            assertCode(
                    "stages:\n  - name: one\n    steps:\n      - name: s1\n        run: echo a\n"
                            + "stages:\n  - name: two\n    steps:\n      - name: s2\n        run: echo b\n",
                    CiErrorCode.CI_YAML_INVALID);
        }

        @Test
        void 拒绝未知顶层字段() {
            assertCode(
                    "stages:\n  - name: build\n    steps:\n      - name: s\n        run: echo\nsurprise: 1\n",
                    CiErrorCode.CI_YAML_INVALID);
        }

        @Test
        void 拒绝未知step字段_Woodpecker风格误抄() {
            // ⚠️ `image:` 是 Woodpecker 的字段（容器执行模型）——M14 无容器（D2），
            //    照抄它会静默失去语义 → 必须 400（fail-closed）。
            assertCode(
                    "stages:\n  - name: build\n    steps:\n      - name: s\n        image: golang\n        run: go build\n",
                    CiErrorCode.CI_YAML_INVALID);
        }
    }

    @Nested
    @DisplayName("语义与位置（1075 及构造器不变式）")
    class 语义 {

        @Test
        void 语法错误_消息带行列() {
            NexoraException error =
                    catchCode("stages: [unclosed\nrunner: x\n", CiErrorCode.CI_YAML_INVALID);

            // 照 E2 实测：解析器的位置信息带 line / column —— 原样透出，不加工。
            assertThat(error.getMessage()).contains("line").contains("column");
        }

        @Test
        void 空输入() {
            assertCode("   ", CiErrorCode.CI_YAML_INVALID);
        }

        @Test
        void 空stages_转定义不合法() {
            assertCode("stages: []\n", CiErrorCode.CI_DEFINITION_INVALID);
        }

        @Test
        void stage无steps() {
            assertCode("stages:\n  - name: build\n    steps: []\n", CiErrorCode.CI_DEFINITION_INVALID);
        }

        @Test
        void step无run() {
            assertCode(
                    "stages:\n  - name: build\n    steps:\n      - name: s\n        run: '  '\n",
                    CiErrorCode.CI_DEFINITION_INVALID);
        }

        @Test
        void 重复step名_跨stage也拒() {
            assertCode(
                    """
                    stages:
                      - name: one
                        steps:
                          - name: same
                            run: echo 1
                      - name: two
                        steps:
                          - name: same
                            run: echo 2
                    """,
                    CiErrorCode.CI_DEFINITION_INVALID);
        }

        @Test
        void run超8KB() {
            String giant = "echo " + "x".repeat(PipelineDefinition.MAX_RUN_BYTES);
            assertCode(
                    "stages:\n  - name: build\n    steps:\n      - name: s\n        run: " + giant + "\n",
                    CiErrorCode.CI_DEFINITION_INVALID);
        }

        @Test
        void timeout越界_601与0() {
            assertCode(
                    "stages:\n  - name: build\n    steps:\n      - name: s\n        run: echo\n        timeoutSeconds: 601\n",
                    CiErrorCode.CI_DEFINITION_INVALID);
            assertCode(
                    "stages:\n  - name: build\n    steps:\n      - name: s\n        run: echo\n        timeoutSeconds: 0\n",
                    CiErrorCode.CI_DEFINITION_INVALID);
        }
    }

    private void assertCode(String yaml, CiErrorCode expected) {
        catchCode(yaml, expected);
    }

    private NexoraException catchCode(String yaml, CiErrorCode expected) {
        return (NexoraException)
                assertThatThrownBy(() -> parser.parse(yaml))
                        .isInstanceOf(NexoraException.class)
                        .satisfies(
                                error ->
                                        assertThat(((NexoraException) error).getErrorCode())
                                                .as("错误码")
                                                .isEqualTo(expected))
                        .actual();
    }
}
