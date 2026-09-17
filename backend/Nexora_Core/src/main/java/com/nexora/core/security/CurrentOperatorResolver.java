package com.nexora.core.security;

import cn.dev33.satoken.stp.StpUtil;
import org.springframework.stereotype.Component;

/**
 * 当前操作人解析器（平台统一实现）。
 *
 * <p>身份<strong>必须</strong>来自会话（Sa-Token 登录态），不能来自请求头或请求体——
 * 那等于让调用方自报身份（AGENTS.md：默认不信任外部输入）。
 *
 * <p>Nexora_IAM（M03）交付前尚无登录流程，此时取不到登录态，
 * 统一返回 {@code anonymous}，便于在审计中识别出「无身份操作」。
 *
 * <p><strong>位置说明</strong>：M01/M02 曾各自持有一份同名副本（M02 接入时的已知重复）。
 * M03 交付后登录态真实存在，本类被上提到 Core 作为唯一实现；两份副本已删除，
 * 相关 Controller 一律改为注入本类。
 *
 * <p><strong>显式指定 bean 名</strong>：本类不叫 {@code currentOperatorResolver} 而叫
 * {@code coreCurrentOperatorResolver}。各模块内的同名 {@code @Component} 默认 bean 名
 * 都是 {@code currentOperatorResolver}，与本类冲突会直接抛
 * {@code ConflictingBeanDefinitionException} 导致上下文启动失败。显式命名比改类名更稳——
 * 类名是各模块自己的约定，而 bean 名必须全局唯一。
 */
@Component("coreCurrentOperatorResolver")
public class CurrentOperatorResolver {

    /** 未登录时的占位操作人。 */
    public static final String ANONYMOUS = "anonymous";

    /**
     * 解析当前操作人标识。
     *
     * @return 登录用户标识；未登录时返回 {@link #ANONYMOUS}
     */
    public String resolve() {
        Object loginId = StpUtil.getLoginIdDefaultNull();
        return loginId == null ? ANONYMOUS : String.valueOf(loginId);
    }
}
