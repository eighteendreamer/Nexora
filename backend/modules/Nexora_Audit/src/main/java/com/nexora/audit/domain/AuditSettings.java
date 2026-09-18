package com.nexora.audit.domain;

import java.util.List;

/**
 * 本模块的配置读取端口。
 *
 * <p><strong>为什么是端口而不是直接读配置类</strong>：应用层与领域层需要
 * 保留期、窗口上限、导出上限这些值，但它们不该知道配置来自
 * {@code @ConfigurationProperties}、配置文件还是 M04 的两级配置。
 * 端口把「值从哪来」挡在基础设施层之外——将来把权威从配置文件换成
 * M04 的 {@code SystemConfigFacade}，只需要换一个实现类。
 *
 * <p>实现见 {@code com.nexora.audit.infrastructure.AuditProperties}。
 *
 * <p><strong>与设计文档的一处偏差（必须被看见）</strong>：
 * {@code 01-module-design.md} §4.6 原计划保留期走 M04 的
 * {@code SystemConfigFacade}（两级配置）。本次实现的硬约束是
 * 「不依赖其它业务模块（Core 除外）」，因此第一阶段由本模块的配置文件
 * 提供<strong>平台级</strong>默认值，暂不支持租户级覆盖。
 * 这与「租户级保留期只影响查询可见窗口」的结论并不冲突——
 * 那条结论本来就说明租户级配置在物理归档上无法生效。
 */
public interface AuditSettings {

    /**
     * 在线保留期（天）：记录留在在线表里、审计接口可直接查到的时间。
     *
     * @return 天数
     */
    int retentionOnlineDays();

    /**
     * 归档保留期（天）：记录已 detach 成文件后仍必须留存的时间。
     *
     * @return 天数
     */
    int retentionArchiveDays();

    /**
     * 列表与详情查询的时间窗口上限（天）。
     *
     * @return 天数
     */
    int queryMaxDays();

    /**
     * 统计查询的时间窗口上限（天），比列表更严（聚合更贵）。
     *
     * @return 天数
     */
    int statisticsMaxDays();

    /**
     * 单次导出的行数上限。
     *
     * @return 行数
     */
    int exportRowLimit();

    /**
     * 单次导出的字节上限。
     *
     * <p>仅限行数防不住「少量超宽行」的组合：{@code detail} 是 {@code varchar(2000)}，
     * 10 万行 × 2KB ≈ 200MB 单次响应。
     *
     * @return 字节数
     */
    long exportMaxBytes();

    /**
     * 默认每页条数。
     *
     * @return 条数
     */
    int defaultPageSize();

    /**
     * 每页条数上限。
     *
     * @return 条数
     */
    int maxPageSize();

    /**
     * 归档根目录。归档目标必须落在它之内，否则是任意文件写入漏洞。
     *
     * @return 绝对路径
     */
    String archiveRoot();

    /**
     * 可信反向代理地址列表。只有来自这些地址的请求，其
     * {@code X-Forwarded-For} 才被采信；否则一律用 {@code RemoteAddr}。
     *
     * @return 代理地址列表，空表示不信任任何 XFF
     */
    List<String> trustedProxies();
}
