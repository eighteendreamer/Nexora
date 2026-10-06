package com.nexora.resource.domain.model;

/**
 * 发现轮次的状态（{@code 02-domain-model.md} §4.1）。
 *
 * <pre>
 * RUNNING ──┬─→ SUCCEEDED   9 条命令全部成功且全部解析成功
 *           ├─→ PARTIAL     ≥1 条失败，但 ≥1 条成功
 *           └─→ FAILED      0 条成功（或连接失败）
 * </pre>
 *
 * <h2>⚠️⚠️ {@code PARTIAL} 是<u>常态</u>，不是异常</h2>
 * <p>一台只跑静态站的机器上，{@code docker ps} 会返回
 * {@code command not found}（退出码 127），而 {@code nginx -T} 成功 ——
 * <strong>这不是「发现失败」</strong>。
 * <p>因此界面必须把它渲染成<strong>正常状态</strong>（黄色），而不是红色错误
 * （{@code 07-ui-pages} §3.2）。
 */
public enum DiscoveryRunStatus {

    /** 进行中。 */
    RUNNING("RUNNING"),
    /** 全部成功。 */
    SUCCEEDED("SUCCEEDED"),
    /** **部分成功**（≥1 条成功、≥1 条失败）—— 常态。 */
    PARTIAL("PARTIAL"),
    /** 全部失败（0 条成功）。 */
    FAILED("FAILED");

    private final String code;

    DiscoveryRunStatus(String code) {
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

    /**
     * 是否终态。
     *
     * <p>⚠️ 终态<strong>不可回退</strong>（不变式 7）——
     * 轮次一旦结束，它的结果就是历史事实。
     *
     * @return {@code true} 表示已结束
     */
    public boolean isTerminal() {
        return this != RUNNING;
    }
}
