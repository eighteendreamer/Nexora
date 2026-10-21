package com.nexora.ai.infrastructure;

import com.nexora.core.config.ResolvedConfig;
import com.nexora.system.api.SystemConfigFacade;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 本模块的配置读取（带默认值）—— 照 M12–M21 的手法。
 *
 * <p><b>M04 不可用 → 默认值 + WARN</b>；<b>不缓存</b>；非法值<b>夹回默认 + WARN</b>。
 */
@Component("aiSettings")
public class AiSettings {

    private static final Logger log = LoggerFactory.getLogger(AiSettings.class);

    private final ObjectProvider<SystemConfigFacade> configFacadeProvider;

    /**
     * 构造。
     *
     * @param configFacadeProvider M04 门面（可选依赖）
     */
    public AiSettings(ObjectProvider<SystemConfigFacade> configFacadeProvider) {
        this.configFacadeProvider = configFacadeProvider;
    }

    /**
     * 上下文最大字符数。
     *
     * @param tenantId 租户
     * @return 上限
     */
    public int maxContextChars(long tenantId) {
        return readInt(tenantId, AiConfigKeys.MAX_CONTEXT_CHARS,
                AiConfigKeys.DEFAULT_MAX_CONTEXT_CHARS, AiConfigKeys.HARD_MAX_CONTEXT_CHARS,
                "AI 上下文上限");
    }

    /**
     * 输出 token 上限。
     *
     * @param tenantId 租户
     * @return 上限
     */
    public int maxOutputTokens(long tenantId) {
        return readInt(tenantId, AiConfigKeys.MAX_OUTPUT_TOKENS,
                AiConfigKeys.DEFAULT_MAX_OUTPUT_TOKENS, AiConfigKeys.HARD_MAX_OUTPUT_TOKENS,
                "AI 输出 token 上限");
    }

    /**
     * 调用超时（秒）。
     *
     * @param tenantId 租户
     * @return 超时
     */
    public int timeoutSeconds(long tenantId) {
        return readInt(tenantId, AiConfigKeys.TIMEOUT_SECONDS,
                AiConfigKeys.DEFAULT_TIMEOUT_SECONDS, AiConfigKeys.HARD_TIMEOUT_SECONDS,
                "AI 调用超时");
    }

    /**
     * 租户每日调用上限。
     *
     * @param tenantId 租户
     * @return 上限
     */
    public int dailyCallLimit(long tenantId) {
        return readInt(tenantId, AiConfigKeys.DAILY_CALL_LIMIT,
                AiConfigKeys.DEFAULT_DAILY_CALL_LIMIT, AiConfigKeys.HARD_DAILY_CALL_LIMIT,
                "AI 日调用上限");
    }

    /**
     * 分页上限。
     *
     * @param tenantId 租户
     * @return 上限
     */
    public int pageMaxSize(long tenantId) {
        return readInt(tenantId, AiConfigKeys.PAGE_MAX_SIZE,
                AiConfigKeys.DEFAULT_PAGE_MAX_SIZE, AiConfigKeys.HARD_PAGE_MAX_SIZE,
                "AI 分页上限");
    }

    private int readInt(long tenantId, String key, int fallback, int max, String label) {
        SystemConfigFacade facade = configFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("系统配置模块不可用，{}回落默认值 {}（租户 {}）", label, fallback, tenantId);
            return fallback;
        }
        int value = facade.findInt(tenantId, key).map(ResolvedConfig::value).orElse(fallback);
        if (value < 1) {
            log.warn("{}配置非法（{}，必须 ≥1），已回落默认值 {}（租户 {}，键 {}）",
                    label, value, fallback, tenantId, key);
            return fallback;
        }
        return Math.min(value, max);
    }
}
