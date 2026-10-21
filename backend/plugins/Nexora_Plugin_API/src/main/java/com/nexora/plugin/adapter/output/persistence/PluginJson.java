package com.nexora.plugin.adapter.output.persistence;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.plugin.domain.PluginErrorCode;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;

/**
 * 两个 jsonb 数组列 ↔ {@code List<String>}（**本模块唯一**的转换实现）。
 *
 * <h2>⚠️ 为什么手写而不是 {@code writeValueAsString(list)}</h2>
 * <p>自动序列化在「元素类型从 `String` 变成值对象」时会**静默改变输出形状**
 * （变成 `{"value":"..."}`），而库里的历史数据不会跟着变 →
 * 读回来时得到一堆无法解析的元素，而错误信息只会说「类型不匹配」。
 * 手写映射让键的形状只有一处定义（`MEMORY.md` 5.6 同族）。
 */
@Component("pluginJson")
public class PluginJson {

    private final JsonMapper jsonMapper;

    /**
     * 构造。
     *
     * @param jsonMapper Jackson 映射器（Spring 提供）
     */
    public PluginJson(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    /**
     * 列表 → jsonb 文本。
     *
     * @param values 列表（可空 → 空数组）
     * @return JSON 数组文本
     */
    public String writeList(List<String> values) {
        ArrayNode array = jsonMapper.createArrayNode();
        if (values != null) {
            for (String value : values) {
                array.add(value);
            }
        }
        return jsonMapper.writeValueAsString(array);
    }

    /**
     * jsonb 文本 → 列表。
     *
     * @param text JSON 数组文本
     * @return 列表（文本为空 → 空列表）
     * @throws NexoraException 形状不认识（历史数据损坏）
     */
    public List<String> readList(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        JsonNode root;
        try {
            root = jsonMapper.readTree(text);
        } catch (JacksonException malformed) {
            throw new NexoraException(
                    PluginErrorCode.PLUGIN_INVALID_METADATA, "插件登记的 jsonb 不是合法 JSON");
        }
        if (!root.isArray()) {
            throw new NexoraException(
                    PluginErrorCode.PLUGIN_INVALID_METADATA, "插件登记的 jsonb 不是数组");
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : root) {
            values.add(item.asString());
        }
        return values;
    }
}
