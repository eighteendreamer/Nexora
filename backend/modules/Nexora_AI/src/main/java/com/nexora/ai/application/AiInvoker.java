package com.nexora.ai.application;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.ai.domain.model.AiInvocation;
import com.nexora.ai.domain.model.AiProvider;
import com.nexora.ai.domain.model.ApiKey;
import com.nexora.ai.domain.model.InvocationPurpose;
import com.nexora.ai.domain.model.PromptDigest;
import com.nexora.ai.domain.model.TokenUsage;
import com.nexora.ai.domain.port.ChatCompletionPort;
import com.nexora.ai.domain.port.ChatRequest;
import com.nexora.ai.domain.port.ChatResponse;
import com.nexora.ai.domain.repository.AiInvocationStore;
import com.nexora.ai.domain.repository.AiProviderStore;
import com.nexora.ai.domain.repository.AiSecretPort;
import com.nexora.ai.infrastructure.AiSettings;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 调用编排（<b>唯一</b>发起模型调用的地方）。
 *
 * <h2>⚠️ 为什么所有调用都走这里</h2>
 * <p>日上限、密钥解密、延迟测量、调用记录、错误码翻译 —— 这五件事**每一条**都必须对
 * 每一次调用生效。散在三个服务里实现 = 迟早有一处漏（`MEMORY.md` 1.8①）。
 *
 * <h2>⚠️⚠️ 失败记录必须<b>脱离</b>调用方事务（{@code REQUIRES_NEW}）</h2>
 * <p>调用失败时上层会抛异常 → 调用方事务回滚 → 如果失败记录写在同一事务里，它**也回滚了**：
 * <ul>
 *   <li>日上限会**少算**（失败也花钱，D2207）→ 预算失控；</li>
 *   <li>「谁在什么时候把数据发出去过」的痕迹消失 → 合规缺口。</li>
 * </ul>
 * 所以失败记录用 {@code REQUIRES_NEW} 单独提交。
 * ⚠️ 代价：集成测试里它会**真的提交**（测试事务回滚不掉）→
 * 断言必须用「相对增量」而不是「绝对条数」（`09` §三 已按此写）。
 *
 * <h2>⚠️ 成功记录留在调用方事务里</h2>
 * <p>成功记录与「分析结论 / 提案」应当同生共死：结论没写进去，就不该有一条「成功」的调用记录。
 */
@Component("aiInvoker")
public class AiInvoker {

    private static final Logger log = LoggerFactory.getLogger(AiInvoker.class);

    private final AiProviderStore providerStore;

    private final AiInvocationStore invocationStore;

    private final ChatCompletionPort chatPort;

    private final AiSecretPort secretPort;

    private final AiSettings settings;

    private final TransactionTemplate requiresNew;

    /**
     * 构造。
     *
     * @param providerStore   provider 仓储
     * @param invocationStore 调用记录仓储
     * @param chatPort        模型端口
     * @param secretPort      密钥端口
     * @param settings        配置
     * @param transactionManager 事务管理器（失败记录用 REQUIRES_NEW）
     */
    @SuppressWarnings("ParameterNumber")
    public AiInvoker(
            AiProviderStore providerStore,
            AiInvocationStore invocationStore,
            ChatCompletionPort chatPort,
            AiSecretPort secretPort,
            AiSettings settings,
            PlatformTransactionManager transactionManager) {
        this.providerStore = providerStore;
        this.invocationStore = invocationStore;
        this.chatPort = chatPort;
        this.secretPort = secretPort;
        this.settings = settings;
        this.requiresNew = new TransactionTemplate(transactionManager);
        this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * 执行一次调用并记录。
     *
     * @param tenantId  租户
     * @param provider  已解析的 provider（⚠️ 由调用方先取，因为请求体要不要带 json_schema 取决于它）
     * @param purpose   用途
     * @param digest    请求摘要（⚠️ 摘要，不是原文）
     * @param request   请求
     * @param parser    输出解析（不合契约时抛 {@code AI_OUTPUT_INVALID}）
     * @param now       时间
     * @param <T>       解析结果类型
     * @return 结果 + 调用记录
     * @throws NexoraException 无可用 provider（502）/ 超限（429）/ 超时（504）/ 上游（502）/ 输出不合契约（502）
     */
    public <T> Outcome<T> invoke(
            long tenantId,
            AiProvider provider,
            InvocationPurpose purpose,
            PromptDigest digest,
            ChatRequest request,
            Function<String, T> parser,
            Instant now) {
        requireWithinDailyLimit(tenantId, now);

        ApiKey apiKey = provider.hasApiKey()
                ? ApiKey.of(secretPort.decrypt(provider.encryptedApiKey()))
                : null;

        long startedAt = System.nanoTime();
        ChatResponse response;
        try {
            response = chatPort.complete(provider, apiKey, request);
        } catch (NexoraException failure) {
            int elapsed = elapsedMs(startedAt);
            recordFailure(tenantId, provider, purpose, digest, elapsed, failure, now);
            throw failure;
        }
        int elapsed = elapsedMs(startedAt);

        T parsed;
        try {
            parsed = parser.apply(response.content());
        } catch (NexoraException invalid) {
            // ⚠️ 拿到响应但解析失败 —— 也花了钱，必须记一条失败
            recordFailure(tenantId, provider, purpose, digest, elapsed, invalid, now);
            throw invalid;
        }

        AiInvocation invocation = invocationStore.insert(AiInvocation.succeeded(
                tenantId, provider, purpose, response.usage(), elapsed, digest, now));
        log.info("AI 调用成功 tenant={} purpose={} provider={} tokens={} latencyMs={}",
                tenantId, purpose, provider.code().value(),
                response.usage().total(), elapsed);
        return new Outcome<>(parsed, invocation, provider);
    }

    /**
     * 取一个可用 provider。
     *
     * @return provider
     * @throws NexoraException 平台一个都没配 / 全停用（502）
     */
    public AiProvider resolveProvider() {
        AiProvider provider = providerStore.findFirstEnabled().orElseThrow(
                () -> new NexoraException(
                        AiErrorCode.AI_PROVIDER_UNAVAILABLE,
                        "平台尚未配置可用的模型（请联系平台管理员）"));
        provider.requireUsable();
        return provider;
    }

    /**
     * 日上限检查（⚠️ 有意的竞态：计数与写入之间不加锁，见 D2207）。
     *
     * @param tenantId 租户
     * @param now      时间
     * @throws NexoraException 超限（429）
     */
    public void requireWithinDailyLimit(long tenantId, Instant now) {
        int limit = settings.dailyCallLimit(tenantId);
        long used = invocationStore.countSince(tenantId, utcDayStart(now), null);
        if (used >= limit) {
            throw new NexoraException(
                    AiErrorCode.AI_CALL_LIMIT_EXCEEDED,
                    "今日已调用 " + used + " 次（上限 " + limit + "）");
        }
    }

    /**
     * UTC 当日 0 点。
     *
     * <p>⚠️ 用 UTC 而不是服务器本地时区：否则同一租户在不同部署环境里
     * 「今天」的起点不同，日上限会随环境漂移（`MEMORY.md` 3.1⑧ 同族）。
     *
     * @param now 时间
     * @return 起点
     */
    public static Instant utcDayStart(Instant now) {
        return now.atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    private void recordFailure(
            long tenantId,
            AiProvider provider,
            InvocationPurpose purpose,
            PromptDigest digest,
            int elapsedMs,
            NexoraException failure,
            Instant now) {
        String code = failure.getErrorCode() == null
                ? AiErrorCode.AI_UPSTREAM_ERROR.code()
                : failure.getErrorCode().code();
        TokenUsage usage = TokenUsage.estimated(0, 0);
        try {
            requiresNew.executeWithoutResult(status -> invocationStore.insert(
                    AiInvocation.failed(tenantId, provider, purpose, usage, elapsedMs, code,
                            digest, now)));
        } catch (org.springframework.dao.DataAccessException cannotRecord) {
            // ⚠️ 记录失败不能盖住原始错误（否则用户看到的是「记录失败」而不是「模型超时」）。
            // ⚠️ 只捕 DataAccessException（库写入失败这一类）；编程错误照常抛出 ——
            //    项目禁 catch RuntimeException/Exception（checkstyle IllegalCatch）。
            log.warn("写入失败调用记录时出错（原始错误 {}）：{}", code, cannotRecord.toString());
        }
        log.warn("AI 调用失败 tenant={} purpose={} provider={} code={} latencyMs={}",
                tenantId, purpose, provider.code().value(), code, elapsedMs);
    }

    private static int elapsedMs(long startedAt) {
        return (int) Math.max(0, (System.nanoTime() - startedAt) / 1_000_000);
    }

    /**
     * 调用结果（解析值 + 调用记录 + 实际用的 provider）。
     *
     * @param value    解析后的领域对象
     * @param invocation 调用记录
     * @param provider  实际使用的 provider
     * @param <T>       类型
     */
    public record Outcome<T>(T value, AiInvocation invocation, AiProvider provider) {
    }
}
