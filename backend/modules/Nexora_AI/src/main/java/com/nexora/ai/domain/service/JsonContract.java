package com.nexora.ai.domain.service;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.Locale;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 模型输出的结构化校验（`01` D2204 —— <b>最后一道门</b>）。
 *
 * <h2>⚠️⚠️ 为什么「已经用了 {@code response_format}」还要校验</h2>
 * <p>实测事实（见 {@code 08} §三）：
 * <ul>
 *   <li>{@code json_object} 只保证「是合法 JSON」，**不保证字段**；</li>
 *   <li>{@code json_schema + strict} 的支持度**因模型/版本而异**；</li>
 *   <li>有的网关会「帮你补一层包装」（把结果放进 {@code {"result": ...}}）。</li>
 * </ul>
 * → 把 provider 的承诺当保证，等于**相信一个我们无法验证的东西**。
 * 本类只做一件事：**按我们自己的期望形状判**，不合格就 {@code AI_OUTPUT_INVALID}（502，可重试）。
 *
 * <h2>⚠️ 为什么领域层可以用 Jackson</h2>
 * <p>架构守卫禁的是「领域层依赖 Spring 容器」与「依赖 adapter/application」。
 * Jackson 是**数据形状库**，不是容器也不是基础设施；不用它就得手写 JSON 解析器 ——
 * 那才是真正的风险。⚠️ 但本类**不**依赖 {@code ObjectMapper} 的 Spring Bean：
 * 自己持有一个静态 {@code JsonMapper}（无配置依赖，行为确定）。
 */
public final class JsonContract {

    /** 独立的 mapper（不依赖 Spring 容器的那个实例）。 */
    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private JsonContract() {
    }

    /**
     * 解析成 JSON 对象。
     *
     * @param content 模型输出
     * @return 对象节点
     * @throws NexoraException 不是合法 JSON / 不是对象（502）
     */
    public static JsonNode parseObject(String content) {
        if (content == null || content.isBlank()) {
            throw invalid("模型返回了空内容");
        }
        JsonNode node;
        try {
            node = MAPPER.readTree(stripCodeFence(content));
        } catch (JacksonException malformed) {
            // ⚠️ 明细里只放**摘要**（前 200 字符），不把整段输出写进异常消息
            throw invalid("模型输出不是合法 JSON：" + abbreviate(content));
        }
        if (node == null || !node.isObject()) {
            throw invalid("模型输出不是 JSON 对象：" + abbreviate(content));
        }
        return node;
    }

    /**
     * 取必填文本字段。
     *
     * @param node   对象
     * @param field  字段名
     * @param maxLen 长度上限
     * @return 文本（已 trim）
     * @throws NexoraException 缺失 / 非字符串 / 空 / 超长
     */
    public static String requireText(JsonNode node, String field, int maxLen) {
        JsonNode value = node.path(field);
        if (value.isMissingNode() || value.isNull()) {
            throw invalid("缺少字段 " + field);
        }
        String text = value.asString().trim();
        if (text.isEmpty()) {
            throw invalid("字段 " + field + " 为空");
        }
        if (text.length() > maxLen) {
            throw invalid("字段 " + field + " 超过 " + maxLen + " 字符");
        }
        return text;
    }

    /**
     * 取必填数组字段（带数量上下界）。
     *
     * @param node   对象
     * @param field  字段名
     * @param min    最少元素
     * @param max    最多元素
     * @return 数组节点
     * @throws NexoraException 缺失 / 不是数组 / 数量越界
     */
    public static JsonNode requireArray(JsonNode node, String field, int min, int max) {
        JsonNode value = node.path(field);
        if (value.isMissingNode() || value.isNull()) {
            throw invalid("缺少字段 " + field);
        }
        if (!value.isArray()) {
            throw invalid("字段 " + field + " 必须是数组");
        }
        int size = value.size();
        if (size < min || size > max) {
            throw invalid("字段 " + field + " 必须是 " + min + "–" + max + " 个，实际 " + size);
        }
        return value;
    }

    /**
     * 取必填枚举字段（大小写不敏感）。
     *
     * @param node  对象
     * @param field 字段名
     * @param type  枚举类型
     * @param <E>   枚举
     * @return 枚举值
     * @throws NexoraException 缺失 / 不在枚举里
     */
    public static <E extends Enum<E>> E requireEnum(
            JsonNode node, String field, Class<E> type) {
        String raw = requireText(node, field, 64);
        try {
            return Enum.valueOf(type, raw.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            throw invalid("字段 " + field + " 的取值 " + raw + " 不在允许范围内");
        }
    }

    /**
     * 取可选整数字段。
     *
     * @param node     对象
     * @param field    字段名
     * @param fallback 缺省值
     * @return 值
     */
    public static int optionalInt(JsonNode node, String field, int fallback) {
        JsonNode value = node.path(field);
        return value.isNumber() ? value.asInt() : fallback;
    }

    /**
     * 取必填整数字段。
     *
     * @param node  对象
     * @param field 字段名
     * @return 值
     * @throws NexoraException 缺失 / 不是数字
     */
    public static int requireInt(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (!value.isNumber()) {
            throw invalid("字段 " + field + " 必须是数字");
        }
        return value.asInt();
    }

    /**
     * 去掉 ```json 围栏（⚠️ 模型很爱加，加了就不是合法 JSON）。
     *
     * @param content 原始输出
     * @return 去掉围栏后的文本
     */
    static String stripCodeFence(String content) {
        String text = content.trim();
        if (!text.startsWith("```")) {
            return text;
        }
        int firstNewline = text.indexOf('\n');
        if (firstNewline < 0) {
            return text;
        }
        String body = text.substring(firstNewline + 1);
        int closing = body.lastIndexOf("```");
        return (closing >= 0 ? body.substring(0, closing) : body).trim();
    }

    /**
     * 构造错误（统一出口，便于统计）。
     *
     * @param detail 明细（⚠️ 只放摘要，不放整段输出）
     * @return 异常
     */
    private static NexoraException invalid(String detail) {
        return new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, detail);
    }

    /**
     * 截断到 200 字符（异常消息里用）。
     *
     * @param text 文本
     * @return 摘要
     */
    private static String abbreviate(String text) {
        String single = text.replace('\n', ' ').trim();
        return single.length() <= 200 ? single : single.substring(0, 200) + "…";
    }
}
