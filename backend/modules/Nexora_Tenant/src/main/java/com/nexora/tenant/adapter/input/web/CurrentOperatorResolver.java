package com.nexora.tenant.adapter.input.web;

import cn.dev33.satoken.stp.StpUtil;
import org.springframework.stereotype.Component;

/**
 * 当前操作人解析器。
 *
 * <p>身份<strong>必须</strong>来自会话（Sa-Token 登录态），不能来自请求头或请求体——
 * 那等于让调用方自报身份（AGENTS.md：默认不信任外部输入）。
 *
 * <p>Nexora_IAM（M03）交付前尚无登录流程，此时取不到登录态，
 * 统一返回 {@code anonymous}，便于在审计中识别出「无身份操作」。
 */
@Component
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
