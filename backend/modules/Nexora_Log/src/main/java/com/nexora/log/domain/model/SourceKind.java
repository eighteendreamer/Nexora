package com.nexora.log.domain.model;

/**
 * 日志源类型（{@code 02-domain-model.md} §3.1）—— **三类来源 = 三条读取命令**。
 *
 * <p>⚠️ 与 {@code LogSource} 的三个配置字段（{@code unitName} / {@code logPath} /
 * {@code containerName}）**恰好一一对应**（{@code 02} §3.2 不变式 1）：
 * 「类型与配置字段是否恰好匹配」是库层 CHECK（{@code ck_log_source_shape}）与
 * 领域构造器**各守一道**的不变式。
 *
 * <p>⚠️ {@code kind} **不可变**（{@code 02} §3.4）：换类型 = 新建源 + 停用旧的——
 * 改类型要连带改采集命令、游标形态与已推日志的标签语义，不是「改一个字段」。
 */
public enum SourceKind {

    /** {@code journalctl} 系统单元（游标 = journalctl 的 {@code __CURSOR}）。 */
    SYSTEMD,

    /** 目标机上的日志文件（**绝对路径**；游标 = {@code offset:inode}）。 */
    FILE,

    /** Docker 容器日志（按容器名；游标 = 最后一行的纳秒时间戳）。 */
    DOCKER
}
