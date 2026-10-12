package com.nexora.log.domain.model;

/**
 * 采集 / 评估的失败分类（{@code 04} §3.5 的 {@code failureKind} 与
 * {@code 02} §4.1 的 {@code lastFailureKind} <strong>共用这一份</strong>）。
 *
 * <p>⚠️ 「采集失败」<strong>不是错误码</strong>（{@code 04} §4.1）——
 * 「连不上」正是采集要测的东西，它是<strong>结果</strong>（{@code success:false}）。
 *
 * <p>⚠️ 与前稿的一处精确化（实现期）：{@code 02} §4.1 的原表写的是 {@code LOKI_DOWN}，
 * {@code 04} §3.5 写的是 {@code STORAGE_DOWN} —— <strong>同一件事的两个名字</strong>，
 * 统一为 {@code STORAGE_DOWN}（对外契约的名字），并保留 {@link #STORAGE_DOWN} 的 javadoc
 * 注明它与 {@code LOKI_DOWN} 同义（回写到两处文档）。
 */
public enum LogFailureKind {

    /** 服务器不可达（M10 抛 {@code SERVER_UNREACHABLE}）。 */
    UNREACHABLE,

    /** 命令超时（M10 抛 {@code SERVER_COMMAND_TIMEOUT}）。 */
    TIMEOUT,

    /** 未配凭据（M10 抛 {@code SERVER_CREDENTIAL_NOT_FOUND}）——提示去 M10 配。 */
    NO_CREDENTIAL,

    /** 命令被平台策略拒绝（M10 抛 {@code SERVER_COMMAND_DENIED}）——**不重试**（重试也不会变）。 */
    BLOCKED,

    /** 读到了，但推 Loki 失败（重试后仍失败）—— ⚠️ 与 {@code 02} §4.1 的 {@code LOKI_DOWN} 同义。 */
    STORAGE_DOWN,

    /** 服务器不存在（含已软删除）—— 该源退避，页面可见（{@code 06} §四）。 */
    SERVER_GONE,

    /** 命令执行了（拿到了 rc）但该节失败（文件不存在 / journalctl 报错等）。 */
    READ_FAILED
}
