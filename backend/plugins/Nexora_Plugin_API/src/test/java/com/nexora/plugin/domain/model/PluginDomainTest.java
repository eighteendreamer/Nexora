package com.nexora.plugin.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.plugin.domain.PluginErrorCode;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * M23 领域层（{@code 09} 用例 2300–2307）。
 *
 * <p>⚠️ 这些断言是**库层 CHECK 的领域侧对应面**：两边不一致时，
 * 要么库里出现领域层认为非法的值，要么领域层放行了库会拒的值（后者表现为 500）。
 */
@DisplayName("M23 领域层：值对象 / 归一 / 默认值 / 改元数据作废校验")
class PluginDomainTest {

    private static final Instant NOW = Instant.parse("2026-10-20T07:00:00Z");

    @Nested
    @DisplayName("2300 PluginId")
    class PluginIdTest {

        @Test
        void 合法() {
            assertThat(PluginId.of("stripe-adapter").value()).isEqualTo("stripe-adapter");
            assertThat(PluginId.of("ab").value()).isEqualTo("ab");
        }

        @Test
        void 大写与单字符被拒() {
            assertThatThrownBy(() -> PluginId.of("Stripe")).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> PluginId.of("a")).isInstanceOf(NexoraException.class);
        }

        @Test
        void 下划线被拒() {
            assertThatThrownBy(() -> PluginId.of("a_b")).isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("2301 PluginVersion（只校验形状，不比较大小）")
    class PluginVersionTest {

        @Test
        void 合法形状() {
            assertThat(PluginVersion.of("1.0").value()).isEqualTo("1.0");
            assertThat(PluginVersion.of("1.2.0").value()).isEqualTo("1.2.0");
            assertThat(PluginVersion.of("2.0.0-rc.1").value()).isEqualTo("2.0.0-rc.1");
        }

        @Test
        @DisplayName("⚠️ v1.0 / latest 被拒（无法比较的写法）")
        void 非法形状被拒() {
            assertThatThrownBy(() -> PluginVersion.of("v1.0")).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> PluginVersion.of("latest")).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> PluginVersion.of("1.0.0.0.0"))
                    .isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("2302 PluginApiVersion（白名单只有 1）")
    class ApiVersionTest {

        @Test
        void 解析1() {
            assertThat(PluginApiVersion.parse("1")).isEqualTo(PluginApiVersion.V1);
            assertThat(PluginApiVersion.V1.wireValue()).isEqualTo("1");
        }

        @Test
        void 其他值被拒() {
            assertThatThrownBy(() -> PluginApiVersion.parse("2"))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                            .isEqualTo(PluginErrorCode.PLUGIN_API_VERSION_UNSUPPORTED));
            assertThatThrownBy(() -> PluginApiVersion.parse(null))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 只有 1 个值 —— 加版本要同时改库层 CHECK 与文档（D2309）")
        void 恰好一个版本() {
            assertThat(Arrays.stream(PluginApiVersion.values()).map(Enum::name).toList())
                    .containsExactly("V1");
        }
    }

    @Nested
    @DisplayName("2303 ImplementationClass")
    class ImplementationClassTest {

        @Test
        void 合法() {
            assertThat(ImplementationClass.of("com.nexora.plugin.stripe.StripeAdapter").value())
                    .isEqualTo("com.nexora.plugin.stripe.StripeAdapter");
        }

        @Test
        void 无包名被拒() {
            assertThatThrownBy(() -> ImplementationClass.of("Foo"))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        void 双点被拒() {
            assertThatThrownBy(() -> ImplementationClass.of("a..B"))
                    .isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("2304 PluginPermission（声明式，形状与平台权限点同构）")
    class PermissionTest {

        @Test
        void 合法() {
            assertThat(PluginPermission.of("billing:payment").value()).isEqualTo("billing:payment");
            assertThat(PluginPermission.of("audit:log:view").value()).isEqualTo("audit:log:view");
        }

        @Test
        void 非法被拒() {
            assertThatThrownBy(() -> PluginPermission.of("billing"))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> PluginPermission.of("Billing:Payment"))
                    .isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("2305 / 2306 聚合：归一与默认值")
    class AggregateTest {

        @Test
        @DisplayName("⚠️ dependencies / permissions 传 null → 空数组（「没填」与「没有」存成同一种形状）")
        void 空值归一成空数组() {
            PluginRegistration registration = PluginRegistration.create(
                    PluginId.of("p-1"), PluginName.of("插件"), PluginVersion.of("1.0"),
                    PluginAuthor.of("nexora"), PluginApiVersion.V1,
                    ExtensionPointCode.of("payment.provider"),
                    ImplementationClass.of("com.a.B"), null, null, NOW);
            assertThat(registration.dependencies()).isEmpty();
            assertThat(registration.permissions()).isEmpty();
        }

        @Test
        @DisplayName("⚠️ 新建时 enabled=false、validatedAt=null")
        void 新建默认不可用() {
            PluginRegistration registration = PluginRegistration.create(
                    PluginId.of("p-2"), PluginName.of("插件"), PluginVersion.of("1.0"),
                    PluginAuthor.of("nexora"), PluginApiVersion.V1,
                    ExtensionPointCode.of("payment.provider"),
                    ImplementationClass.of("com.a.B"), List.of(), List.of(), NOW);
            assertThat(registration.enabled()).isFalse();
            assertThat(registration.isValidated()).isFalse();
            assertThat(registration.lockVersion()).isZero();
        }
    }

    @Nested
    @DisplayName("2307 ⚠️ 改元数据会作废校验并自动停用")
    class ChangeMetadataTest {

        @Test
        void 改完之后必须重新校验() {
            PluginRegistration enabled = readyToUse();
            assertThat(enabled.enabled()).isTrue();
            assertThat(enabled.isValidated()).isTrue();

            PluginRegistration changed = enabled.changeMetadata(
                    enabled.name(), enabled.version(), enabled.author(), enabled.apiVersion(),
                    enabled.extensionPointCode(),
                    ImplementationClass.of("com.nexora.other.Impl"),
                    enabled.dependencies(), List.of(), NOW);

            assertThat(changed.isValidated())
                    .as("⚠️ 保留旧校验结果会得到最糟的一种：看起来验过了")
                    .isFalse();
            assertThat(changed.enabled()).as("⚠️ 同时自动停用").isFalse();
            assertThat(changed.validationMessage()).isNull();
        }

        @Test
        @DisplayName("⚠️ 未校验时 enable → 428 PLUGIN_NOT_VALIDATED")
        void 未校验不能启用() {
            PluginRegistration registration = PluginRegistration.create(
                    PluginId.of("p-3"), PluginName.of("插件"), PluginVersion.of("1.0"),
                    PluginAuthor.of("nexora"), PluginApiVersion.V1,
                    ExtensionPointCode.of("payment.provider"),
                    ImplementationClass.of("com.a.B"), List.of(), List.of(), NOW);
            assertThatThrownBy(() -> registration.enable(NOW))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                            .isEqualTo(PluginErrorCode.PLUGIN_NOT_VALIDATED));
        }

        @Test
        @DisplayName("⚠️ 校验失败同时把 enabled 置 false（不能出现「校验失败但仍可用」）")
        void 校验失败会停用() {
            PluginRegistration enabled = readyToUse();
            PluginRegistration failed = enabled.markValidationFailed("实现类不存在", NOW);
            assertThat(failed.enabled()).isFalse();
            assertThat(failed.isValidated()).isFalse();
            assertThat(failed.validationMessage()).isEqualTo("实现类不存在");
        }

        private PluginRegistration readyToUse() {
            return PluginRegistration.create(
                            PluginId.of("p-ready"), PluginName.of("插件"), PluginVersion.of("1.0"),
                            PluginAuthor.of("nexora"), PluginApiVersion.V1,
                            ExtensionPointCode.of("payment.provider"),
                            ImplementationClass.of("com.a.B"), List.of(), List.of(), NOW)
                    .markValidated(NOW)
                    .enable(NOW);
        }
    }
}
