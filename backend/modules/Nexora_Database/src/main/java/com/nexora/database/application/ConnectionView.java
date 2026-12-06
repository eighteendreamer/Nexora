package com.nexora.database.application;

import com.nexora.database.domain.model.ConnectionParams;
import com.nexora.database.domain.model.ConnectionStatus;
import com.nexora.database.domain.model.DatabaseKind;
import java.time.Instant;

/**
 * 连接读模型（{@code 04} §3.1 的行形状 —— 列表 / 详情 / 创建与修改响应共用）。
 *
 * <h2>⚠️ 形状即防线（{@code 01} D113）</h2>
 * <p>这里<strong>根本不存在</strong> {@code encryptedSecret} / {@code keyVersion} /
 * 驱动类名 / 完整 JDBC URL 这些字段——不是「置空」，是「没有」。
 * 「不存在」比「置空」强：置空靠每个响应装配点自觉，没有的字段靠类型系统保证。
 *
 * <p>凭据只回显<b>账号名</b>与轮换计数（界面与审计都要显示「用哪个账号连的」——
 * 账号名不是秘密）。
 *
 * @param id                 连接标识
 * @param name               名称
 * @param kind               家族
 * @param host               主机
 * @param port               端口
 * @param databaseName       默认库（可空）
 * @param params             连接参数（白名单键）
 * @param serverId           服务器引用（可空）
 * @param serverName         服务器名（经 M10 门面补齐；M10 不可用 → {@code null}，降级）
 * @param credentialUsername 凭据账号名（只回显账号名，绝不回显密码/密文）
 * @param credentialRotationNo 凭据轮换计数（「换过几把」）
 * @param status             状态
 * @param version            乐观锁版本
 * @param createdAt          创建时间
 * @param updatedAt          更新时间
 */
public record ConnectionView(
        long id,
        String name,
        DatabaseKind kind,
        String host,
        int port,
        String databaseName,
        ConnectionParams params,
        Long serverId,
        String serverName,
        Long projectId,
        String credentialUsername,
        int credentialRotationNo,
        ConnectionStatus status,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}
