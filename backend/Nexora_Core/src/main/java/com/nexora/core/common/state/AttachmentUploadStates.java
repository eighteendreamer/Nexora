package com.nexora.core.common.state;

import java.util.Set;

/**
 * 「附件上传状态」的<strong>形状</strong>（平台统一实现）—— 取值与状态转移。
 *
 * <h2>⚠️⚠️ 为什么它必须存在（这是「同一规则三份实现」的现场）</h2>
 * <p>实测（2026-10-25）：<b>三个模块各写了一份逐字同源的上传状态枚举</b>：
 *
 * <table border="1">
 *   <caption>三份实现（状态转移表达式<strong>逐字相同</strong>）</caption>
 *   <tr><th>模块</th><th>类型名</th><th>错误码</th></tr>
 *   <tr><td>M07 Requirement</td><td>{@code AttachmentStatus}</td>
 *       <td>{@code REQUIREMENT_ATTACHMENT_STATUS_INVALID}</td></tr>
 *   <tr><td>M08 Task</td><td>{@code UploadStatus}</td>
 *       <td>{@code TASK_ATTACHMENT_STATUS_INVALID}</td></tr>
 *   <tr><td>M09 TestCase</td><td>{@code UploadStatus}</td>
 *       <td>{@code TEST_CASE_ATTACHMENT_NOT_WRITABLE}</td></tr>
 * </table>
 *
 * <p>三份的 {@code requireTransitionTo} 判定式<strong>逐字相同</strong>：
 * <pre>{@code
 * boolean allowed = (this == PENDING && (target == READY || target == FAILED))
 *         || (this == FAILED && target == PENDING);
 * }</pre>
 * 且 M09 的 javadoc <b>自己写着</b>「与 M07 的 {@code AttachmentStatus}、M08 的
 * {@code UploadStatus} <b>逐字同源</b>」—— 即<b>抄的人知道自己在抄</b>。
 *
 * <p>⇒ 违反 {@code AGENTS.md} 硬约束 2「同一规则、状态机、事件流、权限判定、配置读取逻辑
 * <b>只能有一个可信实现</b>」，禁止复制粘贴出第二套链路。
 *
 * <h2>⚠️ 本类的定位：<b>工具</b>而不是领域概念</h2>
 * <p>与 {@link com.nexora.core.common.tree.MaterializedPaths} 同一手法 ——
 * <b>复数名 + 私有构造器</b>。业务代码应当依赖<b>自己模块</b>的 {@code UploadStatus} /
 * {@code AttachmentStatus}，而不是本类：
 * <ul>
 *   <li>各模块<b>保留自己的枚举与错误码</b>（错误码是模块契约的一部分，且文案不同）；</li>
 *   <li>本类只承载「<b>形状</b>」：<b>哪些取值</b>、<b>哪些转移合法</b>；</li>
 *   <li>于是「改状态机」只有一处要改，而「错误码与文案」仍各归各模块。</li>
 * </ul>
 *
 * <h2>⚠️ 与库层约束的关系</h2>
 * <p>三个模块的表各有一条 CHECK 约束（{@code ck_task_attachment_status} 等），
 * 它们的<b>取值集必须与本类一致</b>（{@link #VALUES}）。
 * ⚠️ 但<b>状态转移不是库层能表达的</b>（它跨两次写入），所以它只能在这里与应用层。
 *
 * @see com.nexora.core.common.tree.MaterializedPaths
 */
public final class AttachmentUploadStates {

    /** 待确认（登记了元数据，等待确认/失败）。 */
    public static final String PENDING = "PENDING";

    /** 已就绪（可下载）。 */
    public static final String READY = "READY";

    /** 失败（可重试回 {@link #PENDING}）。 */
    public static final String FAILED = "FAILED";

    /**
     * 全部合法取值的<strong>有序</strong>集合（与三份枚举的声明顺序一致，也与库层 CHECK 一致）。
     *
     * <p>⚠️ 用它做「取值集」的守卫与迁移脚本对账，而不是各模块各写一份。
     */
    public static final Set<String> VALUES = Set.of(PENDING, READY, FAILED);

    private AttachmentUploadStates() {
    }

    /**
     * 是否为合法取值（大小写敏感，与库层 CHECK 的写法一致）。
     *
     * @param value 待判定的取值
     * @return 合法返回 {@code true}；{@code null} 返回 {@code false}
     */
    public static boolean isValid(String value) {
        return value != null && VALUES.contains(value);
    }

    /**
     * 状态转移是否合法 —— <strong>状态机的唯一实现</strong>。
     *
     * <pre>
     * PENDING ──confirm──▶ READY
     *    │
     *    └──fail──▶ FAILED ──retry──▶ PENDING
     * </pre>
     *
     * <p>即：{@code PENDING → READY|FAILED}、{@code FAILED → PENDING}，此外一律不允许
     * （{@code READY} 是终态 —— 三份实现对此一致）。
     *
     * @param from 当前状态（取值见 {@link #VALUES}）
     * @param to   目标状态
     * @return 允许该转移返回 {@code true}；任一为 {@code null} 或取值非法返回 {@code false}
     */
    public static boolean allowsTransition(String from, String to) {
        if (!isValid(from) || !isValid(to)) {
            return false;
        }
        if (PENDING.equals(from)) {
            return READY.equals(to) || FAILED.equals(to);
        }
        if (FAILED.equals(from)) {
            return PENDING.equals(to);
        }
        // READY 是终态
        return false;
    }

    /**
     * 是否已完成（可下载）。
     *
     * <p>三份实现里都有这个方法且语义相同（{@code this == READY}）。
     *
     * @param value 状态取值
     * @return 可下载返回 {@code true}
     */
    public static boolean downloadable(String value) {
        return READY.equals(value);
    }

    /**
     * 是否已结束（不再变化）。
     *
     * <p>只有 M09 显式提供了它（{@code READY || FAILED}），但它对另两份同样成立
     * —— 故一并收进来，避免将来第三处各写一遍。
     *
     * @param value 状态取值
     * @return 已结束返回 {@code true}
     */
    public static boolean settled(String value) {
        return READY.equals(value) || FAILED.equals(value);
    }
}
