package com.nexora.system.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.system.domain.model.ConfigKey;
import com.nexora.system.domain.model.ConfigOrigin;
import com.nexora.system.domain.model.ConfigValueType;
import com.nexora.system.domain.model.FeatureFlag;
import com.nexora.system.domain.model.FlagCode;
import com.nexora.system.domain.model.FlagResolution;
import com.nexora.system.domain.model.SystemConfig;
import com.nexora.system.domain.repository.FeatureFlagRepository;
import com.nexora.system.domain.repository.SystemConfigRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 两级配置回落解析测试。
 *
 * <p>对应 {@code 09-test-plan.md} §2.1、§2.2。这是本模块最核心的逻辑：
 * 出错时表现为「配置不生效」——**不报错**，只是管理员改完没反应。
 */
class ConfigResolverTest {

    private static final long TENANT = 7L;
    private static final long PLATFORM = 0L;
    private static final ConfigKey KEY = ConfigKey.of("storage.upload.max-size");
    private static final FlagCode FLAG = FlagCode.of("ai.assistant");

    private InMemoryConfigRepository configRepository;
    private InMemoryFlagRepository flagRepository;
    private ConfigResolver resolver;

    @BeforeEach
    void setUp() {
        configRepository = new InMemoryConfigRepository();
        flagRepository = new InMemoryFlagRepository();
        resolver = new ConfigResolver(configRepository, flagRepository);
    }

    private void givenConfig(long tenantId, String value) {
        configRepository.stored.put(
                tenantId + "|" + KEY.value(),
                SystemConfig.of(
                        tenantId, KEY, value, ConfigValueType.NUMBER, "上限", false, true));
    }

    private void givenFlag(long tenantId, boolean enabled) {
        flagRepository.stored.put(tenantId + "|" + FLAG.value(), FeatureFlag.of(tenantId, FLAG, enabled, "开关"));
    }

    @Test
    @DisplayName("租户命中时返回 TENANT 来源")
    void 租户命中返回租户来源() {
        givenConfig(PLATFORM, "5242880");
        givenConfig(TENANT, "10485760");

        var resolved = resolver.resolveConfig(TENANT, KEY).orElseThrow();

        assertThat(resolved.value().value()).isEqualTo("10485760");
        assertThat(resolved.origin()).isEqualTo(ConfigOrigin.TENANT);
        assertThat(resolved.sourceTenantId()).isEqualTo(TENANT);
        assertThat(resolved.isTenantOverride()).isTrue();
    }

    @Test
    @DisplayName("租户未配置时回落到平台默认")
    void 租户未配置回落平台默认() {
        givenConfig(PLATFORM, "5242880");

        var resolved = resolver.resolveConfig(TENANT, KEY).orElseThrow();

        assertThat(resolved.value().value()).isEqualTo("5242880");
        assertThat(resolved.origin()).isEqualTo(ConfigOrigin.PLATFORM_DEFAULT);
        assertThat(resolved.sourceTenantId()).isEqualTo(PLATFORM);
    }

    @Test
    @DisplayName("两者都不存在时返回空（最常见的场景：新装的系统大多没设）")
    void 都不存在返回空() {
        assertThat(resolver.resolveConfig(TENANT, KEY)).isEmpty();
    }

    @Test
    @DisplayName("平台自身读取直接取平台默认，不递归回落")
    void 平台自身读取不递归() {
        givenConfig(PLATFORM, "5242880");
        givenConfig(TENANT, "10485760");

        var resolved = resolver.resolveConfig(PLATFORM, KEY).orElseThrow();

        assertThat(resolved.value().value()).isEqualTo("5242880");
        assertThat(resolved.origin()).isEqualTo(ConfigOrigin.PLATFORM_DEFAULT);
    }

    @Test
    @DisplayName("平台关闭的开关是硬关：租户开了也不生效")
    void 平台硬关() {
        givenFlag(PLATFORM, false);
        givenFlag(TENANT, true);

        FlagResolution resolution = resolver.resolveFlag(TENANT, FLAG);

        assertThat(resolution.tenantEnabled()).isTrue();
        assertThat(resolution.platformEnabled()).isFalse();
        assertThat(resolution.effective())
                .as("平台硬关时租户配置不能覆盖，否则平台失去紧急关停能力")
                .isFalse();
        assertThat(resolver.isFlagEnabled(TENANT, FLAG)).isFalse();
    }

    @Test
    @DisplayName("平台开启、租户开启时生效")
    void 平台开租户开生效() {
        givenFlag(PLATFORM, true);
        givenFlag(TENANT, true);

        assertThat(resolver.isFlagEnabled(TENANT, FLAG)).isTrue();
    }

    @Test
    @DisplayName("平台开启、租户关闭时不生效（租户可以自行关）")
    void 平台开租户关不生效() {
        givenFlag(PLATFORM, true);
        givenFlag(TENANT, false);

        FlagResolution resolution = resolver.resolveFlag(TENANT, FLAG);

        assertThat(resolution.effective()).isFalse();
        assertThat(resolution.origin()).isEqualTo(ConfigOrigin.TENANT);
    }

    @Test
    @DisplayName("平台开启、租户未配置时回落平台默认并生效")
    void 平台开租户未配置生效() {
        givenFlag(PLATFORM, true);

        FlagResolution resolution = resolver.resolveFlag(TENANT, FLAG);

        assertThat(resolution.effective()).isTrue();
        assertThat(resolution.tenantEnabled()).isNull();
        assertThat(resolution.origin()).isEqualTo(ConfigOrigin.PLATFORM_DEFAULT);
    }

    @Test
    @DisplayName("两处都没配的开关默认关闭")
    void 未配置的开关默认关闭() {
        assertThat(resolver.isFlagEnabled(TENANT, FLAG)).isFalse();
    }

    @Test
    @DisplayName("整数配置能解析，无法解析时用默认值")
    void 整数配置解析() {
        givenConfig(PLATFORM, "5242880");

        assertThat(resolver.resolveInt(TENANT, KEY, 1)).isEqualTo(5242880);
        assertThat(resolver.resolveInt(TENANT, ConfigKey.of("storage.upload.none"), 99))
                .isEqualTo(99);
    }

    // ------------------------------------------------------------ 桩

    private static final class InMemoryConfigRepository implements SystemConfigRepository {

        private final Map<String, SystemConfig> stored = new HashMap<>();

        @Override
        public Optional<SystemConfig> find(long tenantId, ConfigKey key) {
            return Optional.ofNullable(stored.get(tenantId + "|" + key.value()));
        }

        @Override
        public SystemConfig save(SystemConfig config) {
            stored.put(config.tenantId() + "|" + config.key().value(), config);
            return config;
        }

        @Override
        public List<SystemConfig> findAll(long tenantId) {
            return new ArrayList<>(stored.values());
        }

        @Override
        public boolean delete(long tenantId, ConfigKey key) {
            return stored.remove(tenantId + "|" + key.value()) != null;
        }
    }

    private static final class InMemoryFlagRepository implements FeatureFlagRepository {

        private final Map<String, FeatureFlag> stored = new HashMap<>();

        @Override
        public Optional<FeatureFlag> find(long tenantId, FlagCode code) {
            return Optional.ofNullable(stored.get(tenantId + "|" + code.value()));
        }

        @Override
        public FeatureFlag save(FeatureFlag flag) {
            stored.put(flag.tenantId() + "|" + flag.code().value(), flag);
            return flag;
        }

        @Override
        public List<FeatureFlag> findAll(long tenantId) {
            return new ArrayList<>(stored.values());
        }
    }
}
