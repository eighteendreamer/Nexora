package com.nexora.core.module;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 模块启停配置。
 *
 * <p>对应实施文档 §4.3：模块状态可配置。AGENTS.md 要求「配置项默认应设计为可运行时调整，
 * 不把可管理参数硬编码进代码」，因此这里只做默认值声明，实际值由配置中心/数据库覆盖。
 *
 * <p>示例：
 * <pre>
 * nexora:
 *   modules:
 *     tenant:
 *       enabled: true
 *       display-name: 租户
 *       order: 10
 * </pre>
 */
@ConfigurationProperties(prefix = "nexora")
public class ModuleProperties {

    /**
     * 模块短名 -&gt; 配置项，对应配置路径 {@code nexora.modules.<模块短名>}。
     *
     * <p>注意 Spring Boot 的绑定路径是「prefix + 字段名 + 键」，
     * 因此 prefix 取 {@code nexora}、字段名为 {@code modules}，
     * 才能与 {@code nexora.modules.tenant.*} 这样的 YAML 结构对应上。
     */
    private Map<String, ModuleSetting> modules = new LinkedHashMap<>();

    public Map<String, ModuleSetting> getModules() {
        return modules;
    }

    public void setModules(Map<String, ModuleSetting> modules) {
        this.modules = modules;
    }

    /** 单个模块的配置项。 */
    public static class ModuleSetting {

        /** 是否启用，默认启用。 */
        private boolean enabled = true;

        /**
         * 对外模块名，遵循 {@code Nexora_<模块名称>}（AGENTS.md 命名规则）。
         *
         * <p>缺省时由模块短名推导，但短名与对外名不一致的模块必须显式声明，
         * 例如 {@code plugin -> Nexora_Plugin_API}。
         */
        private String artifact;

        /** 中文显示名。 */
        private String displayName;

        /** 展示顺序。 */
        private int order = Integer.MAX_VALUE;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getArtifact() {
            return artifact;
        }

        public void setArtifact(String artifact) {
            this.artifact = artifact;
        }

        public String getDisplayName() {
            return displayName;
        }

        public void setDisplayName(String displayName) {
            this.displayName = displayName;
        }

        public int getOrder() {
            return order;
        }

        public void setOrder(int order) {
            this.order = order;
        }
    }
}
