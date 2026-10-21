package com.nexora.ai.application;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.ai.domain.model.AiProvider;
import com.nexora.ai.domain.model.BaseUrl;
import com.nexora.ai.domain.model.ModelName;
import com.nexora.ai.domain.model.ProviderCode;
import com.nexora.ai.domain.repository.AiProviderStore;
import com.nexora.ai.domain.repository.AiSecretPort;
import com.nexora.ai.infrastructure.AiConfigKeys;
import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Provider 写操作（{@code 04} §2.1 的端点 2 / 3）。
 *
 * <h2>⚠️ 密钥<b>只在此处</b>接触明文</h2>
 * <p>请求里的明文立刻交给 {@link AiSecretPort} 加密，之后全程只有密文。
 * 明细里只写 {@code keyRotated=true/false}（`06` §3.2）。
 */
@Component("aiProviderCommandService")
public class ProviderCommandService {

    private final AiProviderStore providerStore;

    private final AiSecretPort secretPort;

    private final AiWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param providerStore provider 仓储
     * @param secretPort    密钥端口
     * @param writeSupport  审计载体
     */
    public ProviderCommandService(
            AiProviderStore providerStore, AiSecretPort secretPort, AiWriteSupport writeSupport) {
        this.providerStore = providerStore;
        this.secretPort = secretPort;
        this.writeSupport = writeSupport;
    }

    /**
     * 建 provider。
     *
     * @param request 请求
     * @param now     时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ code 重复（409）/ 形状非法（400/404 语义见 02 §五）
     */
    @Transactional
    public AiViews.ProviderView create(AiRequests.SaveProvider request, Instant now) {
        CommandSupport.requireConfirmed(request.confirmed(), "新建模型配置");
        if (request.code() == null || request.baseUrl() == null || request.model() == null) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "必须指定 code / baseUrl / model");
        }
        String encryptedKey = request.apiKey() == null || request.apiKey().isBlank()
                ? null
                : secretPort.encrypt(request.apiKey());
        AiProvider created = providerStore.insert(AiProvider.create(
                ProviderCode.of(request.code()),
                BaseUrl.of(request.baseUrl()),
                ModelName.of(request.model()),
                encryptedKey,
                request.timeoutSeconds() == null
                        ? AiConfigKeys.DEFAULT_TIMEOUT_SECONDS
                        : request.timeoutSeconds(),
                request.maxOutputTokens() == null
                        ? AiConfigKeys.DEFAULT_MAX_OUTPUT_TOKENS
                        : request.maxOutputTokens(),
                Boolean.TRUE.equals(request.supportsJsonSchema()),
                now));
        writeSupport.audit(
                created.id(),
                AiWriteSupport.ACTION_PROVIDER_SAVE,
                true,
                "新建模型配置「" + created.code().value() + "」→ " + created.baseUrl().value()
                        + "（模型 " + created.model().value() + "，keyRotated="
                        + created.hasApiKey() + "）");
        return AiViews.ProviderView.of(created);
    }

    /**
     * 改 provider。
     *
     * @param id      标识
     * @param request 请求
     * @param now     时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 缺 version（400）/ 不存在（404）/ 版本冲突（409）
     */
    @Transactional
    public AiViews.ProviderView update(
            long id, AiRequests.UpdateProvider request, Instant now) {
        CommandSupport.requireConfirmed(request.confirmed(), "修改模型配置");
        if (request.version() == null) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "修改模型配置必须携带 version（乐观锁）");
        }
        AiProvider current = providerStore.findById(id).orElseThrow(
                () -> new NexoraException(AiErrorCode.AI_PROVIDER_NOT_FOUND, "模型配置不存在"));
        AiWriteSupport.requireVersionMatches(request.version(), current.version());

        AiProvider updated = current.changeSettings(
                request.baseUrl() == null ? current.baseUrl() : BaseUrl.of(request.baseUrl()),
                request.model() == null ? current.model() : ModelName.of(request.model()),
                request.timeoutSeconds() == null
                        ? current.timeoutSeconds() : request.timeoutSeconds(),
                request.maxOutputTokens() == null
                        ? current.maxOutputTokens() : request.maxOutputTokens(),
                request.supportsJsonSchema() == null
                        ? current.supportsJsonSchema() : request.supportsJsonSchema(),
                now);
        if (request.enabled() != null) {
            updated = updated.changeEnabled(request.enabled(), now);
        }
        boolean keyRotated = false;
        if (request.apiKey() != null) {
            updated = request.apiKey().isBlank()
                    ? updated.clearApiKey(now)
                    : updated.changeApiKey(secretPort.encrypt(request.apiKey()), now);
            keyRotated = true;
        }
        AiProvider persisted = providerStore.updateWithVersion(updated)
                .orElseThrow(AiWriteSupport::concurrent);
        writeSupport.audit(
                persisted.id(),
                AiWriteSupport.ACTION_PROVIDER_SAVE,
                true,
                "修改模型配置「" + persisted.code().value() + "」→ " + persisted.baseUrl().value()
                        + "（模型 " + persisted.model().value() + "，enabled="
                        + persisted.enabled() + "，keyRotated=" + keyRotated + "）");
        return AiViews.ProviderView.of(persisted);
    }

}
