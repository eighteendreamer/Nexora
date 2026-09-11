package com.nexora.core.audit;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记需要审计的方法。
 *
 * <p>对应实施文档 §15 与 §58：高危操作必须二次确认并留审计痕迹。
 * 标注 {@link #highRisk()} 为 {@code true} 的操作，需配合二次确认流程。
 *
 * <p>示例：
 * <pre>
 * &#64;Auditable(action = "server.restart", resourceType = "server", highRisk = true)
 * public void restart(String serverId) { ... }
 * </pre>
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Auditable {

    /**
     * 操作标识，建议使用 {@code 资源.动作} 形式，如 {@code server.restart}。
     *
     * @return 操作标识
     */
    String action();

    /**
     * 资源类型，如 {@code server}、{@code deployment}。
     *
     * @return 资源类型
     */
    String resourceType() default "";

    /**
     * 是否为高危操作。高危操作需要二次确认（实施文档 §58）。
     *
     * @return 是否高危
     */
    boolean highRisk() default false;
}
