package com.nexora.core.common.response;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/**
 * 请求级降级收集：记录「本次请求中，哪些依赖的<strong>运行期调用</strong>失败了」。
 *
 * <h2>为什么需要它</h2>
 *
 * <p>{@link Degradation} 的语义是「本次响应里缺了哪部分数据、为什么缺失」。
 * 各模块适配器原本只按「门面 Bean 是否存在」判断要不要给降级记录——
 * 那是<strong>装配期</strong>事实。而依赖模块在<strong>运行期</strong>抛出数据访问异常时，
 * 读路径按契约降级为空，响应里却<strong>没有任何提示</strong>：
 * 用户看到「自定义字段区是空的」，会以为本来就没有字段配置。
 *
 * <h2>为什么用请求属性而不是字段/ThreadLocal</h2>
 *
 * <p>与 {@code PersistentAuditEventPublisher} 同一取舍（本仓既有做法）：
 * <ul>
 *   <li><strong>不能用实例字段</strong>：适配器是单例，并发请求会互相污染——
 *       A 请求的失败会被报进 B 的响应，这比「没有提示」更糟；</li>
 *   <li><strong>不用自建 ThreadLocal</strong>：需要额外的 Filter 注册与 finally 清理，
 *       漏清理就会串线程；而 {@link RequestContextHolder} 由框架在请求结束时回收。</li>
 * </ul>
 *
 * <h2>非 HTTP 线程是正常情况</h2>
 *
 * <p>定时任务、启动初始化器、事件订阅者没有请求上下文，此时 {@link #record} 是<strong>空操作</strong>、
 * {@link #collected} 返回空列表。这不是采集失败——那些场景本来就没有「响应」可提示。
 *
 * <h2>同一依赖多次失败只记一条</h2>
 *
 * <p>按 {@code dependency + impact} 去重：一次请求里同一依赖可能被调用多次
 * （例如列表页逐行解析标签），把它们全塞进响应只会让提示重复几十遍。
 *
 * <p>⚠️ <strong>因此 {@code impact} 必须区分「降级了什么」</strong>：
 * 若多个不同失败共用同一个 {@code impact}，去重会把它们互相吞并，
 * 最终留下哪条取决于调用顺序。各模块为「优先级标签」与「自定义字段」分别定义 impact。
 *
 * <h2>锁的粒度是「单个请求」，不是「整个 JVM」</h2>
 *
 * <p>同步块锁的是<strong>当前请求的 {@link RequestAttributes}</strong>：
 * 不同请求互不阻塞，同一请求内（含异步派发的多个线程）的读改写才是互斥的。
 * 早期版本锁 {@code DegradationCollector.class}，那会让全 JVM 的所有请求排队，
 * 只为保护一张每请求独立的 map——既没必要，也会在高并发下变成瓶颈。
 *
 * <h2>已知局限：异步线程</h2>
 *
 * <p>{@code @Async} / 自建线程池不会继承请求上下文，{@link #record} 在那里是空操作，
 * 降级会<strong>静默丢失</strong>。当前各模块的读路径都在请求线程内完成，
 * 未使用 {@code @Async}；若将来引入异步读取，需要显式传递上下文。
 */
public final class DegradationCollector {

    /** 请求属性名。带类名前缀，避免与其它模块的属性冲突。 */
    private static final String ATTRIBUTE =
            DegradationCollector.class.getName() + ".degradations";

    private DegradationCollector() {
    }

    /**
     * 记录一次降级（非 HTTP 线程下为空操作）。
     *
     * @param degradation 降级记录；为 {@code null} 时忽略
     */
    public static void record(Degradation degradation) {
        if (degradation == null) {
            return;
        }
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return;
        }
        // 锁「本次请求的属性对象」而不是整类：不同请求各自独立，
        // 同一请求内（可能被异步派发到多线程）才需要互斥。
        synchronized (attributes) {
            Map<String, Degradation> collected = existing(attributes);
            collected.putIfAbsent(key(degradation), degradation);
        }
    }

    /**
     * 取出本次请求已收集的降级记录（按记录顺序）。
     *
     * @return 降级记录；非 HTTP 线程或无记录时为空列表
     */
    public static List<Degradation> collected() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return List.of();
        }
        synchronized (attributes) {
            return List.copyOf(existing(attributes).values());
        }
    }

    /**
     * 合并「装配期」与「运行期」两类降级，并按 {@code dependency + impact} 去重。
     *
     * <p>装配期的那条通常文案更完整（例如「系统模块当前不可用」），因此<strong>先放</strong>它，
     * 运行期的同键记录不会覆盖。
     *
     * <h2>⚠️ 为什么必须传 {@code dependency}</h2>
     *
     * <p>早期签名是 {@code merge(declared)}——它把<strong>整个请求</strong>收集到的
     * 降级全部返回。这在「只有一个消费者」时看不出问题，但各模块的
     * {@code AccessGuard#degradations()} 是<strong>逐个适配器拼接</strong>的：
     *
     * <pre>
     * all.addAll(projectAdapter.degradations());     // merge → 本次请求的全部记录
     * all.addAll(systemAdapter.degradations());      // merge → 同样的全部记录（重复！）
     * </pre>
     *
     * <p>于是<strong>一条降级会在响应里出现 N 次</strong>（N = 调用了 merge 的适配器个数）。
     * 2026-10-28 的集成用例 {@code TaskDegradationIntegrationTest} 实测到了两条重复的
     * {@code VISIBLE_SCOPE_UNAVAILABLE}——单测发现不了，因为适配器测试只调一个适配器。
     *
     * <p>因此本方法按 {@code dependency} <strong>过滤</strong>运行期记录：
     * 「本适配器的降级记录」从此名副其实，拼接也不会重复。
     *
     * @param dependency 本适配器负责的依赖标识（如 {@code "project"}）；
     *                   为 {@code null} 时不过滤（仅用于「只有一个消费者」的场景）
     * @param declared   装配期判定的降级（可为 {@code null}）
     * @return 去重后的降级列表
     */
    public static List<Degradation> merge(String dependency, List<Degradation> declared) {
        Map<String, Degradation> merged = new LinkedHashMap<>();
        if (declared != null) {
            for (Degradation degradation : declared) {
                if (degradation != null) {
                    merged.putIfAbsent(key(degradation), degradation);
                }
            }
        }
        for (Degradation degradation : collected()) {
            if (dependency == null || dependency.equals(degradation.dependency())) {
                merged.putIfAbsent(key(degradation), degradation);
            }
        }
        return List.copyOf(merged.values());
    }

    private static String key(Degradation degradation) {
        return degradation.dependency() + "|" + degradation.impact();
    }

    /**
     * 读取（必要时初始化）请求内的收集容器。
     *
     * @param attributes 请求属性
     * @return 可变的收集容器
     */
    @SuppressWarnings("unchecked")
    private static Map<String, Degradation> existing(RequestAttributes attributes) {
        Object current = attributes.getAttribute(ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
        if (current instanceof Map<?, ?> map) {
            return (Map<String, Degradation>) map;
        }
        Map<String, Degradation> created = new LinkedHashMap<>();
        attributes.setAttribute(ATTRIBUTE, created, RequestAttributes.SCOPE_REQUEST);
        return created;
    }
}
