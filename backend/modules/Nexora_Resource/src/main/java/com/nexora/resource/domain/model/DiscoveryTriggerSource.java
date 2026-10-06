package com.nexora.resource.domain.model;

/**
 * 发现轮次的触发来源。
 *
 * <h2>⚠️ 为什么它要落库（而不是「反正都是发现」）</h2>
 * <p>「定时任务触发的发现」与「用户点出来的发现」在排查时是<strong>两件不同的事</strong>：
 * <ul>
 *   <li>用户报「我没点过发现，但资源变了」→ 看这一列就知道是定时任务；</li>
 *   <li>定时任务把一台机器打挂了 → 这一列能区分「是它干的」还是「有人手动触发」。</li>
 * </ul>
 */
public enum DiscoveryTriggerSource {

    /** 用户在界面上触发。 */
    MANUAL("MANUAL"),
    /** 定时任务触发。 */
    SCHEDULED("SCHEDULED");

    private final String code;

    DiscoveryTriggerSource(String code) {
        this.code = code;
    }

    /**
     * 库层与接口的取值。
     *
     * @return 取值
     */
    public String code() {
        return code;
    }
}
