package com.nexora.monitor.adapter.output.persistence;

/**
 * 「按状态分组计数」查询的投影行（仅持久化层内部使用）。
 *
 * <p><strong>为什么不用 record</strong>：见 {@link LastProbedRow} 的说明
 * （record 要靠构造器参数名映射，而参数名取决于编译期 {@code -parameters} 开关）。
 *
 * <p>字段名与查询里的列别名 {@code state} / {@code alert_count} 对应。
 */
public class AlertStateCountRow {

    /** 状态名（{@code AlertState.name()}） */
    private String state;

    /** 条数 */
    private Long alertCount;

    public String getState() {
        return state;
    }

    public void setState(String state) {
        this.state = state;
    }

    public Long getAlertCount() {
        return alertCount;
    }

    public void setAlertCount(Long alertCount) {
        this.alertCount = alertCount;
    }
}
