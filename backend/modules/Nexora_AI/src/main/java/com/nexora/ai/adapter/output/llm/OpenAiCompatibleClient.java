package com.nexora.ai.adapter.output.llm;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.ai.domain.model.AiProvider;
import com.nexora.ai.domain.model.ApiKey;
import com.nexora.ai.domain.model.TokenUsage;
import com.nexora.ai.domain.port.ChatCompletionPort;
import com.nexora.ai.domain.port.ChatMessage;
import com.nexora.ai.domain.port.ChatRequest;
import com.nexora.ai.domain.port.ChatResponse;
import com.nexora.ai.domain.port.ResponseFormat;
import com.nexora.ai.domain.service.PromptBudget;
import com.nexora.core.common.exception.NexoraException;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * OpenAI 兼容协议的模型客户端（`01` D2201 —— <b>v1 唯一实现</b>）。
 *
 * <h2>⚠️ 为什么用 JDK 的 {@link HttpClient} 而不是某个 SDK</h2>
 * <p>{@code 08} §四：只为一种协议引入一整套框架（advisor / memory / vectorstore）
 * 是用不到的复杂度，而且框架的重试会**改变调用次数**，而计费与日上限都依赖真实次数（D2214）。
 *
 * <h2>⚠️⚠️ 错误必须分成三类，不能都叫「502」</h2>
 * <ul>
 *   <li><b>超时</b> → {@code AI_TIMEOUT}（504）：用户该「减上下文 / 换更快的模型」；</li>
 *   <li><b>上游 4xx/5xx / 连接失败</b> → {@code AI_UPSTREAM_ERROR}（502）：稍后重试可能好；</li>
 *   <li><b>响应能拿到但形状不认识</b> → {@code AI_OUTPUT_INVALID}（502）：模型/网关换了形状。</li>
 * </ul>
 * ⚠️ 三类混成一个码，排查方向就会错（`02` §五）。
 *
 * <h2>⚠️ 字段名用 {@code max_tokens} 而不是 {@code max_completion_tokens}</h2>
 * <p>后者是 OpenAI 新模型的写法，但**兼容网关大多只认前者**。
 * → 取覆盖面最广的那个；要支持新写法时**按 provider 加一个开关**，而不是全局替换。
 */
@Component("openAiCompatibleClient")
public class OpenAiCompatibleClient implements ChatCompletionPort {

    /** 响应体在异常消息里的摘要长度（防止把整段上游响应写进日志）。 */
    private static final int ERROR_BODY_ABBREVIATE = 300;

    private final JsonMapper jsonMapper;

    /**
     * 构造。
     *
     * @param jsonMapper Jackson 映射器
     */
    public OpenAiCompatibleClient(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    @Override
    public ChatResponse complete(AiProvider provider, ApiKey apiKey, ChatRequest request) {
        String body = buildBody(provider, request);
        HttpRequest httpRequest = buildHttpRequest(provider, apiKey, body);
        HttpResponse<String> response;
        try {
            // ⚠️ 每次调用新建 client：provider 的超时是**每 provider 不同**的，
            //    而 HttpClient 的超时是构造期固定的。新建的开销远小于一次模型调用。
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(provider.timeoutSeconds()))
                    .build();
            response = client.send(
                    httpRequest, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (HttpTimeoutException timeout) {
            throw new NexoraException(
                    AiErrorCode.AI_TIMEOUT,
                    "模型响应超时（" + provider.timeoutSeconds() + " 秒）");
        } catch (IOException broken) {
            throw new NexoraException(
                    AiErrorCode.AI_UPSTREAM_ERROR,
                    "连接模型服务失败：" + broken.getClass().getSimpleName());
        } catch (InterruptedException interrupted) {
            // ⚠️ 恢复中断标记 —— 否则上层再也收不到「该停了」的信号
            Thread.currentThread().interrupt();
            throw new NexoraException(AiErrorCode.AI_UPSTREAM_ERROR, "调用被中断");
        }

        if (response.statusCode() >= 400) {
            throw new NexoraException(
                    AiErrorCode.AI_UPSTREAM_ERROR,
                    "模型服务返回 HTTP " + response.statusCode() + "："
                            + abbreviate(response.body()));
        }
        return parseResponse(response.body(), request);
    }

    /**
     * 构造请求体。
     *
     * @param provider provider
     * @param request  请求
     * @return JSON 文本
     */
    private String buildBody(AiProvider provider, ChatRequest request) {
        ObjectNode root = jsonMapper.createObjectNode();
        root.put("model", provider.model().value());
        root.put("max_tokens", request.maxOutputTokens());
        ArrayNode messages = root.putArray("messages");
        for (ChatMessage message : request.messages()) {
            ObjectNode node = messages.addObject();
            node.put("role", roleName(message));
            node.put("content", message.content());
        }
        if (request.responseFormat() == ResponseFormat.JSON_SCHEMA) {
            ObjectNode format = root.putObject("response_format");
            format.put("type", "json_schema");
            ObjectNode schemaWrapper = format.putObject("json_schema");
            schemaWrapper.put("name", "result");
            schemaWrapper.put("strict", true);
            // ⚠️ schema 是**字符串**（我们存的是文本），要作为 JSON 节点嵌入，不能二次转义
            schemaWrapper.set("schema", jsonMapper.readTree(request.jsonSchema()));
        } else if (request.responseFormat() == ResponseFormat.JSON_OBJECT) {
            ObjectNode format = root.putObject("response_format");
            format.put("type", "json_object");
        }
        return jsonMapper.writeValueAsString(root);
    }

    /**
     * 构造 HTTP 请求。
     *
     * @param provider provider
     * @param apiKey   密钥（可空）
     * @param body     请求体
     * @return 请求
     */
    private HttpRequest buildHttpRequest(AiProvider provider, ApiKey apiKey, String body) {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(provider.baseUrl().chatCompletionsUrl()))
                .timeout(Duration.ofSeconds(provider.timeoutSeconds()))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        if (apiKey != null) {
            builder.header("Authorization", "Bearer " + apiKey.value());
        }
        return builder.build();
    }

    /**
     * 解析响应。
     *
     * @param body    响应体
     * @param request 原请求（估算 token 时用）
     * @return 结果
     */
    private ChatResponse parseResponse(String body, ChatRequest request) {
        JsonNode root;
        try {
            root = jsonMapper.readTree(body);
        } catch (JacksonException malformed) {
            throw new NexoraException(
                    AiErrorCode.AI_OUTPUT_INVALID, "模型响应不是合法 JSON：" + abbreviate(body));
        }
        JsonNode choices = root.path("choices");
        if (!choices.isArray() || choices.isEmpty()) {
            throw new NexoraException(
                    AiErrorCode.AI_OUTPUT_INVALID, "模型响应里没有 choices：" + abbreviate(body));
        }
        String content = choices.path(0).path("message").path("content").asString();
        if (content == null || content.isBlank()) {
            // ⚠️ 空输出**不是**成功：它等于「模型没答」（常见于触发了内容策略）
            throw new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, "模型返回了空内容");
        }
        TokenUsage usage = readUsage(root.path("usage"), request, content);
        String model = root.path("model").asString();
        return new ChatResponse(content, usage, model == null || model.isBlank() ? null : model);
    }

    /**
     * 读用量：优先用上游 {@code usage}，缺失则估算（并标记）。
     *
     * @param usageNode 上游 usage 节点
     * @param request   原请求
     * @param content   输出
     * @return 用量
     */
    private TokenUsage readUsage(JsonNode usageNode, ChatRequest request, String content) {
        if (usageNode.isObject()
                && usageNode.path("prompt_tokens").isNumber()
                && usageNode.path("completion_tokens").isNumber()) {
            return TokenUsage.exact(
                    usageNode.path("prompt_tokens").asInt(),
                    usageNode.path("completion_tokens").asInt());
        }
        int promptChars = 0;
        for (ChatMessage message : request.messages()) {
            promptChars += PromptBudget.count(message.content());
        }
        return TokenUsage.approximate(promptChars, PromptBudget.count(content));
    }

    /**
     * 角色名映射（协议里是小写）。
     *
     * @param message 消息
     * @return 角色名
     */
    private String roleName(ChatMessage message) {
        return message.role().name().toLowerCase(Locale.ROOT);
    }

    /**
     * 截断响应体（异常消息用）。
     *
     * @param text 文本
     * @return 摘要
     */
    private String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        String single = text.replace('\n', ' ').trim();
        return single.length() <= ERROR_BODY_ABBREVIATE
                ? single
                : single.substring(0, ERROR_BODY_ABBREVIATE) + "…";
    }
}
