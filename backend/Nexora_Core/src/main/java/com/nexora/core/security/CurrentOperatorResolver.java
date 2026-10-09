package com.nexora.core.security;

import cn.dev33.satoken.stp.StpUtil;
import java.util.OptionalLong;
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

    /**
     * 解析当前登录用户的<strong>账号 id</strong>（数值）。
     *
     * <h2>⚠️ 为什么需要它（而 {@link #resolve()} 不够）</h2>
     * <p>{@code resolve()} 返回的是<strong>字符串</strong>，且未登录时是 {@code "anonymous"} ——
     * 它适合写审计（「谁操作的」），<strong>不适合</strong>做数据库过滤条件：
     * 有一类端点的<strong>唯一</strong>防线就是「按当前用户过滤」
     * （M20 的收件箱：它<strong>没有权限点</strong>，漏掉过滤 = 任何人能读全租户的通知）。
     * 那种地方需要的是一个<strong>类型正确</strong>的 id，而不是一个可能是
     * {@code "anonymous"} 的字符串。
     *
     * <p>⚠️ 登录 id 就是用户 id：M03 的登录流程是 {@code StpUtil.login(user.getId())}
     * （已核实）—— 因此这里不需要再查一次 IAM。
     *
     * <p>⚠️ <strong>本方法是本平台解析「当前用户 id」的唯一实现</strong>：
     * 各模块自己 {@code Long.parseLong(resolver.resolve())} 会把
     * 「未登录时是 {@code anonymous}」这个分支漏在每一处。
     *
     * @return 账号 id；未登录或登录 id 不是数值时返回空
     */
    public OptionalLong userId() {
        Object loginId = StpUtil.getLoginIdDefaultNull();
        if (loginId == null) {
            return OptionalLong.empty();
        }
        try {
            return OptionalLong.of(Long.parseLong(String.valueOf(loginId)));
        } catch (NumberFormatException ex) {
            // ⚠️ 登录 id 不是数值 = 会话里的身份形态与预期不符（例如被外部塞了非数值 id）。
            //    这里**返回空**而不是抛异常：调用方（如收件箱）应当给出 401，
            //    而那需要它自己决定「未登录」的语义。
            return OptionalLong.empty();
        }
    }
}
