package com.nexora.core.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 声明访问所需权限。
 *
 * <p>权限标识遵循实施文档 §13 的命名规范（{@code 资源:动作}）。
 * 实际拦截由 Nexora_IAM（M03）模块注册的切面/拦截器完成。
 *
 * <p>示例：
 * <pre>
 * &#64;RequiresPermission("project:create")
 * public Result&lt;String&gt; create(&#64;Valid &#64;RequestBody CreateProjectRequest request) { ... }
 *
 * &#64;RequiresPermission(value = {"deployment:deploy", "deployment:approve"}, logical = Logical.AND)
 * public Result&lt;Void&gt; deploy(String id) { ... }
 * </pre>
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RequiresPermission {

    /**
     * 所需权限标识，可声明多个。
     *
     * @return 权限标识数组
     */
    String[] value();

    /**
     * 多个权限之间的关系。
     *
     * @return 逻辑关系，默认全部满足
     */
    Logical logical() default Logical.AND;

    /** 多权限之间的逻辑关系。 */
    enum Logical {
        /** 必须同时具备全部权限。 */
        AND,
        /** 具备任意一个权限即可。 */
        OR
    }
}
