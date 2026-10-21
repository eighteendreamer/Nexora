package com.nexora.ai.domain.port;

import com.nexora.ai.domain.model.AiProvider;
import com.nexora.ai.domain.model.ApiKey;

/**
 * 模型调用端口（`01` D2201 —— v1 <b>唯一实现</b>是 {@code OpenAiCompatibleClient}）。
 *
 * <h2>⚠️ 端口签名里为什么带 {@link AiProvider} 而不只是 URL</h2>
 * <p>适配器需要 {@code baseUrl} / {@code timeoutSeconds} / {@code model} 三样，
 * 它们都属于 provider 配置。把它们拆成三个参数会让「调用点」与「配置形状」耦合；
 * 传聚合则「provider 加一个字段（如 temperature）时端口签名不变」。
 *
 * <h2>⚠️ 端口<b>不</b>负责解密密钥</h2>
 * <p>明文 {@link ApiKey} 由应用层从密文解出来再传进来 —— 这样适配器完全不认识
 * {@code SecretCipher}，也就不会有人「顺手」在里面缓存明文。
 *
 * <h2>⚠️ 端口不做重试、不做降级、不做缓存</h2>
 * <p>`01` D2214：每次尝试都要是一条独立的调用记录（计费与合规都依赖真实次数）。
 * → 失败直接抛异常，由应用层翻译成错误码。
 */
public interface ChatCompletionPort {

    /**
     * 执行一次调用（阻塞，直到返回或超时）。
     *
     * @param provider provider 配置
     * @param apiKey   明文密钥（可空 —— 本地模型不需要）
     * @param request  请求
     * @return 响应
     * @throws com.nexora.core.common.exception.NexoraException 超时（504）/ 上游错误（502）
     */
    ChatResponse complete(AiProvider provider, ApiKey apiKey, ChatRequest request);
}
