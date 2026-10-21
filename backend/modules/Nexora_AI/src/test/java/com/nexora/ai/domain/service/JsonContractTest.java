package com.nexora.ai.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.ai.domain.model.FindingKind;
import com.nexora.core.common.exception.NexoraException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * M22 模型输出的结构化校验（{@code 09} 用例 2212）。
 *
 * <h2>⚠️ 为什么这条用例是「故意喂坏 JSON」</h2>
 * <p>如果只测「合法 JSON 能解析」，那么**删掉整个校验**也会绿。
 * 必须证明「不合规的输入会被拒」—— 否则等于相信 provider 的 {@code response_format} 承诺
 * （`08` §三 的事实：{@code json_object} 不保证字段）。
 */
@DisplayName("M22 输出校验：坏 JSON / 缺字段 / 越界枚举 一律 AI_OUTPUT_INVALID")
class JsonContractTest {

    @Test
    @DisplayName("⚠️ 2212 完全不是 JSON → AI_OUTPUT_INVALID")
    void 非JSON被拒() {
        assertThatThrownBy(() -> JsonContract.parseObject("这不是 JSON"))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(AiErrorCode.AI_OUTPUT_INVALID));
    }

    @Test
    void 空输出被拒() {
        assertThatThrownBy(() -> JsonContract.parseObject("   "))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("空内容");
    }

    @Test
    void JSON数组不是对象被拒() {
        assertThatThrownBy(() -> JsonContract.parseObject("[1,2,3]"))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("不是 JSON 对象");
    }

    @Test
    @DisplayName("⚠️ 模型爱加 ```json 围栏 —— 去掉后能解析")
    void 去掉代码围栏() {
        String fenced = """
                ```json
                {"summary":"ok"}
                ```
                """;
        assertThat(JsonContract.parseObject(fenced).path("summary").asString()).isEqualTo("ok");
    }

    @Test
    void 缺必填字段被拒() {
        var node = JsonContract.parseObject("{\"a\":1}");
        assertThatThrownBy(() -> JsonContract.requireText(node, "summary", 100))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("缺少字段 summary");
    }

    @Test
    void 空字符串字段被拒() {
        var node = JsonContract.parseObject("{\"summary\":\"   \"}");
        assertThatThrownBy(() -> JsonContract.requireText(node, "summary", 100))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("为空");
    }

    @Test
    void 超长字段被拒() {
        var node = JsonContract.parseObject("{\"summary\":\"" + "x".repeat(20) + "\"}");
        assertThatThrownBy(() -> JsonContract.requireText(node, "summary", 10))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("超过");
    }

    @Test
    @DisplayName("⚠️ 数组数量越界被拒（空数组是「模型没给出东西」，不是「零条结论」）")
    void 数组越界被拒() {
        var empty = JsonContract.parseObject("{\"findings\":[]}");
        assertThatThrownBy(() -> JsonContract.requireArray(empty, "findings", 1, 20))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("1–20");
    }

    @Test
    void 非数组被拒() {
        var object = JsonContract.parseObject("{\"findings\":{\"kind\":\"ANOMALY\"}}");
        assertThatThrownBy(() -> JsonContract.requireArray(object, "findings", 1, 20))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("必须是数组");
    }

    @Test
    @DisplayName("⚠️ 枚举越界被拒（模型会编出 KIND 之外的值）")
    void 枚举越界被拒() {
        var node = JsonContract.parseObject("{\"kind\":\"SUSPICION\"}");
        assertThatThrownBy(() -> JsonContract.requireEnum(node, "kind", FindingKind.class))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("不在允许范围内");
    }

    @Test
    void 枚举大小写不敏感() {
        var node = JsonContract.parseObject("{\"kind\":\"root_cause\"}");
        assertThat(JsonContract.requireEnum(node, "kind", FindingKind.class))
                .isEqualTo(FindingKind.ROOT_CAUSE);
    }

    @Test
    void 可选整数缺省() {
        var node = JsonContract.parseObject("{}");
        assertThat(JsonContract.optionalInt(node, "rows", 7)).isEqualTo(7);
        var withValue = JsonContract.parseObject("{\"rows\":3}");
        assertThat(JsonContract.optionalInt(withValue, "rows", 7)).isEqualTo(3);
    }

    @Test
    void 必填整数缺失被拒() {
        var node = JsonContract.parseObject("{\"rows\":\"abc\"}");
        assertThatThrownBy(() -> JsonContract.requireInt(node, "rows"))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("必须是数字");
    }

    @Test
    @DisplayName("⚠️ 异常消息只放摘要（不把整段模型输出写进日志）")
    void 异常消息不夹带全文() {
        String longText = "x".repeat(5000);
        assertThatThrownBy(() -> JsonContract.parseObject(longText))
                .hasMessageMatching("(?s).*…$")
                .hasMessageNotContaining(longText);
    }
}
