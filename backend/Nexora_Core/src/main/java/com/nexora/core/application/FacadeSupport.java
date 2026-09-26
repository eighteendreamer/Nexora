package com.nexora.core.application;

import java.util.Collection;

/**
 * 对外 Facade 的入参校验（平台统一实现）。
 *
 * <p>跨模块 Facade 的调用方是<strong>其它模块</strong>，不是 HTTP 客户端，因此入参错误的
 * 表现形式必须与 HTTP 层不同：漏传 {@code tenantId}、传了空集合这类错误
 * <strong>不能</strong>被当成「0 / 空结果」静默处理——后者会让调用方拿到一个看起来正常的
 * 空数据，从而把「参数写错了」读成「这个项目没有成员」。这类问题不会有人报障。
 *
 * <p>所以本类的每个方法都在参数不合法时<strong>立刻失败</strong>，并复用调用方模块自己的
 * {@code API_DEPENDENCY_MISSING} 错误码——错误码按模块区分是刻意的：
 * 它要能回答「是哪个模块的门面拒绝了这次调用」。
 *
 * <h2>为什么放在 Core</h2>
 *
 * <p>本类是从四个门面实现类里<strong>一字不差地</strong>抄了四遍的私有方法上提而来
 * （{@code ProjectQueryFacadeImpl}、{@code ProjectVisibilityFacadeImpl}、
 * {@code RequirementQueryFacadeImpl}、{@code TaskQueryFacadeImpl}）。
 * 四份的差别<strong>只有</strong> {@code missing(...)} 用的错误码枚举不同。
 *
 * <p>这正是 AGENTS.md 禁止的「同一规则两套实现」，且它比一般重复更危险：
 *
 * <ul>
 *   <li><strong>违规时不会报错。</strong>四份各自都对，合起来才有问题。若某天有人在
 *       一份里把 {@code value <= 0} 改成 {@code value < 0}（顺手「修」一个以为是笔误的
 *       边界），那一个门面就会开始接受租户 0 或负 id，而其余三个仍然拒绝。
 *       <strong>单元测试测不出来</strong>（每个门面各自测都过），
 *       集成测试也未必覆盖到那个组合。</li>
 *   <li><strong>与 O-19 直接相关。</strong>「租户 0 是否可查」是一条平台级策略，
 *       而它此前被写死在四个地方。上提之后策略只有一处，改一次全平台生效。</li>
 * </ul>
 *
 * <h2>与「接受租户 0」的关系（O-19 决议）</h2>
 *
 * <p>O-19 决议：<strong>允许</strong>在租户 0 下查询项目 / 需求 / 任务。
 * 因此本类的 {@code tenantId} 校验<strong>只拒绝负数</strong>，0 是合法入参。
 *
 * <p>理由：平台管理员（{@code PLATFORM_ADMIN}）是一个<strong>归属租户 0 的真实账号</strong>
 * （由 {@code PlatformAdminBootstrapInitializer} 创建，启动日志明确指引运维用
 * {@code X-Tenant-Id: 0} 登录）。它持有 {@code project:} / {@code requirement:} /
 * {@code task:} 前缀，因此权限拦截会放行——请求必然走到业务层。
 *
 * <p>而「租户 0 下的项目集合」语义是明确的<strong>空集</strong>（项目必属于某个真实租户），
 * 不是一个错误。报 500 会把「这里本来就没有数据」伪装成「服务端故障」。
 *
 * <p><strong>但 {@code projectId} / {@code userId} 这类实体主键仍必须是正数</strong>：
 * 它们为 0 表示「没传」，而不是「查平台级的那个 id」。
 * 这正是 {@link #requirePositive(long, String, NexoraErrorFactory)} 与
 * {@link #requireNonNegative(long, String, NexoraErrorFactory)} 的区别。
 *
 * <h2>为什么不做成基类</h2>
 *
 * <p>与 {@link CommandSupport} 同一取舍：门面实现类之间没有「is-a」关系，
 * 为复用静态校验而引入继承会迫使子类继承一个它并不需要的父类型。
 */
public final class FacadeSupport {

    private FacadeSupport() {
    }

    /**
     * 构造模块级「跨模块调用缺少必要参数」异常。
     *
     * <p>用函数式接口而不是传错误码字符串：错误码是各模块自己的枚举，
     * 让调用方决定用哪个，本类<strong>不</strong>假定平台只有一个
     * {@code API_DEPENDENCY_MISSING}（按模块区分才能回答「谁拒绝了」）。
     */
    @FunctionalInterface
    public interface NexoraErrorFactory {
        /**
         * 构造异常。
         *
         * @param detail 明细（应说明哪个参数、实际值是多少）
         * @return 异常
         */
        com.nexora.core.common.exception.NexoraException create(String detail);
    }

    /**
     * 校验：必须为正数（{@code > 0}）。
     *
     * <p>用于<strong>实体主键</strong>：为 0 表示「没传」，不是「查平台级的那个 id」。
     *
     * @param value   待校验值
     * @param name    参数名（进错误明细，便于定位）
     * @param factory 本模块的错误码工厂
     * @throws com.nexora.core.common.exception.NexoraException 值非正
     */
    public static void requirePositive(long value, String name, NexoraErrorFactory factory) {
        if (value <= 0) {
            throw factory.create(name + " 必须为正数：" + value);
        }
    }

    /**
     * 校验：必须为非负数（{@code >= 0}）。
     *
     * <p>用于<strong>租户标识</strong>：0 是平台保留租户，是合法入参（O-19 决议）。
     * 负数则一定是调用方算错了。
     *
     * @param value   待校验值
     * @param name    参数名
     * @param factory 本模块的错误码工厂
     * @throws com.nexora.core.common.exception.NexoraException 值为负
     */
    public static void requireNonNegative(long value, String name, NexoraErrorFactory factory) {
        if (value < 0) {
            throw factory.create(name + " 不能为负数：" + value);
        }
    }

    /**
     * 校验：集合必须非空。
     *
     * <p>空集合在校验类参数上几乎总是「调用方漏传」而不是「确实要传空」。
     * 当作空结果返回会让调用方把参数错误读成业务事实——
     * 例如「这个项目没有成员」而不是「我忘了传成员列表」。
     *
     * @param values  待校验集合，{@code null} 视为空
     * @param name    参数名
     * @param factory 本模块的错误码工厂
     * @throws com.nexora.core.common.exception.NexoraException 集合为空
     */
    public static void requireNotEmpty(
            Collection<?> values, String name, NexoraErrorFactory factory) {
        if (values == null || values.isEmpty()) {
            throw factory.create(name + " 不能为空集合");
        }
    }
}
