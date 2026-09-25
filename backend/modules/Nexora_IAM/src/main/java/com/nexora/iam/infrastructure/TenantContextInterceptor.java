package com.nexora.iam.infrastructure;

import cn.dev33.satoken.stp.StpUtil;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.core.tenant.TenantSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 租户上下文拦截器——把租户写进 {@link TenantContext}。
 *
 * <p><strong>为什么必须有它</strong>：{@code TenantContext} 是业务数据隔离的唯一依据
 * （实施文档 §11、§56），权限判定（{@code PermissionCheckerImpl}）与各模块控制器都读它。
 * 但在本拦截器出现之前，<strong>没有任何组件在 HTTP 链路上写入它</strong>：
 * 登录能成功（登录走 {@code WebSupport} 直接读请求头），
 * 而登录之后的每一个业务接口都因为拿不到租户而返回 {@code 400 TENANT_REQUIRED}
 * （见 {@code docs/OPEN-DECISIONS.md} O-18）。
 *
 * <p><strong>租户从哪来（O-1 决议，2026-09-25 起）</strong>：<strong>会话优先</strong>。
 * 登录成功时把租户写进 Sa-Token 的 Account-Session
 * （见 {@link TenantSession}），此后每个请求从会话还原。
 * 这样做的两个理由：
 * <ul>
 *   <li><strong>不可伪造</strong>：请求头由调用方自报，而「我能属于哪些租户」只有服务端知道。
 *       从会话取值后，客户端改成别人的租户也不会生效；</li>
 *   <li><strong>切换租户才可能生效</strong>：切换是「改变量」而不是「改一次值」，
 *       需要落在一个能跨请求存活的地方（见 {@code TenantController#switchTenant}）。</li>
 * </ul>
 *
 * <p><strong>请求头回落（过渡期）</strong>：会话中没有租户时，仍读请求头
 * {@value #TENANT_HEADER}。存在这一层是因为<strong>登录接口本身</strong>必须先知道租户
 * ——「登录名在租户内唯一」意味着不先确定租户就查不到用户，而此刻会话尚未建立。
 * 保留回落同时让既有集成测试（都带该请求头）不必改写。
 * <strong>它与会话取值的优先级是「会话 &gt; 请求头」</strong>：一旦会话里有租户，
 * 请求头就被忽略，伪造头无法覆盖会话。
 *
 * <p><strong>三条行为约定</strong>：
 * <ol>
 *   <li>会话与请求头都没有——<strong>不抛异常</strong>，保持「无租户上下文」。
 *       登录、存活探针等接口本就不需要租户，在这里抛错会让它们直接不可用；
 *       真正需要租户的地方（{@code TenantContext.requireId()}、权限判定）自己抛
 *       {@code TENANT_REQUIRED}，错误归属更清楚。</li>
 *   <li>请求头存在但格式非法——抛 {@code TENANT_REQUIRED}。
 *       格式非法是调用方的错误，静默忽略会退化成「以为带了租户其实没有」。</li>
 *   <li>请求结束——恢复本线程进入请求前的绑定（见
 *       {@link #afterCompletion}），保证本请求写入的租户不会残留给下一个请求。</li>
 * </ol>
 *
 * <p><strong>与 {@code WebSupport.resolveTenantId} 的关系</strong>：本类是租户解析的
 * <strong>唯一可信实现</strong>。{@code WebSupport} 不再自己读请求头，改为只读
 * {@link TenantContext}——同一规则两处实现，早晚会在「谁先谁后、谁容错谁不容错」
 * 上分叉，而分叉的表现形式是「有的接口能用、有的接口不能用」。
 *
 * <p>装配见 {@link IamWebConfiguration}：注册在登录态拦截器<strong>之前</strong>，
 * 因为租户上下文是权限判定的输入之一。
 */
public class TenantContextInterceptor implements HandlerInterceptor {

    /** 承载租户标识的请求头（过渡期回落来源，权威来源是会话）。 */
    public static final String TENANT_HEADER = "X-Tenant-Id";

    /**
     * 请求进入前本线程绑定的快照，存在请求属性上（而不是另一个 ThreadLocal）：
     * 属性随请求消亡，不会出现「快照自己也需要清理」的套娃问题。
     */
    private static final String PREVIOUS_TENANT_ATTRIBUTE =
            TenantContextInterceptor.class.getName() + ".PREVIOUS_TENANT";

    @Override
    public boolean preHandle(
            HttpServletRequest request, HttpServletResponse response, Object handler) {
        // 先快照、再写入：afterCompletion 据此恢复。
        // 快照必须发生在写入之前，否则恢复的是「本次请求的值」，等于没恢复。
        request.setAttribute(PREVIOUS_TENANT_ATTRIBUTE, TenantContext.get());

        String fromSession = TenantSession.current();
        if (fromSession != null) {
            // 会话优先：请求头不再参与，伪造头无法覆盖会话中的租户
            TenantContext.set(fromSession);
            return true;
        }

        String raw = request.getHeader(TENANT_HEADER);
        if (raw == null || raw.isBlank()) {
            return true;
        }
        TenantContext.set(parse(raw));
        return true;
    }

    /**
     * 请求结束时的清理。
     *
     * <p>线程会被复用（Tomcat 的工作线程池），因此留在 ThreadLocal 里的租户会被
     * <strong>下一个请求读到</strong>——那是跨租户数据泄露，比「接口不可用」严重得多：
     * 接口不可用会立刻被发现，串租户不会报错，只会悄悄把 A 租户的数据写进 B 租户。
     *
     * <p>这里采用<strong>「进入前快照 + 退出时恢复」</strong>而不是无条件清空：
     * <ul>
     *   <li>本请求写入的租户一定不会残留——进入前无绑定（生产链路上恒为如此）时
     *       恢复即等价于清空，所以安全属性不变；</li>
     *   <li>同时不误伤<strong>非 HTTP 链路</strong>在同一线程上的绑定
     *       （启动期引导、测试夹具直接调服务层时显式设置的租户上下文）。
     *       无条件清空会把这些绑定一并抹掉，让「不经过 Web 层的调用」
     *       在第一个请求之后莫名失去租户。</li>
     * </ul>
     *
     * <p><strong>与会话推导的关系（O-1）</strong>：本方法清理的是<strong>线程上的</strong>
     * 上下文，与存在 Sa-Token 会话里的租户是两回事。会话里的租户跨请求存活，
     * 正是「切换租户能生效」的原因（见 {@code TenantController#switchTenant}）——
     * 切换写会话，本方法恢复线程上下文，两者互不干扰。
     */
    @Override
    public void afterCompletion(
            HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        String previous = (String) request.getAttribute(PREVIOUS_TENANT_ATTRIBUTE);
        if (previous == null) {
            TenantContext.clear();
        } else {
            TenantContext.set(previous);
        }
    }

    /**
     * 解析租户标识，与 {@code WebSupport} 原先的实现逐字一致（含错误码与文案）。
     *
     * @param raw 请求头原值
     * @return 规范化后的租户标识
     * @throws NexoraException 不是合法主键
     */
    private static String parse(String raw) {
        try {
            return String.valueOf(Long.parseLong(raw.trim()));
        } catch (NumberFormatException ex) {
            throw new NexoraException(ErrorCode.TENANT_REQUIRED, "租户标识不是合法的主键：" + raw);
        }
    }
}
