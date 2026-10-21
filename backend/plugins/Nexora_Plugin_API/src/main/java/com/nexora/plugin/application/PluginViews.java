package com.nexora.plugin.application;

import com.nexora.plugin.domain.model.PluginExtensionPoint;
import com.nexora.plugin.domain.model.PluginPermission;
import com.nexora.plugin.domain.model.PluginRegistration;
import java.time.Instant;
import java.util.List;

/**
 * 本模块的对外视图（{@code 04} 的响应形状）。
 *
 * <h2>⚠️⚠️ 每个带 {@code permissions} 的视图都必须能让人看到「声明式」这个限定</h2>
 * <p>字段名就叫 {@code declaredPermissions}（不是 {@code permissions}）——
 * 名字里带 {@code declared} 是为了让读代码的人**不必先读文档**就知道它不强制
 * （{@code 01} D2304）。
 */
public final class PluginViews {

    private PluginViews() {
    }

    /**
     * 扩展点视图（含统计）。
     *
     * @param code          编码
     * @param name          名称
     * @param description   说明
     * @param builtin       是否内置
     * @param pluginCount   已登记数
     * @param enabledCount  其中可用数
     */
    public record ExtensionPointView(
            String code,
            String name,
            String description,
            boolean builtin,
            long pluginCount,
            long enabledCount) {

        /**
         * 装配。
         *
         * @param point        扩展点
         * @param pluginCount  已登记数
         * @param enabledCount 其中可用数
         * @return 视图
         */
        public static ExtensionPointView of(
                PluginExtensionPoint point, long pluginCount, long enabledCount) {
            return new ExtensionPointView(
                    point.code().value(), point.name(), point.description(), point.builtin(),
                    pluginCount, enabledCount);
        }
    }

    /**
     * 登记视图。
     *
     * @param id                  标识
     * @param pluginId            插件标识
     * @param name                名称
     * @param version             版本
     * @param author              作者
     * @param apiVersion          契约版本
     * @param extensionPoint      扩展点
     * @param implementationClass 实现类
     * @param dependencies        依赖
     * @param declaredPermissions ⚠️ **声明**的权限（不强制）
     * @param enabled             是否登记为可用
     * @param validatedAt         校验通过时间
     * @param validationMessage   校验失败原因
     * @param lockVersion         乐观锁版本
     * @param createdAt           创建时间
     */
    @SuppressWarnings("ParameterNumber")
    public record RegistrationView(
            long id,
            String pluginId,
            String name,
            String version,
            String author,
            String apiVersion,
            String extensionPoint,
            String implementationClass,
            List<String> dependencies,
            List<String> declaredPermissions,
            boolean enabled,
            Instant validatedAt,
            String validationMessage,
            long lockVersion,
            Instant createdAt) {

        /**
         * 装配。
         *
         * @param registration 聚合
         * @return 视图
         */
        public static RegistrationView of(PluginRegistration registration) {
            return new RegistrationView(
                    registration.id(), registration.pluginId().value(),
                    registration.name().value(), registration.version().value(),
                    registration.author().value(), registration.apiVersion().wireValue(),
                    registration.extensionPointCode().value(),
                    registration.implementationClass().value(),
                    registration.dependencies(),
                    registration.permissions().stream().map(PluginPermission::value).toList(),
                    registration.enabled(), registration.validatedAt(),
                    registration.validationMessage(), registration.lockVersion(),
                    registration.createdAt());
        }
    }

    /**
     * 校验结果（⚠️ 校验不通过也是 <b>200</b> —— 它是一个动作，不是错误）。
     *
     * @param passed   是否通过
     * @param message  原因（通过时 null）
     * @param checkedAt 本次校验时间
     */
    public record ValidationView(boolean passed, String message, Instant checkedAt) {
    }
}
