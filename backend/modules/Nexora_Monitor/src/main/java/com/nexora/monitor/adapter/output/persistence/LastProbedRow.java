package com.nexora.monitor.adapter.output.persistence;

import java.time.Instant;

/**
 * 「每个探测项上次探测时刻」查询的投影行（仅持久化层内部使用）。
 *
 * <p><strong>为什么不用 record</strong>：MyBatis 要实例化 record 得靠
 * 「构造器参数名映射」，而参数名是否保留取决于编译期的 {@code -parameters} 开关 ——
 * 把持久化的正确性挂在编译参数上，一旦某次构建配置变了就会<strong>运行期静默映射错列</strong>。
 * 用一个带 setter 的普通 POJO 承接，再在仓储实现里显式转换，代价是几行代码，
 * 换来的是「映射失败会在编译期/启动期暴露」（与 M05 的 {@code AuditGroupCountRow} 同一取舍）。
 *
 * <p>字段名与查询里的列别名 {@code probe_id} / {@code probed_at} 对应，
 * 由 camelToUnderline 自动转换。
 */
public class LastProbedRow {

    /** 探测项标识 */
    private Long probeId;

    /** 上次探测时刻 */
    private Instant probedAt;

    public Long getProbeId() {
        return probeId;
    }

    public void setProbeId(Long probeId) {
        this.probeId = probeId;
    }

    public Instant getProbedAt() {
        return probedAt;
    }

    public void setProbedAt(Instant probedAt) {
        this.probedAt = probedAt;
    }
}
