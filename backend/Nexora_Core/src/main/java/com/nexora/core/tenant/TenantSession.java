package com.nexora.core.tenant;

import cn.dev33.satoken.exception.SaTokenException;
import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * 租户在会话中的读写出口（{@code docs/OPEN-DECISIONS.md} O-1 决议的落地载体）。
 *
 * <p><strong>它解决什么问题</strong>：O-1 之前，租户只存在于请求头里，服务端每收到一个请求
 * 就重新信一次调用方自报的租户。后果有两个：客户端可伪造；「切换租户」无处置放
 * （写 {@link TenantContext} 会被 Web 层拦截器的 {@code afterCompletion} 抹掉）。
 * 本类把租户落进 Sa-Token 的 <strong>Account-Session</strong>，使它跨请求存活。
 *
 * <p><strong>为什么在 Core 而不是 IAM</strong>：写入方之一是 {@code Nexora_Tenant} 模块的
 * 租户切换接口，而该模块<strong>只依赖 Core</strong>（不依赖 IAM）。若把本类放进 IAM，
 * Tenant 模块要么跨模块直连（违反「模块只通过 Public API / 事件 / 适配器通信」），
 * 要么自己再实现一份（违反「同一规则只能有一个可信实现」）。
 * 放在 Core 的 {@code tenant} 包与 {@link TenantContext} 同族：
 * 一个是「本请求的租户」，一个是「本会话的租户」，本就是同一个概念的两种生命周期。
 *
 * <p><strong>为什么用 Account-Session 而不是 Token-Session</strong>：
 * 「该用户当前在哪个租户」是<strong>账号的属性</strong>，不是某次登录的属性。
 * 用 Account-Session 时，同一账号在多端登录（{@code is-concurrent=true}）共享同一份租户绑定；
 * 用 Token-Session 会让「同一个人的两个浏览器」可能停在两个租户上，而这两份状态
 * 谁也管不了谁。
 *
 * <p><strong>为什么存 {@code String} 而不是自定义对象</strong>：Sa-Token 的 Redis 序列化
 * 对自定义类型要求注册 JSON 全局类型白名单，漏注册时<strong>写进去成功、读回来才报错</strong>。
 * 租户标识本身就是个数字串，用 {@code String} 可以完全绕开这个配置面
 * ——少一个「只在使用时才暴露」的失败模式。
 *
 * <p><strong>为什么取值要判 {@code getLoginIdDefaultNull}</strong>：
 * {@link StpUtil#getSession()} 在未登录时抛 {@code NotLoginException}，而本类会被
 * <strong>登录态校验之前</strong>的租户拦截器调用（登录、存活探针路径上确实未登录）。
 * 在那里让它抛异常会让白名单接口直接不可用，所以未登录时安静返回 {@code null}。
 *
 * <p><strong>单一实现</strong>：会话里的租户键名只在本类出现。写入方
 * （登录成功、切换租户）与读取方（租户拦截器）都只经过这里，
 * 避免「写入用这个键名、读取用那个键名」这种不报错的错配。
 */
public final class TenantSession {

    /**
     * 会话中承载租户标识的键。
     *
     * <p>私有且只在本类使用：外部若各写各的键名，读方与写方会在类型或命名上分叉，
     * 而这类错配的表现是「登录了但租户丢了」，不报错、只失效。
     */
    private static final String TENANT_KEY = "nexora.iam.tenantId";

    private TenantSession() {
    }

    /**
     * 把租户绑定到指定账号的 Account-Session。
     *
     * <p>登录成功时调用（此时登录态刚刚建立），以及切换租户时调用
     * （改变「当前生效租户」）。
     *
     * <p>用 {@link StpUtil#getSessionByLoginId(Object, boolean)} 显式传账号 id 而不是
     * {@code StpUtil.getSession()}：前者不依赖当前请求上下文，语义是「写这个账号的会话」，
     * 与「谁在发起本次请求」解耦——切换租户时要写的是目标账号的会话。
     *
     * @param loginId  账号标识
     * @param tenantId 租户标识
     * @throws NexoraException 账号标识为空或租户标识为空
     */
    public static void bind(Object loginId, String tenantId) {
        if (loginId == null) {
            throw new NexoraException(ErrorCode.UNAUTHORIZED, "未登录，无法绑定租户上下文");
        }
        if (tenantId == null || tenantId.isBlank()) {
            throw new NexoraException(ErrorCode.TENANT_REQUIRED, "租户标识不能为空");
        }
        // 第二个参数 true：会话不存在时新建。账号刚登录（甚至会话已被回收）时都要能写进去，
        // 否则「会话过期的账号来切租户」会静默失败。
        StpUtil.getSessionByLoginId(loginId, true).set(TENANT_KEY, tenantId);
    }

    /**
     * 读取<strong>当前请求</strong>所属账号的租户。
     *
     * <p>未登录、会话里没有租户、或<strong>当前线程根本没有 Web 上下文</strong>时，
     * 一律返回 {@code null}——这些都是正常状态，不抛异常。
     *
     * <p>「没有 Web 上下文」这一条是必须处理的：Sa-Token 在非 Web 线程
     * （单元测试、定时任务、异步线程）调用 {@code StpUtil} 会抛
     * {@code SaTokenException: 非Web上下文无法获取 Request}。
     * 而本方法会被<strong>租户拦截器</strong>调用，调用方期望的是「拿不到租户」这一
     * 中性结果而不是异常——把异常透出去会让「没有 Web 上下文」这种环境问题
     * 表现为业务接口 500，错误归属完全错位。
     *
     * <p>捕获 {@link SaTokenException} 与 {@code PersistentAuditEventPublisher} 的既有
     * 做法一致：它同时覆盖「非 Web 上下文」与「未登录」两种情况。
     *
     * @return 租户标识；无则 {@code null}
     */
    public static String current() {
        Object loginId;
        try {
            loginId = StpUtil.getLoginIdDefaultNull();
        } catch (SaTokenException ex) {
            // 非 Web 上下文（无 Request 可取）——属于「此处没有会话」，不是错误
            return null;
        }
        if (loginId == null) {
            return null;
        }
        return from(loginId);
    }

    /**
     * 读取指定账号的租户。
     *
     * <p>会话不存在时返回 {@code null} 而不是新建一个空会话：
     * 「读」不应该有副作用，否则每个未登录请求都会在 Redis 里留下一个空会话。
     *
     * <p><strong>为什么必须判 {@code null}</strong>：{@code getSessionByLoginId(id, false)}
     * 在会话不存在时<strong>返回 {@code null}</strong>（Sa-Token 1.46.0
     * {@code StpLogic#getSessionBySessionId} 的 {@code isCreate=false} 分支直接
     * {@code return session}），它<strong>不抛异常</strong>。
     * 因此下面除了兜 {@link SaTokenException}，还要兜返回值——
     * 「登出后读租户」正走这条路径：登出会清掉 Account-Session，
     * 此时 {@code isCreate=false} 返回 {@code null}。
     * 只 catch 异常会让登出后的一次读探活变成 NPE。
     *
     * <p>与 {@link #current()} 同样兜住「非 Web 上下文」：读不到就是没有租户，
     * 把环境异常当作业务失败会让排障方向完全错位。
     *
     * @param loginId 账号标识
     * @return 租户标识；无则 {@code null}
     */
    public static String from(Object loginId) {
        if (loginId == null) {
            return null;
        }
        Object value;
        try {
            SaSession session = StpUtil.getSessionByLoginId(loginId, false);
            if (session == null) {
                return null;
            }
            value = session.get(TENANT_KEY);
        } catch (SaTokenException ex) {
            return null;
        }
        if (value == null) {
            return null;
        }
        String tenantId = String.valueOf(value);
        return tenantId.isBlank() ? null : tenantId;
    }

    /**
     * 清除指定账号会话中的租户。
     *
     * <p>登出时调用。虽然账号登出后会话本就不再被读取，但显式清除让
     * 「会话被复用（如再次登录同一账号且未覆盖）」时的残留风险归零——
     * 残留租户不会报错，只会让下一个使用者看到上一个租户的数据。
     *
     * <p>会话不存在时<strong>不是错误</strong>：{@code isCreate=false} 返回
     * {@code null}（Sa-Token 既定行为，见 {@link #from(Object)}），
     * 而「本来就没有会话」已经满足「没有残留租户」，直接返回即可。
     *
     * @param loginId 账号标识
     */
    public static void clear(Object loginId) {
        if (loginId == null) {
            return;
        }
        SaSession session;
        try {
            session = StpUtil.getSessionByLoginId(loginId, false);
        } catch (SaTokenException ex) {
            // 非 Web 上下文：没有会话可清，等同已清
            return;
        }
        if (session == null) {
            return;
        }
        session.delete(TENANT_KEY);
    }
}
