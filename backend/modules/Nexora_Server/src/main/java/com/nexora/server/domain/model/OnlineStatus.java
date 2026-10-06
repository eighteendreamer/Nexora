package com.nexora.server.domain.model;

/**
 * 服务器在线状态（<strong>三态</strong>）。
 *
 * <p>依据 {@code 02-domain-model.md} §2.1。
 *
 * <p><strong>⚠️ 它不是状态机。</strong> M07 / M08 / M09 的状态机都是
 * <em>用户驱动的业务流程</em>；「服务器在线」是<strong>观测结果</strong>。
 * 因此：
 * <ul>
 *   <li>{@code Server} <strong>没有 {@code setOnlineStatus()}</strong>，
 *       只有 {@code recordHeartbeat(Instant)} —— <strong>用类型强制，不是用校验强制</strong>；</li>
 *   <li>「谁能改在线状态」这个权限问题<strong>不存在</strong>（它只能被心跳改）。</li>
 * </ul>
 *
 * <p><strong>⚠️ {@code UNKNOWN} 与 {@code OFFLINE} 是两个不同的答案</strong>
 * （{@code 02-domain-model.md} §3.4）：
 * <table border="1">
 *   <caption>三态的语义</caption>
 *   <tr><th>取值</th><th>语义</th><th>什么时候进入</th></tr>
 *   <tr><td>{@code ONLINE}</td><td>连上了</td><td>最近一次心跳成功</td></tr>
 *   <tr><td>{@code OFFLINE}</td><td><strong>连了，连不上</strong></td><td>心跳失败</td></tr>
 *   <tr><td>{@code UNKNOWN}</td><td><strong>还没测</strong></td><td>刚登记 / 改了地址 / 换了凭据</td></tr>
 * </table>
 *
 * <p>把「还没测」显示成「测了，失败」是<strong>编造观测结果</strong> ——
 * 这与 §41 的「采集与解释分离」同源。
 * 最典型的一处：<strong>凭据轮换后打回 {@code UNKNOWN}</strong>，
 * 而不是 {@code OFFLINE} —— 否则用户会以为「服务器挂了」，
 * 而真实情况是「我们刚换了密码，还没试过」。
 */
public enum OnlineStatus {

    /** 最近一次心跳成功。 */
    ONLINE,

    /** 最近一次心跳失败（连了，连不上）。 */
    OFFLINE,

    /** 尚未探测，或探测结果已失效（改了地址 / 换了凭据）。 */
    UNKNOWN;

    /**
     * 是否是「已探测过」的结果。
     *
     * <p>用于界面：{@code UNKNOWN} 渲染成灰色「尚未探测」，
     * 而 {@code ONLINE} / {@code OFFLINE} 是明确的绿 / 红。
     *
     * @return {@code true} 表示已探测过
     */
    public boolean isProbed() {
        return this != UNKNOWN;
    }

    /**
     * 从库层的字符串还原。
     *
     * <p>⚠️ 未知取值<strong>抛错而不是回退到默认值</strong>：
     * 回退会让「库层 CHECK 被绕过」这类问题<strong>变成静默的数据丢失</strong>
     * （比如新增了一个取值而忘了同步枚举）。
     *
     * @param code 库层字符串
     * @return 枚举值
     * @throws IllegalArgumentException 取值未知
     */
    public static OnlineStatus fromCode(String code) {
        for (OnlineStatus status : values()) {
            if (status.name().equals(code)) {
                return status;
            }
        }
        throw new IllegalArgumentException("未知的在线状态：" + code);
    }
}
