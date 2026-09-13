package com.nexora.organization.adapter.input.web;

import cn.dev33.satoken.stp.StpUtil;
import org.springframework.stereotype.Component;

/**
 * 当前操作人解析器（模块内副本）。
 *
 * <p>身份<strong>必须</strong>来自会话（Sa-Token 登录态），不能来自请求头或请求体——
 * 那等于让调用方自报身份（AGENTS.md：默认不信任外部输入）。
 *
 * <p>刻意不引用 M01 的同名类：跨模块引用内部实现会让本模块被 M01 的内部重构波及，
 * 架构测试亦会判定为违规。重复十几行代码换取模块可独立演进，是划算的。
 *
 * <p>Nexora_IAM（M03）交付前尚无登录流程，此时取不到登录态，
 * 统一返回 {@code anonymous}，便于在审计中识别出「无身份操作」。
 *
 * <p><strong>显式指定 bean 名</strong>：M01 有同名类，默认 bean 名都是
 * {@code currentOperatorResolver}，同处一个应用上下文时会因 bean 名冲突而启动失败。
 */
@Component("organizationCurrentOperatorResolver")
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
